/** Exercises only journeyServer's disposable H2. No alternate API/database host is accepted. */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

const base = "http://127.0.0.1:30280/api/semo/v1";
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(fixture.status, 200);
assert.equal((await fixture.json()).fixture, "semo-disposable-h2");

const run = Date.now();
const owner = "semo-journey-owner";
const alice = `sponsorship-alice-${run}`;
const bob = `sponsorship-bob-${run}`;
const carol = `sponsorship-carol-${run}`;
const viewer = `sponsorship-viewer-${run}`;
const manager = `sponsorship-manager-${run}`;
const stranger = `sponsorship-stranger-${run}`;
const privateTerms = `협력의 비공개 운영 조건 ${run}`;
const privateDescription = `담당자에게만 공개할 제공 항목 설명 ${run}`;
const privateProof = `이행 증빙의 비공개 상세 ${run}`;
let requests = 0;

function noPrivate(value) {
  const json = JSON.stringify(value);

  for (const text of [privateTerms, privateDescription, privateProof]) {
    assert.ok(!json.includes(text), "공개 응답과 오류에 비공개 조건·증빙을 공개하면 안 됩니다.");
  }
}

async function api(method, path, body, user = owner, expected = 200) {
  const response = await fetch(`${base}${path}`, {
    method,
    headers: {
      "Content-Type": "application/json",
      ...(user ? { "X-User-Key": user, "X-User-Name": user, "X-User-Role": "USER" } : {}),
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(15000),
  });
  const envelope = await response.json();

  requests++;

  if (expected !== null) {
    assert.equal(response.status, expected, `${method} ${path}: ${JSON.stringify(envelope)}`);
  }

  assert.equal(envelope.success, response.status < 400);
  assert.equal(typeof envelope.code, "number");
  assert.equal(typeof envelope.message, "string");

  if (response.status >= 400) {
    assert.ok(envelope.message.length > 0);

    noPrivate(envelope);
  }
  if (
    method === "GET" &&
    /\/more\/sponsorships(?:\/agreements\/\d+|\/members)?(?:\?|$)/.test(path) &&
    response.status !== 401
  ) {
    assert.match(
      response.headers.get("cache-control") ?? "",
      /(?:^|,)\s*no-store\b/i,
      "협력 개인정보 응답은 HTTP 캐시에 남기지 않아야 합니다.",
    );
  }

  return { status: response.status, data: envelope.data };
}

const get = async (path, user = owner) => (await api("GET", path, undefined, user)).data;

const post = async (path, body, user = owner) => (await api("POST", path, body, user)).data;

const put = async (path, body, user = owner) => (await api("PUT", path, body, user)).data;

const replay = (actual, original) =>
  assert.deepEqual(
    actual,
    original,
    "동일 행위자와 본문의 재시도는 최초 이벤트를 반환해야 합니다.",
  );

function dateAfter(date, days) {
  const time = new Date(`${date}T12:00:00Z`);

  time.setUTCDate(time.getUTCDate() + days);

  return time.toISOString().slice(0, 10);
}

const users = [alice, bob, carol, viewer, manager];

for (const user of [owner, ...users, stranger]) {
  await api("POST", "/profile/initialize", undefined, user);
}

const club = await post("/clubs", { name: `후원 협력 운영 검증 ${run}`, membershipPolicy: "OPEN" });
const clubId = club.clubId;
const path = `/clubs/${clubId}`;
const memberPath = `${path}/more/sponsorships`;
const adminPath = `${path}/admin/more/sponsorships`;

for (const user of users) {
  await post(`${path}/join-requests`, {}, user);
}

await api("GET", memberPath, undefined, owner, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["SPONSORSHIP"] });

const roles = {};

for (const accessLevel of ["VIEWER", "MANAGER"]) {
  roles[accessLevel] = (
    await post(`${path}/admin/more/roles`, {
      displayName: `협력 ${accessLevel}`,
      positionCode: `SPONSORSHIP_${accessLevel}`,
      iconName: "handshake",
      colorHex: "#0053dd",
      featureGrants: [
        { featureKey: "SPONSORSHIP", accessLevel, policyVersion: 1, sensitivePermissionKeys: [] },
      ],
    })
  ).position;
}

const profiles = new Map();

for (const user of [owner, ...users]) {
  profiles.set(user, (await get(`${path}/profile`, user)).clubProfile);
}

const roster = (await get(`${path}/admin/members`)).members;

const member = (user) =>
  roster.find((entry) => entry.clubProfileId === profiles.get(user).clubProfileId);

const profileId = (user) => profiles.get(user).clubProfileId;

const setPositions = (user, clubPositionIds) =>
  put(`${path}/admin/members/${member(user).clubMemberId}/positions`, { clubPositionIds });

const setStatus = (user, membershipStatus) =>
  put(`${path}/admin/members/${member(user).clubMemberId}/status`, { membershipStatus });

await setPositions(viewer, [roles.VIEWER.clubPositionId]);
await setPositions(manager, [roles.MANAGER.clubPositionId]);

const features = await get(`${path}/features`);

assert.deepEqual(
  features.filter((entry) => entry.enabled && !entry.mandatory).map((entry) => entry.featureKey),
  ["SPONSORSHIP"],
);

const feature = features.find((entry) => entry.featureKey === "SPONSORSHIP");

assert.deepEqual(
  [feature.userPath, feature.adminPath],
  [`/clubs/${clubId}/more/sponsorships`, `/clubs/${clubId}/admin/more/sponsorships`],
);

await api("GET", memberPath, undefined, null, 401);
await api("GET", memberPath, undefined, stranger, 404);
await api("GET", adminPath, undefined, alice, 403);

const viewerHome = await get(adminPath, viewer);

assert.deepEqual([viewerHome.canViewAdmin, viewerHome.canManage], [true, false]);

const memberHome = await get(memberPath, alice);

assert.deepEqual(
  [
    memberHome.canViewAdmin,
    memberHome.canManage,
    memberHome.pendingCount,
    memberHome.reviewCount,
    memberHome.closingCount,
  ],
  [false, false, 0, 0, 0],
);

const today = memberHome.serverToday;

assert.match(today, /^\d{4}-\d{2}-\d{2}$/);

for (const query of [
  "page=-1",
  "page=10001",
  "status=INVALID",
  "agreementId=0",
  `query=${"x".repeat(101)}`,
]) {
  await api("GET", `${memberPath}?${query}`, undefined, alice, 400);
}

for (const user of [alice, viewer]) {
  await api("GET", `${adminPath}/members`, undefined, user, 403);
}

const assignees = await get(`${adminPath}/members`);

assert.ok(assignees.members.some((entry) => entry.clubProfileId === profileId(alice)));

for (const query of ["page=-1", `query=${"x".repeat(101)}`]) {
  await api("GET", `${adminPath}/members?${query}`, undefined, owner, 400);
}

const agreementPath = (id, admin = false) => `${admin ? adminPath : memberPath}/agreements/${id}`;

const eventPath = (id, admin = false) => `${agreementPath(id, admin)}/events`;

const detail = (id, user = owner, admin = false) => get(agreementPath(id, admin), user);

const agreementBody = (title, changes = {}) => ({
  partnerName: "지역 협력사",
  title,
  publicSummary: "모임과 파트너가 서로 제공하는 협력 활동입니다.",
  terms: privateTerms,
  startsOn: today,
  endsOn: dateAfter(today, 7),
  scopeCode: "MEDIA",
  exclusive: false,
  previousAgreementId: null,
  expectedVersion: null,
  ...changes,
});

const create = (title, changes = {}) =>
  post(`${adminPath}/agreements`, agreementBody(title, changes));

const obligationBody = (
  partyCode,
  user,
  expectedVersion,
  title = "협력 제공 항목",
  dueOn = today,
) => ({
  partyCode,
  title,
  description: privateDescription,
  dueOn,
  assigneeProfileId: profileId(user),
  expectedVersion,
});

async function add(id, partyCode, user, title = "협력 제공 항목", dueOn = today) {
  const current = await detail(id);

  return post(
    `${agreementPath(id, true)}/obligations`,
    obligationBody(partyCode, user, current.agreement.version, title, dueOn),
  );
}

async function ready(title, changes = {}) {
  const agreement = await create(title, changes),
    dueOn = changes.startsOn ?? today;
  const clubItem = await add(agreement.id, "CLUB", alice, "모임 제공", dueOn);
  const partnerItem = await add(agreement.id, "PARTNER", bob, "파트너 제공", dueOn);

  return { agreement, clubItem, partnerItem };
}

const eventBody = (actionCode, expectedVersion, note, target = {}) => ({
  operationKey: randomUUID(),
  actionCode,
  expectedVersion,
  obligationId: null,
  assigneeProfileId: null,
  sourceEventId: null,
  evidenceText: null,
  evidenceUrl: null,
  note,
  ...target,
});

async function perform(
  id,
  action,
  user = owner,
  target = {},
  note = `${action} 운영 검증`,
  admin = false,
) {
  const current = await detail(id, user);
  const body = eventBody(action, current.agreement.version, note, target);

  return { event: await post(eventPath(id, admin), body, user), body };
}

async function reject(
  id,
  action,
  user = owner,
  target = {},
  expected = 409,
  note = "거부 경계 검증",
) {
  const current = await detail(id);

  return api(
    "POST",
    eventPath(id),
    eventBody(action, current.agreement.version, note, target),
    user,
    expected,
  );
}

const itemTarget = (item) => ({ obligationId: item.id });

const sourceTarget = (command) => ({
  obligationId: command.event.obligationId,
  sourceEventId: command.event.id,
});

const submit = (id, item, user, evidenceText = privateProof) =>
  perform(
    id,
    "SUBMIT_PROOF",
    user,
    { ...itemTarget(item), evidenceText, evidenceUrl: "https://example.com/proof" },
    null,
  );

const itemRow = (result, item) => result.obligations.find((entry) => entry.id === item.id);

const agreementNotifications = async (id, user) =>
  (await get("/notifications?size=50", user)).items.filter(
    (entry) => entry.resourceType === "SPONSORSHIP_AGREEMENT" && entry.resourceId === id,
  );

// Strict inputs and draft scope protect private conditions before the partnership starts.
const body = agreementBody("첫 후원 협력", { scopeCode: "EQUIPMENT", exclusive: true });

for (const user of [alice, viewer]) {
  await api("POST", `${adminPath}/agreements`, body, user, 403);
}

for (const changes of [
  { title: " " },
  { partnerName: "x".repeat(101) },
  { publicSummary: " " },
  { terms: "x".repeat(2001) },
  { startsOn: dateAfter(today, -1) },
  { startsOn: "2026-02-30" },
  { startsOn: "2026-9-08" },
  { endsOn: dateAfter(today, -1) },
  { endsOn: dateAfter(today, 366) },
  { scopeCode: "custom" },
  { exclusive: null },
  { exclusive: "true" },
  { exclusive: 1 },
  { expectedVersion: 0 },
  { previousAgreementId: "1" },
  { previousAgreementId: 1.5 },
]) {
  await api("POST", `${adminPath}/agreements`, { ...body, ...changes }, owner, 400);
}

const main = await post(`${adminPath}/agreements`, body);

assert.deepEqual(
  [main.statusCode, main.version, main.totalObligations, main.terms],
  ["DRAFT", 0, 0, privateTerms],
);

await api("GET", agreementPath(main.id), undefined, alice, 404);

assert.equal((await get(`${memberPath}?status=ALL`, alice)).agreements.length, 0);

await api("GET", `${memberPath}?agreementId=${main.id}`, undefined, alice, 404);

const edited = await put(agreementPath(main.id, true), {
  ...body,
  title: "기간별 배타 협력",
  expectedVersion: 0,
});

assert.equal(edited.version, 1);

await api("PUT", agreementPath(main.id, true), { ...body, expectedVersion: 0 }, owner, 409);

for (const expectedVersion of [null, -1, 1.5, "1"]) {
  await api("PUT", agreementPath(main.id, true), { ...body, expectedVersion }, owner, 400);
}

await reject(main.id, "ACTIVATE");

const firstItem = await add(main.id, "CLUB", alice, "모임 홍보 제공");

await reject(main.id, "ACTIVATE");

for (const changes of [
  { partyCode: "BOTH" },
  { dueOn: dateAfter(today, 8) },
  { assigneeProfileId: 0 },
  { assigneeProfileId: "1" },
  { expectedVersion: 2.5 },
  { title: " " },
]) {
  await api(
    "POST",
    `${agreementPath(main.id, true)}/obligations`,
    { ...obligationBody("PARTNER", bob, 2), ...changes },
    owner,
    400,
  );
}

const secondItem = await add(main.id, "PARTNER", bob, "파트너 현물 제공");
const removedItem = await add(main.id, "CLUB", alice, "취소할 초안 항목");
const removed = await perform(main.id, "REMOVE_OBLIGATION", owner, itemTarget(removedItem));

assert.equal(removed.event.toStatusCode, "CANCELLED");

await api(
  "PUT",
  `${agreementPath(main.id, true)}/obligations/${removedItem.id}`,
  obligationBody("CLUB", alice, removed.event.version),
  owner,
  409,
);

assert.equal((await detail(main.id)).agreement.totalObligations, 2);
assert.equal(
  (await agreementNotifications(main.id, alice)).length,
  0,
  "접근할 수 없는 초안의 담당 알림을 보내면 안 됩니다.",
);

for (const expectedVersion of [null, -1, 1.5, "1"]) {
  await api("POST", eventPath(main.id), eventBody("ACTIVATE", expectedVersion, null), owner, 400);
}

await api(
  "POST",
  eventPath(main.id),
  { ...eventBody("ACTIVATE", removed.event.version, null), operationKey: "invalid" },
  owner,
  400,
);
await api(
  "POST",
  eventPath(main.id),
  eventBody("ACTIVATE", removed.event.version, null, itemTarget(firstItem)),
  owner,
  400,
);
await api(
  "POST",
  eventPath(main.id),
  eventBody("ACTIVATE", removed.event.version, null, { evidenceText: "허용되지 않는 증빙" }),
  owner,
  400,
);
await reject(main.id, "ACTIVATE", viewer, {}, 403);

const activate = await perform(main.id, "ACTIVATE", manager, {}, null, true);

assert.equal(activate.event.toStatusCode, "ACTIVE");

replay(await post(eventPath(main.id, true), activate.body, manager), activate.event);
replay(
  await post(
    eventPath(main.id, true),
    { ...activate.body, operationKey: activate.body.operationKey.toUpperCase(), note: " " },
    manager,
  ),
  activate.event,
);

const activationNotices = await agreementNotifications(main.id, alice);

assert.equal(
  activationNotices.length,
  1,
  "활성화와 동일 UUID 재시도는 담당자에게 한 번만 안내해야 합니다.",
);
assert.equal(
  activationNotices[0].targetPath,
  `/clubs/${clubId}/more/sponsorships?status=ALL&agreementId=${main.id}`,
);

noPrivate(activationNotices);
await api("POST", eventPath(main.id), activate.body, owner, 409);
await api(
  "POST",
  eventPath(main.id, true),
  { ...activate.body, note: "같은 UUID 다른 본문" },
  manager,
  409,
);
await api(
  "PUT",
  agreementPath(main.id, true),
  { ...body, expectedVersion: activate.event.version },
  owner,
  409,
);
await api(
  "PUT",
  `${agreementPath(main.id, true)}/obligations/${firstItem.id}`,
  obligationBody("CLUB", alice, activate.event.version),
  owner,
  409,
);
await api(
  "POST",
  `${agreementPath(main.id, true)}/obligations`,
  obligationBody("CLUB", alice, activate.event.version),
  owner,
  409,
);

const publicDetail = await detail(main.id, carol);

assert.equal(publicDetail.agreement.terms, null);
assert.equal(publicDetail.obligations.length, 0);

noPrivate(publicDetail);

assert.ok(
  publicDetail.events.every(
    (entry) =>
      entry.obligationId === null &&
      entry.note === "" &&
      entry.actorName === "" &&
      entry.assigneeName === "" &&
      entry.evidenceText === null &&
      entry.evidenceUrl === null,
  ),
);

const aliceDetail = await detail(main.id, alice);

assert.equal(aliceDetail.agreement.terms, null);
assert.ok(aliceDetail.obligations.every((entry) => entry.assigneeProfileId === profileId(alice)));
assert.equal((await get(memberPath, alice)).pendingCount, 1);
assert.equal((await get(`${memberPath}?myOnly=true`, owner)).agreements.length, 0);

noPrivate(await get(memberPath, carol));

assert.equal(
  (await get(`${memberPath}?query=${encodeURIComponent(privateTerms)}`, carol)).agreements.length,
  0,
);

await api("GET", `${agreementPath(main.id)}?obligationId=${secondItem.id}`, undefined, alice, 404);
await reject(
  main.id,
  "SUBMIT_PROOF",
  owner,
  { ...itemTarget(firstItem), evidenceText: "운영자 대리 제출 차단" },
  403,
);
await reject(
  main.id,
  "SUBMIT_PROOF",
  carol,
  { ...itemTarget(firstItem), evidenceText: "다른 회원 항목 접근 차단" },
  404,
);

// A review must refer to the latest immutable proof, and reopening must refer to the latest resolution.
for (const evidenceUrl of [
  "http://example.com/proof",
  "javascript:alert(1)",
  "https://user:pass@example.com/proof",
  "https:///proof",
]) {
  await api(
    "POST",
    eventPath(main.id),
    eventBody("SUBMIT_PROOF", activate.event.version, null, {
      ...itemTarget(firstItem),
      evidenceText: "형식 검증",
      evidenceUrl,
    }),
    alice,
    400,
  );
}

await api(
  "POST",
  eventPath(main.id),
  eventBody("SUBMIT_PROOF", activate.event.version, null, {
    ...itemTarget(firstItem),
    evidenceText: " ",
  }),
  alice,
  400,
);

const proofOne = await submit(main.id, firstItem, alice);

assert.equal(proofOne.event.toStatusCode, "SUBMITTED");

const submittedRow = itemRow(await detail(main.id, alice), firstItem);

assert.deepEqual(
  [submittedRow.latestSubmission.eventId, submittedRow.latestSubmission.evidenceText],
  [proofOne.event.id, privateProof],
);
assert.equal((await get(memberPath, alice)).pendingCount, 0);
assert.equal((await get(adminPath)).reviewCount, 1);

replay(await post(eventPath(main.id), proofOne.body, alice), proofOne.event);
await api(
  "POST",
  eventPath(main.id),
  { ...proofOne.body, evidenceText: "같은 UUID의 다른 증빙" },
  alice,
  409,
);
await reject(main.id, "VERIFY_PROOF", alice, sourceTarget(proofOne), 403);
await reject(main.id, "VERIFY_PROOF", viewer, sourceTarget(proofOne), 403);
await api(
  "POST",
  eventPath(main.id),
  eventBody("VERIFY_PROOF", proofOne.event.version, null, itemTarget(firstItem)),
  owner,
  400,
);

const returned = await perform(
  main.id,
  "RETURN_PROOF",
  owner,
  sourceTarget(proofOne),
  "제공 사실을 확인할 자료를 보완해주세요.",
);

assert.equal(returned.event.toStatusCode, "RETURNED");

const proofTwo = await submit(main.id, firstItem, alice, `${privateProof} 보완본`);
const beforeOldProof = await detail(main.id);

await reject(main.id, "VERIFY_PROOF", owner, sourceTarget(proofOne));

assert.deepEqual(await detail(main.id), beforeOldProof);

const verified = await perform(main.id, "VERIFY_PROOF", owner, sourceTarget(proofTwo), null);

assert.equal(verified.event.toStatusCode, "VERIFIED");
assert.equal(itemRow(await detail(main.id), firstItem).latestResolutionEventId, verified.event.id);

const reopen = await perform(
  main.id,
  "REOPEN_OBLIGATION",
  owner,
  sourceTarget(verified),
  "확인했던 이행 기록을 정정합니다.",
);

assert.equal(reopen.event.toStatusCode, "OPEN");

await reject(main.id, "VERIFY_PROOF", owner, sourceTarget(proofTwo));

const unfulfilled = await perform(
  main.id,
  "MARK_UNFULFILLED",
  owner,
  itemTarget(firstItem),
  "현재까지 제공되지 않음을 기록합니다.",
);

await reject(main.id, "REOPEN_OBLIGATION", owner, sourceTarget(verified));
await perform(main.id, "REOPEN_OBLIGATION", owner, sourceTarget(unfulfilled));

const proofThree = await submit(main.id, firstItem, alice);
const reviewVersion = proofThree.event.version;
const reviewBodies = [
  eventBody("VERIFY_PROOF", reviewVersion, null, sourceTarget(proofThree)),
  eventBody("RETURN_PROOF", reviewVersion, "동시 검토에서 보완 요청", sourceTarget(proofThree)),
];
const reviewAttempts = await Promise.all(
  reviewBodies.map((entry, index) =>
    api("POST", eventPath(main.id), entry, [owner, manager][index], null),
  ),
);

assert.deepEqual(reviewAttempts.map((entry) => entry.status).sort(), [200, 409]);

if (reviewAttempts[1].status === 200) {
  const correctedProof = await submit(main.id, firstItem, alice);

  await perform(main.id, "VERIFY_PROOF", owner, sourceTarget(correctedProof), null);
}

const verifiedMain = await detail(main.id);

assert.equal(itemRow(verifiedMain, firstItem).statusCode, "VERIFIED");

replay(await post(eventPath(main.id), proofOne.body, alice), proofOne.event);

assert.equal(itemRow(await detail(main.id), firstItem).statusCode, "VERIFIED");

const proofBob = await submit(main.id, secondItem, bob, "파트너 제공 물품 수령 확인");

await reject(
  main.id,
  "VERIFY_PROOF",
  owner,
  { obligationId: secondItem.id, sourceEventId: proofOne.event.id },
  404,
);
await perform(main.id, "VERIFY_PROOF", owner, sourceTarget(proofBob), null);

assert.deepEqual(
  [
    (await detail(main.id)).agreement.verifiedCount,
    (await detail(main.id)).agreement.totalObligations,
  ],
  [2, 2],
);

await reject(main.id, "CLOSE_AGREEMENT");

// Delivered obligations do not release a still-valid exclusive category. Date endpoints are inclusive.
const competing = await ready("이행 완료 후에도 배타권 유지", {
  scopeCode: "EQUIPMENT",
  exclusive: false,
});

await reject(competing.agreement.id, "ACTIVATE");

const touching = await ready("배타권 마지막 날짜 겹침", {
  scopeCode: "EQUIPMENT",
  startsOn: dateAfter(today, 7),
  endsOn: dateAfter(today, 14),
});

await reject(touching.agreement.id, "ACTIVATE");

const adjacent = await ready("배타권 다음 날짜부터 협력", {
  scopeCode: "EQUIPMENT",
  startsOn: dateAfter(today, 8),
  endsOn: dateAfter(today, 14),
});

await perform(adjacent.agreement.id, "ACTIVATE", owner, {}, null);
await reject(adjacent.agreement.id, "SUBMIT_PROOF", alice, {
  ...itemTarget(adjacent.clubItem),
  evidenceText: "시작일 전 이행 제출 차단",
});

assert.ok(
  !itemRow(await detail(adjacent.agreement.id, alice), adjacent.clubItem).allowedActions.includes(
    "SUBMIT_PROOF",
  ),
);

const nonexclusive = [
  await ready("비배타 협력 A", { scopeCode: "FOOD_BEVERAGE" }),
  await ready("비배타 협력 B", { scopeCode: "FOOD_BEVERAGE" }),
];

for (const entry of nonexclusive) {
  await perform(entry.agreement.id, "ACTIVATE", owner, {}, null);
}

const exclusiveAfterShared = await ready("기존 비배타 협력에 배타 추가 금지", {
  scopeCode: "FOOD_BEVERAGE",
  exclusive: true,
});

await reject(exclusiveAfterShared.agreement.id, "ACTIVATE");

const categoryRace = [
  await ready("동시 배타 활성화 A", { scopeCode: "APPAREL", exclusive: true }),
  await ready("동시 배타 활성화 B", { scopeCode: "APPAREL", exclusive: false }),
];
const categoryBodies = categoryRace.map(() => eventBody("ACTIVATE", 2, null));
const categoryAttempts = await Promise.all(
  categoryRace.map((entry, index) =>
    api("POST", eventPath(entry.agreement.id), categoryBodies[index], owner, null),
  ),
);

assert.deepEqual(categoryAttempts.map((entry) => entry.status).sort(), [200, 409]);

for (const [index, entry] of categoryRace.entries()) {
  const current = await detail(entry.agreement.id);

  assert.deepEqual(
    [current.agreement.statusCode, current.agreement.version, current.events.length],
    categoryAttempts[index].status === 200 ? ["ACTIVE", 3, 4] : ["DRAFT", 2, 3],
  );
}

const categoryWinner = categoryAttempts.findIndex((entry) => entry.status === 200);
const terminatedRace = await perform(
  categoryRace[categoryWinner].agreement.id,
  "TERMINATE_AGREEMENT",
  owner,
  {},
  "협력의 남은 기간을 조기 종료합니다.",
);

assert.equal(terminatedRace.event.toStatusCode, "TERMINATED");
assert.equal(
  (await detail(categoryRace[categoryWinner].agreement.id)).agreement.terminatedOn,
  today,
);

await perform(categoryRace[1 - categoryWinner].agreement.id, "ACTIVATE", owner, {}, null);

// A draft period change may invalidate due dates, but activation must never silently repair them.
const invalidDraft = await ready("기간 변경과 담당자 상태 검증");
const shiftedBody = agreementBody("기간을 변경한 초안", {
  startsOn: dateAfter(today, 1),
  expectedVersion: 2,
});

await put(agreementPath(invalidDraft.agreement.id, true), shiftedBody);

assert.equal((await detail(invalidDraft.agreement.id)).agreement.invalidObligationCount, 2);

await reject(invalidDraft.agreement.id, "ACTIVATE");
await put(
  `${agreementPath(invalidDraft.agreement.id, true)}/obligations/${invalidDraft.clubItem.id}`,
  obligationBody("CLUB", alice, 3, "모임 제공", dateAfter(today, 1)),
);
await put(
  `${agreementPath(invalidDraft.agreement.id, true)}/obligations/${invalidDraft.partnerItem.id}`,
  obligationBody("PARTNER", bob, 4, "파트너 제공", dateAfter(today, 1)),
);

assert.equal((await detail(invalidDraft.agreement.id)).agreement.invalidObligationCount, 0);

await setStatus(alice, "DORMANT");

assert.ok(
  !(await get(`${adminPath}/members`)).members.some(
    (entry) => entry.clubProfileId === profileId(alice),
  ),
);
assert.equal((await detail(invalidDraft.agreement.id)).agreement.invalidObligationCount, 1);

await reject(invalidDraft.agreement.id, "ACTIVATE");
await api(
  "POST",
  `${agreementPath(invalidDraft.agreement.id, true)}/obligations`,
  obligationBody("CLUB", alice, 5, "휴면 담당자 추가", dateAfter(today, 1)),
  owner,
  409,
);
await setStatus(alice, "ACTIVE");
await perform(invalidDraft.agreement.id, "ACTIVATE", owner, {}, null);

// Reassignment revokes both selected reads and old proof UUID replay; the new coordinator receives history.
const handover = await ready("현재 담당자만 증빙 접근");

await perform(handover.agreement.id, "ACTIVATE", owner, {}, null);

const oldProof = await submit(handover.agreement.id, handover.clubItem, alice);
const reassigned = await perform(
  handover.agreement.id,
  "REASSIGN",
  owner,
  { ...itemTarget(handover.clubItem), assigneeProfileId: profileId(carol) },
  "내부 협력 담당자를 변경합니다.",
);

assert.equal(reassigned.event.toStatusCode, "OPEN");

const oldOwnerPublic = await detail(handover.agreement.id, alice);

assert.equal(oldOwnerPublic.obligations.length, 0);

noPrivate(oldOwnerPublic);

assert.ok(!oldOwnerPublic.events.some((entry) => entry.obligationId === handover.clubItem.id));

await api(
  "GET",
  `${agreementPath(handover.agreement.id)}?obligationId=${handover.clubItem.id}`,
  undefined,
  alice,
  404,
);
await api("POST", eventPath(handover.agreement.id), oldProof.body, alice, 404);

const newOwner = await detail(handover.agreement.id, carol);

assert.equal(newOwner.agreement.terms, null);
assert.equal(itemRow(newOwner, handover.clubItem).statusCode, "OPEN");
assert.ok(
  newOwner.events.some(
    (entry) => entry.id === oldProof.event.id && entry.evidenceText === privateProof,
  ),
);

await reject(handover.agreement.id, "VERIFY_PROOF", owner, sourceTarget(oldProof));
await reject(handover.agreement.id, "REASSIGN", owner, {
  ...itemTarget(handover.clubItem),
  assigneeProfileId: profileId(carol),
});

const handedProof = await submit(
  handover.agreement.id,
  handover.clubItem,
  carol,
  "새 담당자가 다시 확인한 이행 증빙",
);

await perform(handover.agreement.id, "VERIFY_PROOF", owner, sourceTarget(handedProof), null);
await setStatus(bob, "DORMANT");
await api("GET", agreementPath(handover.agreement.id), undefined, bob, 404);
await perform(
  handover.agreement.id,
  "REASSIGN",
  owner,
  { ...itemTarget(handover.partnerItem), assigneeProfileId: profileId(carol) },
  "휴면 담당자의 미처리 항목 인계",
);
await setStatus(bob, "ACTIVE");

// One UUID cannot mutate different agreements, and exact simultaneous retry only creates one event.
const keyAgreements = [await ready("작업 번호 범위 A"), await ready("작업 번호 범위 B")];
const collisionBody = eventBody("ACTIVATE", 2, null);
const collisionAttempts = await Promise.all(
  keyAgreements.map((entry) =>
    api("POST", eventPath(entry.agreement.id), collisionBody, owner, null),
  ),
);

assert.deepEqual(collisionAttempts.map((entry) => entry.status).sort(), [200, 409]);

for (const [index, entry] of keyAgreements.entries()) {
  const current = await detail(entry.agreement.id);

  assert.deepEqual(
    [current.agreement.version, current.events.length, current.agreement.statusCode],
    collisionAttempts[index].status === 200 ? [3, 4, "ACTIVE"] : [2, 3, "DRAFT"],
  );
}

const exact = await ready("응답 유실 후 동일 활성화 재시도");
const exactBody = eventBody("ACTIVATE", 2, null);
const exactResults = await Promise.all(
  [0, 1].map(() => post(eventPath(exact.agreement.id), exactBody)),
);

replay(exactResults[0], exactResults[1]);

assert.deepEqual(
  [
    (await detail(exact.agreement.id)).agreement.version,
    (await detail(exact.agreement.id)).events.length,
  ],
  [3, 4],
);

await reject(exact.agreement.id, "MARK_UNFULFILLED", owner, itemTarget(firstItem), 404);
await api(
  "GET",
  `${agreementPath(exact.agreement.id)}?obligationId=${firstItem.id}`,
  undefined,
  owner,
  404,
);

async function deadline(id, phase) {
  const response = await fetch(
    `${base}/__journey-fixture/sponsorships/${id}/expired?clubId=${clubId}&phase=${phase}`,
    {
      method: "POST",
      headers: { "X-Journey-Fixture": "semo-disposable-h2" },
      signal: AbortSignal.timeout(5000),
    },
  );

  requests++;

  assert.equal(response.status, 200);

  const value = await response.json();

  assert.equal(value.fixture, "semo-disposable-h2");
  assert.equal(value.updated, 1);
}

// Expiry permits late proof and honest reconciliation; closing is only after the inclusive end date.
await deadline(main.id, "DUE");
await reject(main.id, "CLOSE_AGREEMENT");
await deadline(main.id, "EXPIRED");

assert.ok((await get(adminPath)).closingCount >= 1);

const closeMain = await perform(
  main.id,
  "CLOSE_AGREEMENT",
  owner,
  {},
  "협력 기간과 이행 확인을 모두 마쳤습니다.",
);

assert.equal(closeMain.event.toStatusCode, "CLOSED");

const mainClosed = await detail(main.id);

replay(
  mainClosed.events.find((entry) => entry.id === proofOne.event.id),
  proofOne.event,
);
await reject(main.id, "REOPEN_OBLIGATION", owner, {
  obligationId: firstItem.id,
  sourceEventId: itemRow(mainClosed, firstItem).latestResolutionEventId,
});
await reject(main.id, "TERMINATE_AGREEMENT");

const late = await ready("기한 후 증빙과 미이행 종결");

await perform(late.agreement.id, "ACTIVATE", owner, {}, null);
await deadline(late.agreement.id, "EXPIRED");

const lateHome = await get(memberPath, alice);

assert.ok(lateHome.pendingCount >= 1);
assert.ok(lateHome.overdueCount >= 1);

await reject(late.agreement.id, "CLOSE_AGREEMENT");

const lateProof = await submit(
  late.agreement.id,
  late.clubItem,
  alice,
  "기한 후 접수된 실제 이행 자료",
);

await perform(late.agreement.id, "VERIFY_PROOF", owner, sourceTarget(lateProof), null);
await perform(
  late.agreement.id,
  "MARK_UNFULFILLED",
  owner,
  itemTarget(late.partnerItem),
  "파트너 제공 항목이 이행되지 않았습니다.",
);
await perform(late.agreement.id, "CLOSE_AGREEMENT");

const lateClosed = await detail(late.agreement.id);

assert.deepEqual(
  [
    lateClosed.agreement.verifiedCount,
    lateClosed.agreement.unfulfilledCount,
    lateClosed.agreement.statusCode,
  ],
  [1, 1, "CLOSED"],
);

// Renewal is a fresh draft linked to a stable source, with no copied obligations or past proofs.
const renewal = await create("다음 기간의 새 협력", {
  scopeCode: "EQUIPMENT",
  previousAgreementId: main.id,
});

assert.deepEqual(
  [renewal.statusCode, renewal.previousAgreementId, renewal.totalObligations, renewal.version],
  ["DRAFT", main.id, 0, 0],
);
assert.equal((await detail(renewal.id)).obligations.length, 0);
assert.equal((await detail(renewal.id)).events.length, 1);

await reject(renewal.id, "ACTIVATE");

assert.deepEqual(await detail(main.id), mainClosed);

await api(
  "PUT",
  agreementPath(renewal.id, true),
  agreementBody("이전 협력 바꾸기", { expectedVersion: 0 }),
  owner,
  400,
);
await api(
  "POST",
  `${adminPath}/agreements`,
  agreementBody("초안은 갱신 원본이 아님", { previousAgreementId: renewal.id }),
  owner,
  409,
);
await add(renewal.id, "CLUB", alice);
await add(renewal.id, "PARTNER", bob);
await perform(renewal.id, "ACTIVATE", owner, {}, null);

const renewedDetail = await detail(renewal.id);

assert.equal(renewedDetail.agreement.verifiedCount, 0);
assert.ok(
  renewedDetail.obligations.every(
    (entry) =>
      entry.statusCode === "OPEN" &&
      entry.latestSubmission === null &&
      entry.latestResolutionEventId === null,
  ),
);
assert.deepEqual(await detail(main.id), mainClosed);

await api(
  "POST",
  `${adminPath}/agreements`,
  agreementBody("활성 원본과 겹친 갱신", {
    previousAgreementId: adjacent.agreement.id,
    startsOn: dateAfter(today, 14),
    endsOn: dateAfter(today, 20),
  }),
  owner,
  409,
);

const earlyRenewal = await create("조기 종료 당일부터 새 협력", {
  scopeCode: "APPAREL",
  exclusive: true,
  previousAgreementId: categoryRace[categoryWinner].agreement.id,
});

assert.deepEqual(
  [earlyRenewal.previousAgreementId, earlyRenewal.totalObligations],
  [categoryRace[categoryWinner].agreement.id, 0],
);

await add(earlyRenewal.id, "CLUB", alice);
await add(earlyRenewal.id, "PARTNER", bob);
await reject(earlyRenewal.id, "ACTIVATE");

const selectedClosed = await get(
  `${memberPath}?agreementId=${main.id}&status=DRAFT&myOnly=true&query=없는검색`,
  carol,
);

assert.deepEqual(
  selectedClosed.agreements.map((entry) => entry.id),
  [main.id],
);

// Removing delegated access removes private terms/history and command replay, not just the admin URL.
const roleLoss = await ready("운영 권한 회수와 기록 공개 범위");
const roleActivation = await perform(roleLoss.agreement.id, "ACTIVATE", manager, {}, null, true);
const roleProof = await submit(roleLoss.agreement.id, roleLoss.clubItem, alice);
const roleReview = await perform(
  roleLoss.agreement.id,
  "VERIFY_PROOF",
  manager,
  sourceTarget(roleProof),
  null,
  true,
);

await setPositions(manager, []);
await api("GET", agreementPath(roleLoss.agreement.id, true), undefined, manager, 403);
await api("POST", eventPath(roleLoss.agreement.id, true), roleReview.body, manager, 403);
await api("POST", eventPath(roleLoss.agreement.id), roleReview.body, manager, 404);
await api("POST", eventPath(roleLoss.agreement.id), roleActivation.body, manager, 403);

const roleLost = await detail(roleLoss.agreement.id, manager);

assert.deepEqual(
  [
    roleLost.canViewAdmin,
    roleLost.canManage,
    roleLost.agreement.terms,
    roleLost.obligations.length,
  ],
  [false, false, null, 0],
);

noPrivate(roleLost);

assert.ok(!roleLost.events.some((entry) => entry.id === roleReview.event.id));

await api("GET", agreementPath(earlyRenewal.id), undefined, manager, 404);

const selfViewer = await ready("조회 담당자의 본인 증빙 권한");

await put(
  `${agreementPath(selfViewer.agreement.id, true)}/obligations/${selfViewer.clubItem.id}`,
  obligationBody("CLUB", viewer, 2),
);
await perform(selfViewer.agreement.id, "ACTIVATE", owner, {}, null);

const viewerProof = await perform(
  selfViewer.agreement.id,
  "SUBMIT_PROOF",
  viewer,
  { ...itemTarget(selfViewer.clubItem), evidenceText: "조회 담당자의 본인 증빙" },
  null,
  true,
);

await setPositions(viewer, []);
await api("POST", eventPath(selfViewer.agreement.id, true), viewerProof.body, viewer, 403);
replay(await post(eventPath(selfViewer.agreement.id), viewerProof.body, viewer), viewerProof.event);

assert.equal((await detail(selfViewer.agreement.id, viewer)).agreement.terms, null);

// Batch cancellation and termination must reach beyond the first 30 obligations without false verification.
async function bulkDraft(title, quantity = 31) {
  const agreement = await create(title);
  const items = [];

  for (let index = 0; index < quantity; index++) {
    items.push(
      await post(
        `${agreementPath(agreement.id, true)}/obligations`,
        obligationBody(
          index % 2 === 0 ? "CLUB" : "PARTNER",
          index % 2 === 0 ? alice : bob,
          index,
          `제공 항목 ${index}`,
        ),
      ),
    );
  }

  return { agreement, items };
}

async function allObligations(id, quantity = 31) {
  const first = await detail(id),
    second = await get(`${agreementPath(id)}?obligationPage=1`);

  assert.deepEqual(
    [
      first.obligations.length,
      first.hasMoreObligations,
      second.obligations.length,
      second.hasMoreObligations,
    ],
    [30, true, quantity - 30, false],
  );

  const rows = [...first.obligations, ...second.obligations];

  assert.equal(new Set(rows.map((entry) => entry.id)).size, quantity);

  return rows;
}

async function allEvents(id) {
  const first = await detail(id);
  const rows = [...first.events];
  let page = 0,
    hasMore = first.hasMoreEvents;

  while (hasMore) {
    assert.ok(page < 10, "변경 이력 페이지가 종료되지 않습니다.");

    const next = await get(`${agreementPath(id)}?eventPage=${++page}`);

    rows.push(...next.events);
    hasMore = next.hasMoreEvents;
  }

  assert.equal(new Set(rows.map((entry) => entry.id)).size, rows.length);

  return rows;
}

const bulkCancel = await bulkDraft("31개 초안 제공 항목 취소");

await allObligations(bulkCancel.agreement.id);

const cancelled = await perform(bulkCancel.agreement.id, "CANCEL_AGREEMENT");

assert.deepEqual([cancelled.event.toStatusCode, cancelled.event.version], ["CANCELLED", 32]);
assert.ok(
  (await allObligations(bulkCancel.agreement.id)).every(
    (entry) => entry.statusCode === "CANCELLED",
  ),
);
assert.equal((await detail(bulkCancel.agreement.id)).agreement.totalObligations, 0);

const cancellationEvents = (await allEvents(bulkCancel.agreement.id)).filter(
  (entry) => entry.actionCode === "CANCEL_OBLIGATION",
);

assert.equal(cancellationEvents.length, 31);
assert.ok(cancellationEvents.every((entry) => entry.version === 32));

replay(await post(eventPath(bulkCancel.agreement.id), cancelled.body), cancelled.event);
await api("GET", agreementPath(bulkCancel.agreement.id), undefined, alice, 404);
await api(
  "POST",
  `${adminPath}/agreements`,
  agreementBody("취소된 초안의 갱신 차단", { previousAgreementId: bulkCancel.agreement.id }),
  owner,
  409,
);

const bulkTerminate = await bulkDraft("확인 1개와 미처리 31개 제공 항목 조기 종료", 32);

await perform(bulkTerminate.agreement.id, "ACTIVATE", owner, {}, null);

const bulkProof = await submit(
  bulkTerminate.agreement.id,
  bulkTerminate.items[0],
  alice,
  "이미 이행한 제공 항목",
);
const bulkVerify = await perform(
  bulkTerminate.agreement.id,
  "VERIFY_PROOF",
  owner,
  sourceTarget(bulkProof),
  null,
);
const pendingProof = await submit(
  bulkTerminate.agreement.id,
  bulkTerminate.items[1],
  bob,
  "아직 검토 전인 제공 항목",
);
const returnedProof = await submit(
  bulkTerminate.agreement.id,
  bulkTerminate.items[2],
  alice,
  "보완이 필요한 제공 항목",
);

await perform(bulkTerminate.agreement.id, "RETURN_PROOF", owner, sourceTarget(returnedProof));

const terminated = await perform(
  bulkTerminate.agreement.id,
  "TERMINATE_AGREEMENT",
  owner,
  {},
  "확인되지 않은 제공 항목을 미이행으로 조기 종결합니다.",
);
const terminatedRows = await allObligations(bulkTerminate.agreement.id, 32);

assert.equal(terminatedRows.filter((entry) => entry.statusCode === "VERIFIED").length, 1);
assert.equal(terminatedRows.filter((entry) => entry.statusCode === "UNFULFILLED").length, 31);

const terminatedDetail = await detail(bulkTerminate.agreement.id);

assert.deepEqual(
  [
    terminatedDetail.agreement.statusCode,
    terminatedDetail.agreement.verifiedCount,
    terminatedDetail.agreement.unfulfilledCount,
    terminatedDetail.agreement.terminatedOn,
  ],
  ["TERMINATED", 1, 31, today],
);

const terminationEvents = await allEvents(bulkTerminate.agreement.id);
const unfulfilledEvents = terminationEvents.filter(
  (entry) => entry.actionCode === "MARK_UNFULFILLED",
);

assert.equal(unfulfilledEvents.length, 31);
assert.ok(unfulfilledEvents.every((entry) => entry.version === terminated.event.version));

replay(
  terminationEvents.find((entry) => entry.id === bulkVerify.event.id),
  bulkVerify.event,
);
replay(
  terminationEvents.find((entry) => entry.id === pendingProof.event.id),
  pendingProof.event,
);
replay(await post(eventPath(bulkTerminate.agreement.id), terminated.body), terminated.event);
await reject(bulkTerminate.agreement.id, "REOPEN_OBLIGATION", owner, sourceTarget(bulkVerify));
await reject(bulkTerminate.agreement.id, "VERIFY_PROOF", owner, sourceTarget(pendingProof));

const selectedItem = await get(
  `${agreementPath(bulkTerminate.agreement.id)}?obligationPage=10000&obligationId=${bulkTerminate.items[0].id}`,
  alice,
);

assert.deepEqual(
  selectedItem.obligations.map((entry) => entry.id),
  [bulkTerminate.items[0].id],
);

for (const query of ["obligationPage=-1", "eventPage=10001", "obligationId=0"]) {
  await api("GET", `${agreementPath(main.id)}?${query}`, undefined, owner, 400);
}

// Public pagination never includes draft agreements, even if the operator created enough for two pages.
const feedPrefix = `협력 페이지 ${run}`;
const feedAgreements = [];

for (let index = 0; index < 31; index++) {
  feedAgreements.push(await create(`${feedPrefix} ${index}`));
}

const feedQuery = `query=${encodeURIComponent(feedPrefix)}&status=DRAFT`;
const feedFirst = await get(`${adminPath}?${feedQuery}&page=0`);
const feedSecond = await get(`${adminPath}?${feedQuery}&page=1`);

assert.deepEqual(
  [
    feedFirst.agreements.length,
    feedFirst.hasMore,
    feedSecond.agreements.length,
    feedSecond.hasMore,
  ],
  [30, true, 1, false],
);
assert.deepEqual(
  [...feedFirst.agreements, ...feedSecond.agreements].map((entry) => entry.id),
  [...feedAgreements].reverse().map((entry) => entry.id),
);
assert.equal((await get(`${memberPath}?${feedQuery}`, carol)).agreements.length, 0);

noPrivate(await get(`${memberPath}?status=ALL`, carol));

const otherClub = await post("/clubs", {
  name: `후원 협력 타 모임 ${run}`,
  membershipPolicy: "OPEN",
});
const otherPath = `/clubs/${otherClub.clubId}`;

await put(`${otherPath}/features`, { enabledFeatureKeys: ["SPONSORSHIP"] });
await api("GET", `${otherPath}/more/sponsorships/agreements/${main.id}`, undefined, owner, 404);
await api(
  "POST",
  `${otherPath}/more/sponsorships/agreements/${main.id}/events`,
  eventBody("CLOSE_AGREEMENT", 0, "다른 모임 협력"),
  owner,
  404,
);
await api(
  "POST",
  `${otherPath}/admin/more/sponsorships/agreements`,
  agreementBody("다른 모임 원본 갱신 차단", { previousAgreementId: main.id }),
  owner,
  404,
);

const foreignProfile = (await get(`${otherPath}/profile`)).clubProfile.clubProfileId;

await api(
  "POST",
  `${agreementPath(earlyRenewal.id, true)}/obligations`,
  { ...obligationBody("CLUB", owner, 2), assigneeProfileId: foreignProfile },
  owner,
  404,
);

const otherAgreement = await post(
  `${otherPath}/admin/more/sponsorships/agreements`,
  agreementBody("다른 모임 독립 배타권과 작업 번호", { scopeCode: "EQUIPMENT", exclusive: true }),
);

for (const [index, party] of ["CLUB", "PARTNER"].entries()) {
  await post(`${otherPath}/admin/more/sponsorships/agreements/${otherAgreement.id}/obligations`, {
    ...obligationBody(party, owner, index),
    assigneeProfileId: foreignProfile,
  });
}

const otherActivation = await post(
  `${otherPath}/more/sponsorships/agreements/${otherAgreement.id}/events`,
  collisionBody,
);

assert.equal(otherActivation.toStatusCode, "ACTIVE");

const beforeOff = await detail(main.id, alice);

await put(`${path}/features`, { enabledFeatureKeys: [] });

for (const target of [memberPath, adminPath, agreementPath(main.id), `${adminPath}/members`]) {
  await api("GET", target, undefined, owner, 403);
}

await api("POST", eventPath(main.id), proofOne.body, alice, 403);
await api("POST", eventPath(bulkTerminate.agreement.id), terminated.body, owner, 403);
await api("POST", `${adminPath}/agreements`, agreementBody("기능 중지 후 생성"), owner, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["SPONSORSHIP"] });

assert.deepEqual(await detail(main.id, alice), beforeOff);
assert.deepEqual(await detail(bulkTerminate.agreement.id), terminatedDetail);

replay(await post(eventPath(main.id), proofOne.body, alice), proofOne.event);

assert.ok(
  (await get(`${path}/more/summary`)).features.some((entry) => entry.featureKey === "SPONSORSHIP"),
);

console.log(
  JSON.stringify(
    {
      result: "PASS",
      requests,
      clubId,
      agreementId: main.id,
      obligationId: firstItem.id,
      bulkAgreementId: bulkTerminate.agreement.id,
      owner,
      alice,
      bob,
      carol,
      viewer,
      manager,
      exclusivityStatuses: categoryAttempts.map((entry) => entry.status),
      reviewStatuses: reviewAttempts.map((entry) => entry.status),
      operationStatuses: collisionAttempts.map((entry) => entry.status),
    },
    null,
    2,
  ),
);
