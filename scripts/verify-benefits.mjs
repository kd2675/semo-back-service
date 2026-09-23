/** Exercises only journeyServer's disposable H2. No alternate API/database host is accepted. */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

const base = "http://127.0.0.1:30280/api/semo/v1";
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(fixture.status, 200);
assert.equal((await fixture.json()).fixture, "semo-disposable-h2");

const run = Date.now();
const owner = "semo-journey-owner";
const alice = `benefits-alice-${run}`;
const bob = `benefits-bob-${run}`;
const carol = `benefits-carol-${run}`;
const viewer = `benefits-viewer-${run}`;
const manager = `benefits-manager-${run}`;
const stranger = `benefits-stranger-${run}`;
const alicePrivate = `회원의 비공개 발급 메모 ${run}`;
const managerPrivate = `운영자의 비공개 사용 확인 메모 ${run}`;
let requests = 0;

function noPrivate(value) {
  const json = JSON.stringify(value);

  for (const note of [alicePrivate, managerPrivate]) {
    assert.ok(!json.includes(note), "공개 응답과 오류에 회원 발급·사용 메모를 공개하면 안 됩니다.");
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
    /\/more\/benefits(?:\/benefits\/\d+)?(?:\?|$)/.test(path) &&
    response.status !== 401
  ) {
    assert.match(
      response.headers.get("cache-control") ?? "",
      /(?:^|,)\s*no-store\b/i,
      "개인 발급·사용 이력은 성공·거부 응답 모두 HTTP 캐시에 남기지 않아야 합니다.",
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

const club = await post("/clubs", { name: `회원 혜택 운영 검증 ${run}`, membershipPolicy: "OPEN" });
const clubId = club.clubId;
const path = `/clubs/${clubId}`;
const memberPath = `${path}/more/benefits`;
const adminPath = `${path}/admin/more/benefits`;

for (const user of users) {
  await post(`${path}/join-requests`, {}, user);
}

await api("GET", memberPath, undefined, owner, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["MEMBERSHIP_BENEFIT"] });

const roles = {};

for (const accessLevel of ["VIEWER", "MANAGER"]) {
  roles[accessLevel] = (
    await post(`${path}/admin/more/roles`, {
      displayName: `혜택 ${accessLevel}`,
      positionCode: `BENEFIT_${accessLevel}`,
      iconName: "redeem",
      colorHex: "#0053dd",
      featureGrants: [
        {
          featureKey: "MEMBERSHIP_BENEFIT",
          accessLevel,
          policyVersion: 1,
          sensitivePermissionKeys: [],
        },
      ],
    })
  ).position;
}

const profiles = new Map();

for (const user of users) {
  profiles.set(user, (await get(`${path}/profile`, user)).clubProfile);
}

const roster = (await get(`${path}/admin/members`)).members;

const member = (user) =>
  roster.find((row) => row.clubProfileId === profiles.get(user).clubProfileId);

const setPositions = (user, clubPositionIds) =>
  put(`${path}/admin/members/${member(user).clubMemberId}/positions`, { clubPositionIds });

const setStatus = (user, membershipStatus) =>
  put(`${path}/admin/members/${member(user).clubMemberId}/status`, { membershipStatus });

await setPositions(viewer, [roles.VIEWER.clubPositionId]);
await setPositions(manager, [roles.MANAGER.clubPositionId]);

const features = await get(`${path}/features`);

assert.deepEqual(
  features.filter((row) => row.enabled && !row.mandatory).map((row) => row.featureKey),
  ["MEMBERSHIP_BENEFIT"],
);

const feature = features.find((row) => row.featureKey === "MEMBERSHIP_BENEFIT");

assert.deepEqual(
  [feature.userPath, feature.adminPath],
  [`/clubs/${clubId}/more/benefits`, `/clubs/${clubId}/admin/more/benefits`],
);

await api("GET", memberPath, undefined, null, 401);
await api("GET", memberPath, undefined, stranger, 404);
await api("GET", adminPath, undefined, alice, 403);

const viewerHome = await get(adminPath, viewer);

assert.deepEqual([viewerHome.canViewAdmin, viewerHome.canManage], [true, false]);

const memberHome = await get(memberPath, alice);

assert.deepEqual(
  [memberHome.canViewAdmin, memberHome.canManage, memberHome.pendingCount, memberHome.overdueCount],
  [false, false, 0, 0],
);
assert.match(memberHome.serverToday, /^\d{4}-\d{2}-\d{2}$/);

const today = memberHome.serverToday;

for (const query of [
  "page=-1",
  "page=10001",
  "status=INVALID",
  "benefitId=0",
  `query=${"x".repeat(101)}`,
]) {
  await api("GET", `${memberPath}?${query}`, undefined, alice, 400);
}

const benefitPath = (id, admin = false) => `${admin ? adminPath : memberPath}/benefits/${id}`;

const eventPath = (id, admin = false) => `${benefitPath(id, admin)}/events`;

const detail = (id, user = owner, admin = false) => get(benefitPath(id, admin), user);

const benefitBody = (title, totalQuantity = 2, perMemberLimit = 1) => ({
  title,
  description: "모임 구성원의 비금전 혜택입니다.",
  redemptionInstructions: "운영자에게 회원 이름과 발급 내역을 확인받고 이용하세요.",
  startsOn: today,
  endsOn: dateAfter(today, 7),
  totalQuantity,
  perMemberLimit,
  expectedVersion: null,
});

const create = (title, totalQuantity = 2, perMemberLimit = 1) =>
  post(`${adminPath}/benefits`, benefitBody(title, totalQuantity, perMemberLimit));

const eventBody = (actionCode, expectedVersion, note, target = {}) => ({
  operationKey: randomUUID(),
  actionCode,
  expectedVersion,
  issuanceId: null,
  redemptionEventId: null,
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
  const body = eventBody(action, current.benefit.version, note, target);

  return { event: await post(eventPath(id, admin), body, user), body };
}

const issue = (id, user, note = null) => perform(id, "ISSUE", user, {}, note);

const issuanceTarget = (issued) => ({ issuanceId: issued.event.issuanceId });

const reverseTarget = (redeemed) => ({
  issuanceId: redeemed.event.issuanceId,
  redemptionEventId: redeemed.event.id,
});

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
    eventBody(action, current.benefit.version, note, target),
    user,
    expected,
  );
}

function counts(benefit, committed, issued, redeemed, expired) {
  assert.deepEqual(
    [benefit.committedQuantity, benefit.issuedCount, benefit.redeemedCount, benefit.expiredCount],
    [committed, issued, redeemed, expired],
  );
  assert.equal(
    benefit.committedQuantity,
    benefit.issuedCount + benefit.redeemedCount + benefit.expiredCount,
  );
}

const row = (result, issued) =>
  result.issuances.find((entry) => entry.id === issued.event.issuanceId);

// Metadata uses strict whole quantities and Korean dates, then freezes after the first issuance.
const body = benefitBody("첫 회원 혜택");

await api("POST", `${adminPath}/benefits`, body, viewer, 403);
await api("POST", `${adminPath}/benefits`, body, alice, 403);

for (const totalQuantity of [null, 0, 1000001, 1.5, "1", 2147483648]) {
  await api("POST", `${adminPath}/benefits`, { ...body, totalQuantity }, owner, 400);
}

for (const perMemberLimit of [null, 0, 101, 1.5, "1", 2147483648]) {
  await api("POST", `${adminPath}/benefits`, { ...body, perMemberLimit }, owner, 400);
}

for (const changes of [
  { title: " " },
  { title: "x".repeat(121) },
  { description: " " },
  { description: "x".repeat(2001) },
  { redemptionInstructions: " " },
  { redemptionInstructions: "x".repeat(2001) },
  { totalQuantity: 1, perMemberLimit: 2 },
  { expectedVersion: 0 },
  { startsOn: "2026-02-30" },
  { startsOn: "2026-9-08" },
  { startsOn: "1999-12-31" },
  { endsOn: "2101-01-01" },
  { startsOn: dateAfter(today, 8) },
  { endsOn: dateAfter(today, -1) },
  { endsOn: dateAfter(today, 366) },
]) {
  await api("POST", `${adminPath}/benefits`, { ...body, ...changes }, owner, 400);
}

const main = await post(`${adminPath}/benefits`, body);

assert.deepEqual(
  [main.statusCode, main.version, main.mine, main.remainingQuantity, main.myRemainingCount],
  ["ACTIVE", 0, false, 2, 1],
);

counts(main, 0, 0, 0, 0);

const edited = await put(benefitPath(main.id, true), {
  ...body,
  title: "비금전 회원 혜택",
  expectedVersion: 0,
});

assert.equal(edited.version, 1);

await api("PUT", benefitPath(main.id, true), { ...body, expectedVersion: 0 }, owner, 409);

for (const expectedVersion of [null, -1, 0.5, "1"]) {
  await api("PUT", benefitPath(main.id, true), { ...body, expectedVersion }, owner, 400);
}

for (const expectedVersion of [null, undefined, -1, 0.5, "1"]) {
  await api("POST", eventPath(main.id), eventBody("ISSUE", expectedVersion, null), alice, 400);
}

for (const note of ["", " ", "x".repeat(1001)]) {
  await api("POST", eventPath(main.id), eventBody("PAUSE_ISSUANCE", 1, note), owner, 400);
}

await api("POST", eventPath(main.id), eventBody("ISSUE", 1, "x".repeat(1001)), alice, 400);
await api(
  "POST",
  eventPath(main.id),
  { ...eventBody("ISSUE", 1, null), operationKey: "invalid" },
  alice,
  400,
);
await api("POST", eventPath(main.id), eventBody("UNKNOWN", 1, "잘못된 동작"), owner, 400);

for (const target of [{ issuanceId: 1 }, { redemptionEventId: 1 }]) {
  await api("POST", eventPath(main.id), eventBody("ISSUE", 1, null, target), alice, 400);
}

await api("POST", eventPath(main.id, true), eventBody("ISSUE", 1, null), alice, 403);

const aliceIssue = await issue(main.id, alice, alicePrivate);

assert.deepEqual(
  [aliceIssue.event.actionCode, aliceIssue.event.toStatusCode, aliceIssue.event.version],
  ["ISSUE", "ISSUED", 2],
);

replay(await post(eventPath(main.id), aliceIssue.body, alice), aliceIssue.event);
replay(
  await post(
    eventPath(main.id),
    {
      ...aliceIssue.body,
      operationKey: aliceIssue.body.operationKey.toUpperCase(),
      note: `  ${alicePrivate}  `,
    },
    alice,
  ),
  aliceIssue.event,
);
await api("POST", eventPath(main.id), aliceIssue.body, bob, 409);
await api(
  "POST",
  eventPath(main.id),
  { ...aliceIssue.body, note: "동일 UUID의 다른 내용" },
  alice,
  409,
);
await api("PUT", benefitPath(main.id, true), { ...body, expectedVersion: 2 }, owner, 409);

const bobIssue = await issue(main.id, bob);

counts((await detail(main.id)).benefit, 2, 2, 0, 0);

assert.deepEqual(
  [
    (await detail(main.id, carol)).benefit.remainingQuantity,
    (await detail(main.id, carol)).benefit.myRemainingCount,
  ],
  [0, 0],
);

await reject(main.id, "ISSUE", carol);
await reject(main.id, "REDEEM", alice, issuanceTarget(aliceIssue), 403);
await reject(main.id, "REDEEM", viewer, issuanceTarget(aliceIssue), 403);
await reject(main.id, "CANCEL_ISSUANCE", bob, issuanceTarget(aliceIssue), 404);

for (const issuanceId of [null, -1, 1.5, "1", 9223372036854776000]) {
  await api("POST", eventPath(main.id), eventBody("REDEEM", 3, null, { issuanceId }), owner, 400);
}

await api(
  "POST",
  eventPath(main.id),
  eventBody("REDEEM", 3, null, {
    ...issuanceTarget(aliceIssue),
    redemptionEventId: aliceIssue.event.id,
  }),
  owner,
  400,
);

const aliceBefore = await detail(main.id, alice);

assert.deepEqual(
  aliceBefore.issuances.map((entry) => entry.id),
  [aliceIssue.event.issuanceId],
);
assert.equal(aliceBefore.issuances[0].note, alicePrivate);

const unrelated = await detail(main.id, carol);

assert.equal(unrelated.issuances.length, 0);

noPrivate(unrelated);

assert.ok(
  unrelated.events.every((entry) =>
    [entry.note, entry.actorName, entry.memberName].every((value) => value === ""),
  ),
);

const viewerDetail = await detail(main.id, viewer);

assert.equal(viewerDetail.issuances.length, 2);
assert.equal(row(viewerDetail, aliceIssue).note, alicePrivate);

noPrivate(await get(memberPath, carol));

assert.equal(
  (await get(`${memberPath}?query=${encodeURIComponent(alicePrivate)}`, carol)).benefits.length,
  0,
);
assert.equal(
  (await get(`${memberPath}?myOnly=true&status=ALL`, owner)).benefits.length,
  0,
  "운영자가 생성·처리만 한 혜택은 본인 발급이 아닙니다.",
);

await api(
  "GET",
  `${benefitPath(main.id)}?issuanceId=${aliceIssue.event.issuanceId}`,
  undefined,
  bob,
  404,
);

// Pausing only stops issuance; original rights remain usable and corrections preserve the issue note.
await perform(main.id, "PAUSE_ISSUANCE");

const paused = await detail(main.id, alice);

assert.deepEqual(
  [paused.benefit.statusCode, paused.benefit.remainingQuantity, paused.benefit.myRemainingCount],
  ["PAUSED", 0, 0],
);
assert.equal((await get(memberPath, alice)).pendingCount, 1);

await reject(main.id, "ISSUE", carol);

const firstRedeem = await perform(
  main.id,
  "REDEEM",
  manager,
  issuanceTarget(aliceIssue),
  managerPrivate,
);
const redeemedRow = row(await detail(main.id), aliceIssue);

assert.deepEqual(
  [redeemedRow.statusCode, redeemedRow.note, redeemedRow.redemptionEventId],
  ["REDEEMED", alicePrivate, firstRedeem.event.id],
);

await reject(main.id, "CANCEL_ISSUANCE", alice, issuanceTarget(aliceIssue));

const firstReverse = await perform(
  main.id,
  "REVERSE_REDEMPTION",
  owner,
  reverseTarget(firstRedeem),
);

assert.deepEqual(
  [firstReverse.event.toStatusCode, firstReverse.event.sourceEventId],
  ["ISSUED", firstRedeem.event.id],
);

counts((await detail(main.id)).benefit, 2, 2, 0, 0);

assert.equal(row(await detail(main.id), aliceIssue).redemptionEventId, null);

await perform(main.id, "RESUME_ISSUANCE");

const bobCancel = await perform(
  main.id,
  "CANCEL_ISSUANCE",
  bob,
  issuanceTarget(bobIssue),
  "사용하지 않은 혜택 반납",
);

assert.equal(bobCancel.event.toStatusCode, "CANCELLED");
assert.equal((await detail(main.id, bob)).benefit.myRemainingCount, 1);

const secondRedeem = await perform(main.id, "REDEEM", owner, issuanceTarget(aliceIssue), null);

assert.equal((await detail(main.id, alice)).benefit.myRemainingCount, 0);

await reject(main.id, "ISSUE", alice);

const carolIssue = await issue(main.id, carol);
const beforeStaleSource = await detail(main.id);

await reject(main.id, "REVERSE_REDEMPTION", owner, reverseTarget(firstRedeem));

assert.deepEqual(await detail(main.id), beforeStaleSource);

const secondReverse = await perform(
  main.id,
  "REVERSE_REDEMPTION",
  owner,
  reverseTarget(secondRedeem),
);

assert.equal(secondReverse.event.toStatusCode, "ISSUED");

const thirdRedeem = await perform(
  main.id,
  "REDEEM",
  owner,
  issuanceTarget(aliceIssue),
  "재확인한 실제 이용",
);
const reverseVersion = (await detail(main.id)).benefit.version;
const reverseBodies = [0, 1].map(() =>
  eventBody("REVERSE_REDEMPTION", reverseVersion, "중복 정정 경합", reverseTarget(thirdRedeem)),
);
const reverseAttempts = await Promise.all(
  reverseBodies.map((entry) => api("POST", eventPath(main.id), entry, owner, null)),
);

assert.deepEqual(reverseAttempts.map((entry) => entry.status).sort(), [200, 409]);

counts((await detail(main.id)).benefit, 2, 2, 0, 0);

const reverseWinner = reverseAttempts.findIndex((entry) => entry.status === 200);
const fourthRedeem = await perform(main.id, "REDEEM", owner, issuanceTarget(aliceIssue), null);

replay(
  await post(eventPath(main.id), reverseBodies[reverseWinner]),
  reverseAttempts[reverseWinner].data,
);

assert.equal(
  row(await detail(main.id), aliceIssue).statusCode,
  "REDEEMED",
  "과거 정정 응답 재시도가 현재 사용 상태를 되돌리면 안 됩니다.",
);

await reject(main.id, "REVERSE_REDEMPTION", owner, reverseTarget(thirdRedeem));
await reject(main.id, "CLOSE_BENEFIT");
await perform(main.id, "CANCEL_ISSUANCE", carol, issuanceTarget(carolIssue));
await perform(main.id, "CLOSE_BENEFIT", owner, {}, "운영 종료 사유");

const closedReverse = await perform(
  main.id,
  "REVERSE_REDEMPTION",
  owner,
  reverseTarget(fourthRedeem),
  "종료 후 잘못된 사용 확인 정정",
);

assert.deepEqual(
  [closedReverse.event.toStatusCode, closedReverse.event.sourceEventId],
  ["CANCELLED", fourthRedeem.event.id],
);

const mainClosed = await detail(main.id);

assert.deepEqual(
  [
    mainClosed.benefit.statusCode,
    mainClosed.benefit.remainingQuantity,
    mainClosed.benefit.myRemainingCount,
  ],
  ["CLOSED", 0, 0],
);

counts(mainClosed.benefit, 0, 0, 0, 0);
replay(
  mainClosed.events.find((entry) => entry.id === firstRedeem.event.id),
  firstRedeem.event,
);

assert.ok(
  mainClosed.events
    .filter((entry) => entry.actionCode === "REVERSE_REDEMPTION")
    .every((entry) => entry.sourceEventId !== null),
);

for (const action of ["ISSUE", "RESUME_ISSUANCE", "CLOSE_BENEFIT"]) {
  await reject(main.id, action, owner);
}

await reject(main.id, "REDEEM", owner, issuanceTarget(aliceIssue));
await api(
  "PUT",
  benefitPath(main.id, true),
  { ...body, expectedVersion: mainClosed.benefit.version },
  owner,
  409,
);

const publicClosed = await detail(main.id, viewer);

assert.equal(publicClosed.canViewAdmin, true);

const ownClosed = await detail(main.id, carol);

noPrivate(ownClosed);

assert.ok(
  ownClosed.events
    .filter((entry) => entry.actionCode === "CLOSE_BENEFIT")
    .every((entry) =>
      [entry.note, entry.actorName, entry.memberName].every((value) => value === ""),
    ),
);

// A cancelled first issuance still freezes the advertised terms; future dates do not allow early use.
const frozen = await create("반납 후 조건 변경 차단");
const frozenIssue = await issue(frozen.id, alice);

await perform(frozen.id, "CANCEL_ISSUANCE", alice, issuanceTarget(frozenIssue));
await api(
  "PUT",
  benefitPath(frozen.id, true),
  { ...benefitBody("조건 변경"), expectedVersion: 2 },
  owner,
  409,
);

const futureBody = { ...benefitBody("미래 혜택"), startsOn: dateAfter(today, 1) };
const future = await post(`${adminPath}/benefits`, futureBody);

await reject(future.id, "ISSUE", alice);
await perform(future.id, "PAUSE_ISSUANCE");

const futureUpdated = await put(benefitPath(future.id, true), {
  ...futureBody,
  title: "미리 일시 중지한 혜택",
  expectedVersion: 1,
});

assert.deepEqual([futureUpdated.statusCode, futureUpdated.version], ["PAUSED", 2]);

await perform(future.id, "RESUME_ISSUANCE");
await reject(future.id, "ISSUE", alice);

// Last-unit and same-member races must leave only one issuance and one incremented version.
const lastUnit = await create("마지막 한 개 동시 발급", 1, 1);
const lastBodies = [alice, bob].map(() => eventBody("ISSUE", 0, null));
const lastAttempts = await Promise.all(
  lastBodies.map((entry, index) =>
    api("POST", eventPath(lastUnit.id), entry, [alice, bob][index], null),
  ),
);

assert.deepEqual(lastAttempts.map((entry) => entry.status).sort(), [200, 409]);

const lastAfter = await detail(lastUnit.id);

assert.deepEqual(
  [lastAfter.benefit.version, lastAfter.issuances.length, lastAfter.events.length],
  [1, 1, 2],
);

counts(lastAfter.benefit, 1, 1, 0, 0);

const lastWinner = lastAttempts.findIndex((entry) => entry.status === 200);
const lastLoserView = await detail(lastUnit.id, [alice, bob][1 - lastWinner]);

assert.deepEqual(
  [
    lastLoserView.benefit.remainingQuantity,
    lastLoserView.benefit.myRemainingCount,
    lastLoserView.benefit.myCommittedCount,
  ],
  [0, 0, 0],
);

await perform(lastUnit.id, "CANCEL_ISSUANCE", [alice, bob][lastWinner], {
  issuanceId: lastAttempts[lastWinner].data.issuanceId,
});
await issue(lastUnit.id, [alice, bob][1 - lastWinner]);

const personal = await create("회원별 한도 동시 발급", 3, 1);
const personalBodies = [0, 1].map(() => eventBody("ISSUE", 0, null));
const personalAttempts = await Promise.all(
  personalBodies.map((entry) => api("POST", eventPath(personal.id), entry, alice, null)),
);

assert.deepEqual(personalAttempts.map((entry) => entry.status).sort(), [200, 409]);

const personalAfter = await detail(personal.id);

assert.deepEqual(
  [personalAfter.benefit.version, personalAfter.issuances.length, personalAfter.events.length],
  [1, 1, 2],
);

await reject(personal.id, "ISSUE", alice);

assert.deepEqual(await detail(personal.id), personalAfter);

const useRace = await create("운영자 동시 사용 확인", 1, 1);
const useRaceIssue = await issue(useRace.id, alice, alicePrivate);
const useBodies = [0, 1].map(() => eventBody("REDEEM", 1, null, issuanceTarget(useRaceIssue)));
const useAttempts = await Promise.all(
  useBodies.map((entry, index) =>
    api("POST", eventPath(useRace.id), entry, [owner, manager][index], null),
  ),
);

assert.deepEqual(useAttempts.map((entry) => entry.status).sort(), [200, 409]);

const useAfter = await detail(useRace.id);

counts(useAfter.benefit, 1, 0, 1, 0);

assert.equal(useAfter.benefit.version, 2);
assert.equal(row(useAfter, useRaceIssue).note, alicePrivate);
assert.equal(useAfter.events.filter((entry) => entry.actionCode === "REDEEM").length, 1);

// UUID uniqueness spans benefits within one club; a collision rolls the losing benefit back fully.
const keyBenefits = [await create("작업 번호 범위 A"), await create("작업 번호 범위 B")];
const collisionBody = eventBody("ISSUE", 0, null);
const collisionAttempts = await Promise.all(
  keyBenefits.map((entry) => api("POST", eventPath(entry.id), collisionBody, alice, null)),
);

assert.deepEqual(collisionAttempts.map((entry) => entry.status).sort(), [200, 409]);

for (const [index, entry] of keyBenefits.entries()) {
  const current = await detail(entry.id);

  assert.deepEqual(
    [current.benefit.version, current.issuances.length, current.events.length],
    collisionAttempts[index].status === 200 ? [1, 1, 2] : [0, 0, 1],
  );
}

const exact = await create("응답 유실 후 같은 발급 재시도");
const exactBody = eventBody("ISSUE", 0, null);
const exactResults = await Promise.all([0, 1].map(() => post(eventPath(exact.id), exactBody, bob)));

replay(exactResults[0], exactResults[1]);
replay(await post(eventPath(exact.id), { ...exactBody, note: "   " }, bob), exactResults[0]);

const exactAfter = await detail(exact.id);

assert.deepEqual(
  [exactAfter.benefit.version, exactAfter.issuances.length, exactAfter.events.length],
  [1, 1, 2],
);

await reject(exact.id, "CANCEL_ISSUANCE", owner, issuanceTarget(aliceIssue), 404);
await api(
  "GET",
  `${benefitPath(exact.id)}?issuanceId=${aliceIssue.event.issuanceId}`,
  undefined,
  owner,
  404,
);

for (const redemptionEventId of [null, -1, 1.5, "1", 9223372036854776000]) {
  await api(
    "POST",
    eventPath(useRace.id),
    eventBody("REVERSE_REDEMPTION", 2, "사용 확인 식별자 검증", {
      ...issuanceTarget(useRaceIssue),
      redemptionEventId,
    }),
    owner,
    400,
  );
}

await reject(
  useRace.id,
  "REVERSE_REDEMPTION",
  owner,
  { ...issuanceTarget(useRaceIssue), redemptionEventId: firstRedeem.event.id },
  404,
);

async function deadline(id, phase) {
  const response = await fetch(
    `${base}/__journey-fixture/benefits/${id}/expired?clubId=${clubId}&phase=${phase}`,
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

// The final Korean date is inclusive. Expired or closed corrections must never restore a usable right.
const due = await create("기한 마지막 날과 종료 후 정정", 3, 1);
const dueAlice = await issue(due.id, alice);
const dueBob = await issue(due.id, bob);
const dueCarol = await issue(due.id, carol);

await deadline(due.id, "DUE");

assert.equal((await detail(due.id)).benefit.endsOn, today);

await reject(due.id, "EXPIRE_ISSUANCES");

const dueAliceRedeem = await perform(due.id, "REDEEM", owner, issuanceTarget(dueAlice), null);
const dueBobRedeem = await perform(due.id, "REDEEM", owner, issuanceTarget(dueBob), null);

await deadline(due.id, "EXPIRED");

const expiredPending = await detail(due.id, carol);

assert.deepEqual(
  [expiredPending.benefit.remainingQuantity, expiredPending.benefit.myRemainingCount],
  [0, 0],
);
assert.ok(!row(expiredPending, dueCarol).allowedActions.includes("REDEEM"));

await reject(due.id, "ISSUE", viewer);
await reject(due.id, "REDEEM", owner, issuanceTarget(dueCarol));
await reject(due.id, "PAUSE_ISSUANCE");

const expiredReverse = await perform(
  due.id,
  "REVERSE_REDEMPTION",
  owner,
  reverseTarget(dueAliceRedeem),
);

assert.equal(expiredReverse.event.toStatusCode, "EXPIRED");

counts((await detail(due.id)).benefit, 3, 1, 1, 1);
await perform(
  due.id,
  "CANCEL_ISSUANCE",
  carol,
  issuanceTarget(dueCarol),
  "기한이 지난 미사용 혜택 반납",
);
await perform(due.id, "CLOSE_BENEFIT");

const expiredClosedReverse = await perform(
  due.id,
  "REVERSE_REDEMPTION",
  owner,
  reverseTarget(dueBobRedeem),
);

assert.equal(
  expiredClosedReverse.event.toStatusCode,
  "EXPIRED",
  "닫힌 혜택도 기한 경과 정정은 EXPIRED이며 사용 가능 상태가 되면 안 됩니다.",
);

counts((await detail(due.id)).benefit, 2, 0, 0, 2);
await reject(due.id, "CANCEL_ISSUANCE", owner, issuanceTarget(dueAlice));

// Inactive recipients cannot consume a benefit, but an operator can correct and clean their ledger.
const dormant = await create("휴면 회원의 발급 정리");
const dormantIssue = await issue(dormant.id, alice);

await setStatus(alice, "DORMANT");
await api("GET", benefitPath(dormant.id), undefined, alice, 404);
await api("POST", eventPath(dormant.id), dormantIssue.body, alice, 404);

assert.equal(row(await detail(dormant.id), dormantIssue).memberActive, false);

await reject(dormant.id, "REDEEM", owner, issuanceTarget(dormantIssue));
await perform(dormant.id, "CANCEL_ISSUANCE", owner, issuanceTarget(dormantIssue));
await setStatus(alice, "ACTIVE");

const dormantSecond = await issue(dormant.id, alice);
const dormantRedeem = await perform(
  dormant.id,
  "REDEEM",
  owner,
  issuanceTarget(dormantSecond),
  null,
);

await setStatus(alice, "DORMANT");

const dormantReverse = await perform(
  dormant.id,
  "REVERSE_REDEMPTION",
  owner,
  reverseTarget(dormantRedeem),
);

assert.equal(dormantReverse.event.toStatusCode, "ISSUED");

await reject(dormant.id, "REDEEM", owner, issuanceTarget(dormantSecond));
await perform(dormant.id, "CANCEL_ISSUANCE", owner, issuanceTarget(dormantSecond));
await setStatus(alice, "ACTIVE");

// Role loss revokes operator-only private history and replay, while a person's own history remains scoped.
const revoke = await create("운영 권한 회수 경계");
const revokeIssue = await issue(revoke.id, alice, alicePrivate);
const operatorRedeem = await perform(
  revoke.id,
  "REDEEM",
  manager,
  issuanceTarget(revokeIssue),
  managerPrivate,
  true,
);

await setPositions(manager, []);
await api("POST", eventPath(revoke.id, true), operatorRedeem.body, manager, 403);
await api("GET", benefitPath(revoke.id, true), undefined, manager, 403);

const revokedManager = await detail(revoke.id, manager);

assert.deepEqual(
  [revokedManager.canViewAdmin, revokedManager.canManage, revokedManager.issuances.length],
  [false, false, 0],
);
assert.ok(
  !revokedManager.events.some((entry) => entry.id === operatorRedeem.event.id),
  "과거 운영 행위자에게 회원 개인정보를 계속 공개하면 안 됩니다.",
);

noPrivate(revokedManager);
await api("POST", eventPath(revoke.id), operatorRedeem.body, manager, 404);
await perform(revoke.id, "REVERSE_REDEMPTION", owner, reverseTarget(operatorRedeem));

const selfViewer = await perform(revoke.id, "ISSUE", viewer, {}, null, true);

await setPositions(viewer, []);
await api("POST", eventPath(revoke.id, true), selfViewer.body, viewer, 403);
replay(await post(eventPath(revoke.id), selfViewer.body, viewer), selfViewer.event);

assert.deepEqual(
  (await detail(revoke.id, viewer)).issuances.map((entry) => entry.id),
  [selfViewer.event.issuanceId],
);

// Bulk expiration must drain every page atomically, retain committed limits, and preserve private child events.
const bulk = await create("31명 발급 일괄 만료", 31, 1);
const bulkUsers = [],
  bulkIssued = [];

for (let index = 0; index < 31; index++) {
  const user = `benefits-bulk-${run}-${index}`;

  bulkUsers.push(user);
  await api("POST", "/profile/initialize", undefined, user);
  await post(`${path}/join-requests`, {}, user);
  bulkIssued.push(
    await post(eventPath(bulk.id), eventBody("ISSUE", index, `개별 발급 ${index}`), user),
  );
}

const bulkBefore = await detail(bulk.id);
const bulkBeforeSecond = await get(`${benefitPath(bulk.id)}?issuancePage=1`);

assert.deepEqual(
  [
    bulkBefore.issuances.length,
    bulkBefore.hasMoreIssuances,
    bulkBeforeSecond.issuances.length,
    bulkBeforeSecond.hasMoreIssuances,
  ],
  [30, true, 1, false],
);
assert.equal(
  new Set([...bulkBefore.issuances, ...bulkBeforeSecond.issuances].map((entry) => entry.id)).size,
  31,
);
assert.equal((await get(memberPath, bulkUsers[0])).pendingCount, 1);

await deadline(bulk.id, "EXPIRED");

assert.equal((await get(memberPath, bulkUsers[0])).pendingCount, 0);

const overdueHome = await get(adminPath);

assert.ok(overdueHome.pendingCount >= 31);
assert.ok(overdueHome.overdueCount >= 31);

const bulkExpire = await perform(bulk.id, "EXPIRE_ISSUANCES", owner, {}, "일괄 기한 만료 정리");

assert.deepEqual(
  [bulkExpire.event.fromStatusCode, bulkExpire.event.toStatusCode, bulkExpire.event.version],
  ["ISSUED", "EXPIRED", 32],
);

const bulkFirst = await detail(bulk.id);
const bulkSecond = await get(`${benefitPath(bulk.id)}?issuancePage=1`);
const allIssuances = [...bulkFirst.issuances, ...bulkSecond.issuances];

assert.equal(bulkFirst.benefit.statusCode, "ACTIVE");

counts(bulkFirst.benefit, 31, 0, 0, 31);

assert.equal(allIssuances.length, 31);
assert.ok(
  allIssuances.every((entry) => entry.statusCode === "EXPIRED" && entry.redemptionEventId === null),
);
assert.equal(new Set(allIssuances.map((entry) => entry.id)).size, 31);

let allEvents = [...bulkFirst.events],
  page = 0,
  hasMore = bulkFirst.hasMoreEvents;

while (hasMore) {
  assert.ok(page < 10, "이벤트 페이지가 종료되지 않습니다.");

  const next = await get(`${benefitPath(bulk.id)}?eventPage=${++page}`);

  allEvents.push(...next.events);
  hasMore = next.hasMoreEvents;
}

const childExpiry = allEvents.filter((entry) => entry.actionCode === "EXPIRE_ISSUANCE");

assert.equal(childExpiry.length, 31);
assert.equal(new Set(allEvents.map((entry) => entry.id)).size, allEvents.length);
assert.ok(
  childExpiry.every(
    (entry) =>
      entry.version === bulkExpire.event.version &&
      entry.fromStatusCode === "ISSUED" &&
      entry.toStatusCode === "EXPIRED",
  ),
);

replay(await post(eventPath(bulk.id), bulkExpire.body), bulkExpire.event);
await reject(bulk.id, "EXPIRE_ISSUANCES");
await reject(bulk.id, "CANCEL_ISSUANCE", bulkUsers[0], { issuanceId: bulkIssued[0].issuanceId });

const ownExpired = await detail(bulk.id, bulkUsers[0]);

assert.equal(ownExpired.issuances.length, 1);
assert.equal(ownExpired.events.filter((entry) => entry.actionCode === "EXPIRE_ISSUANCE").length, 1);

const publicExpired = await detail(bulk.id, carol);

assert.equal(publicExpired.issuances.length, 0);
assert.ok(!publicExpired.events.some((entry) => entry.issuanceId !== null));
assert.ok(
  publicExpired.events.every((entry) =>
    [entry.note, entry.actorName, entry.memberName].every((value) => value === ""),
  ),
);

const selectedIssuance = await get(
  `${benefitPath(bulk.id)}?issuancePage=10000&issuanceId=${bulkIssued[0].issuanceId}`,
  bulkUsers[0],
);

assert.deepEqual(
  selectedIssuance.issuances.map((entry) => entry.id),
  [bulkIssued[0].issuanceId],
);

await api(
  "GET",
  `${benefitPath(bulk.id)}?issuanceId=${bulkIssued[1].issuanceId}`,
  undefined,
  bulkUsers[0],
  404,
);
await perform(bulk.id, "CLOSE_BENEFIT");

const bulkClosed = await detail(bulk.id);

replay(await post(eventPath(bulk.id), bulkExpire.body), bulkExpire.event);

assert.deepEqual(await detail(bulk.id), bulkClosed);

const selectedClosed = await get(
  `${memberPath}?benefitId=${bulk.id}&status=ACTIVE&myOnly=true&query=없는검색`,
  carol,
);

assert.deepEqual(
  selectedClosed.benefits.map((entry) => entry.id),
  [bulk.id],
);

for (const query of ["issuancePage=-1", "eventPage=10001", "issuanceId=0"]) {
  await api("GET", `${benefitPath(main.id)}?${query}`, undefined, owner, 400);
}

// Public list pagination exposes aggregates only and uses stable pages without duplicate benefits.
const feedPrefix = `혜택 페이지 ${run}`;
const feedBenefits = [];

for (let index = 0; index < 31; index++) {
  feedBenefits.push(await create(`${feedPrefix} ${index}`));
}

const feedQuery = `query=${encodeURIComponent(feedPrefix)}`;
const feedFirst = await get(`${memberPath}?${feedQuery}&page=0`, carol);
const feedSecond = await get(`${memberPath}?${feedQuery}&page=1`, carol);

assert.deepEqual(
  [feedFirst.benefits.length, feedFirst.hasMore, feedSecond.benefits.length, feedSecond.hasMore],
  [30, true, 1, false],
);
assert.deepEqual(
  [...feedFirst.benefits, ...feedSecond.benefits].map((entry) => entry.id).sort((a, b) => a - b),
  feedBenefits.map((entry) => entry.id).sort((a, b) => a - b),
);
assert.deepEqual(
  [...feedFirst.benefits, ...feedSecond.benefits].map((entry) => entry.id),
  [...feedBenefits].reverse().map((entry) => entry.id),
);
assert.equal((await get(`${memberPath}?${feedQuery}&myOnly=true`, carol)).benefits.length, 0);

noPrivate(feedFirst);
noPrivate(feedSecond);

const otherClub = await post("/clubs", {
  name: `회원 혜택 타 모임 ${run}`,
  membershipPolicy: "OPEN",
});
const otherPath = `/clubs/${otherClub.clubId}`;

await put(`${otherPath}/features`, { enabledFeatureKeys: ["MEMBERSHIP_BENEFIT"] });
await api("GET", `${otherPath}/more/benefits/benefits/${main.id}`, undefined, owner, 404);
await api(
  "POST",
  `${otherPath}/more/benefits/benefits/${main.id}/events`,
  eventBody("CLOSE_BENEFIT", 0, "다른 모임 혜택"),
  owner,
  404,
);

const otherBenefit = await post(
  `${otherPath}/admin/more/benefits/benefits`,
  benefitBody("다른 모임 독립 작업 번호"),
);
const otherIssue = await post(
  `${otherPath}/more/benefits/benefits/${otherBenefit.id}/events`,
  collisionBody,
);

assert.equal(otherIssue.toStatusCode, "ISSUED");

const beforeOff = await detail(main.id, alice);

await put(`${path}/features`, { enabledFeatureKeys: [] });

for (const target of [memberPath, adminPath, benefitPath(main.id), benefitPath(bulk.id, true)]) {
  await api("GET", target, undefined, owner, 403);
}

await api("POST", eventPath(main.id), aliceIssue.body, alice, 403);
await api("POST", eventPath(bulk.id), bulkExpire.body, owner, 403);
await api("POST", `${adminPath}/benefits`, benefitBody("기능 중지 후 생성"), owner, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["MEMBERSHIP_BENEFIT"] });

assert.deepEqual(await detail(main.id, alice), beforeOff);
assert.deepEqual(await detail(bulk.id), bulkClosed);

replay(await post(eventPath(main.id), aliceIssue.body, alice), aliceIssue.event);

assert.ok(
  (await get(`${path}/more/summary`)).features.some(
    (entry) => entry.featureKey === "MEMBERSHIP_BENEFIT",
  ),
);

console.log(
  JSON.stringify(
    {
      result: "PASS",
      requests,
      clubId,
      benefitId: main.id,
      issuanceId: aliceIssue.event.issuanceId,
      bulkBenefitId: bulk.id,
      owner,
      alice,
      bob,
      carol,
      viewer,
      manager,
      capacityStatuses: lastAttempts.map((entry) => entry.status),
      personalStatuses: personalAttempts.map((entry) => entry.status),
      redemptionStatuses: useAttempts.map((entry) => entry.status),
      correctionStatuses: reverseAttempts.map((entry) => entry.status),
      operationStatuses: collisionAttempts.map((entry) => entry.status),
    },
    null,
    2,
  ),
);
