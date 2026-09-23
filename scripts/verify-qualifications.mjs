/** Actual HTTP against the fixed, marked journeyServer disposable H2 only. */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

const base = "http://127.0.0.1:30280/api/semo/v1";
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(fixture.status, 200);
assert.equal((await fixture.json()).fixture, "semo-disposable-h2");

const run = Date.now(),
  owner = "semo-journey-owner";
const alice = `qualification-alice-${run}`,
  bob = `qualification-bob-${run}`,
  carol = `qualification-carol-${run}`;
const viewer = `qualification-viewer-${run}`,
  manager = `qualification-manager-${run}`,
  stranger = `qualification-stranger-${run}`;
const users = [alice, bob, carol, viewer, manager],
  privateProof = `개인 자격의 비공개 증빙 ${run}`;
let requests = 0;

function noPrivate(value) {
  assert.ok(
    !JSON.stringify(value).includes(privateProof),
    "공개 기준·요약·알림·오류에 개인 증빙을 포함하면 안 됩니다.",
  );
}

async function api(method, path, body, user = owner, expected = 200, rawBody = null) {
  const response = await fetch(`${base}${path}`, {
    method,
    headers: {
      "Content-Type": "application/json",
      ...(user ? { "X-User-Key": user, "X-User-Name": user, "X-User-Role": "USER" } : {}),
    },
    ...(body === undefined && rawBody === null ? {} : { body: rawBody ?? JSON.stringify(body) }),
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
    assert.ok(envelope.message.length);

    noPrivate(envelope);
  }
  if (method === "GET" && path.includes("/more/qualifications") && response.status !== 401) {
    assert.match(response.headers.get("cache-control") ?? "", /(?:^|,)\s*no-store\b/i);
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
    "같은 UUID는 원본 이벤트를 반환하며 새 인정·대체 이력을 만들지 않아야 합니다.",
  );

const withoutClock = ({ serverNow, serverToday, ...value }) => value;

for (const user of [owner, ...users, stranger]) {
  await post("/profile/initialize", undefined, user);
}

const clubId = (
  await post("/clubs", { name: `활동 자격 운영 검증 ${run}`, membershipPolicy: "OPEN" })
).clubId;
const path = `/clubs/${clubId}`,
  memberPath = `${path}/more/qualifications`,
  adminPath = `${path}/admin/more/qualifications`;

for (const user of users) {
  await post(`${path}/join-requests`, {}, user);
}

await api("GET", memberPath, undefined, owner, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["ACTIVITY_QUALIFICATION"] });

const roles = {};

for (const accessLevel of ["VIEWER", "MANAGER"]) {
  roles[accessLevel] = (
    await post(`${path}/admin/more/roles`, {
      displayName: `활동 자격 ${accessLevel}`,
      positionCode: `QUALIFICATION_${accessLevel}`,
      iconName: "workspace_premium",
      colorHex: "#0053dd",
      featureGrants: [
        {
          featureKey: "ACTIVITY_QUALIFICATION",
          accessLevel,
          policyVersion: 1,
          sensitivePermissionKeys: [],
        },
      ],
    })
  ).position;
}

const profiles = new Map();

for (const user of [owner, ...users]) {
  profiles.set(user, (await get(`${path}/profile`, user)).clubProfile);
}

const roster = (await get(`${path}/admin/members`)).members;

const profileId = (user) => profiles.get(user).clubProfileId;

const member = (user) => roster.find((entry) => entry.clubProfileId === profileId(user));

const setPositions = (user, clubPositionIds) =>
  put(`${path}/admin/members/${member(user).clubMemberId}/positions`, { clubPositionIds });

const setStatus = (user, membershipStatus) =>
  put(`${path}/admin/members/${member(user).clubMemberId}/status`, { membershipStatus });

await setPositions(viewer, [roles.VIEWER.clubPositionId]);
await setPositions(manager, [roles.MANAGER.clubPositionId]);

const features = await get(`${path}/features`),
  feature = features.find((entry) => entry.featureKey === "ACTIVITY_QUALIFICATION");

assert.deepEqual(
  features.filter((entry) => entry.enabled && !entry.mandatory).map((entry) => entry.featureKey),
  ["ACTIVITY_QUALIFICATION"],
);
assert.deepEqual(
  [feature.userPath, feature.adminPath],
  [`/clubs/${clubId}/more/qualifications`, `/clubs/${clubId}/admin/more/qualifications`],
);

await api("GET", memberPath, undefined, null, 401);
await api("GET", memberPath, undefined, stranger, 404);
await api("GET", adminPath, undefined, alice, 403);

const empty = await get(memberPath, alice);

assert.deepEqual(
  [empty.claims, empty.pendingCount, empty.overdueCount, empty.canViewAdmin, empty.canManage],
  [[], 0, 0, false, false],
);
assert.deepEqual(
  [(await get(adminPath, viewer)).canViewAdmin, (await get(adminPath, viewer)).canManage],
  [true, false],
);
assert.match(empty.serverNow, /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::00)?$/);

// UTC arithmetic on a KST wall-clock coordinate, independent of the machine's local timezone.
const dayZero = Date.parse(`${empty.serverNow.slice(0, 10)}T00:00:00Z`);

const date = (days) => new Date(dayZero + days * 86400000).toISOString().slice(0, 10);

const claimPath = (id, admin = false) => `${admin ? adminPath : memberPath}/claims/${id}`;

const eventPath = (id, admin = false) => `${claimPath(id, admin)}/events`;

const detail = (id, user = owner, admin = false) => get(claimPath(id, admin), user);

const typeDetail = (id, user = owner, page = 0, admin = false) =>
  get(`${admin ? adminPath : memberPath}/types/${id}?revisionPage=${page}`, user);

const typeBody = (title, changes = {}) => ({
  title,
  description: "모임 내부 활동 자격",
  criteriaText: "기초 교육과 실습을 마치고 내용을 설명합니다.",
  validityDays: 90,
  acceptingApplications: true,
  expectedVersion: null,
  ...changes,
});

const saveType = (row, changes = {}) =>
  put(
    `${adminPath}/types/${row.id}`,
    typeBody(row.title, {
      description: row.description,
      criteriaText: row.criteriaText,
      validityDays: row.validityDays,
      acceptingApplications: row.acceptingApplications,
      expectedVersion: row.version,
      ...changes,
    }),
  );

const claimBody = (type, changes = {}) => ({
  typeId: type.id,
  criterionId: type.currentCriterionId,
  completedOn: date(-1),
  evidenceText: privateProof,
  evidenceUrl: "https://example.com/internal-proof",
  previousClaimId: null,
  expectedVersion: null,
  ...changes,
});

const create = (type, user = alice, changes = {}, admin = false) =>
  post(`${admin ? adminPath : memberPath}/claims`, claimBody(type, changes), user);

const eventBody = (actionCode, expectedVersion, sourceEventId = null, changes = {}) => ({
  operationKey: randomUUID(),
  actionCode,
  expectedVersion,
  sourceEventId,
  note: actionCode === "SUBMIT" ? null : `${actionCode} 사유와 증빙을 확인했습니다.`,
  ...changes,
});

async function perform(id, action, user = alice, changes = {}, admin = false) {
  const row = (await detail(id)).claim;
  const source = ["APPROVE", "RETURN"].includes(action)
    ? row.latestSubmissionEventId
    : action === "REVOKE"
      ? row.latestApprovalEventId
      : null;
  const body = eventBody(action, row.version, source, changes);

  return { body, event: await post(eventPath(id, admin), body, user) };
}

async function reject(id, action, user = owner, changes = {}, expected = 409, admin = false) {
  const row = (await detail(id)).claim;
  const source = ["APPROVE", "RETURN"].includes(action)
    ? row.latestSubmissionEventId
    : action === "REVOKE"
      ? row.latestApprovalEventId
      : null;

  return api(
    "POST",
    eventPath(id, admin),
    eventBody(action, row.version, source, changes),
    user,
    expected,
  );
}

const submit = (id, user = alice) => perform(id, "SUBMIT", user);

const approve = (id, user = owner) => perform(id, "APPROVE", user);

async function phase(id, value) {
  const response = await fetch(
    `${base}/__journey-fixture/qualifications/${id}/phase?clubId=${clubId}&phase=${value}`,
    {
      method: "POST",
      headers: { "X-Journey-Fixture": "semo-disposable-h2" },
      signal: AbortSignal.timeout(3000),
    },
  );

  assert.equal(response.status, 200);

  const result = await response.json();

  assert.equal(result.fixture, "semo-disposable-h2");
  assert.equal(result.updated, 1);
}

async function allClaims(user = owner, admin = true, query = "") {
  const rows = [];
  let page = 0,
    more;

  do {
    const result = await get(
      `${admin ? adminPath : memberPath}?status=ALL&page=${page++}&query=${encodeURIComponent(query)}`,
      user,
    );

    rows.push(...result.claims);
    more = result.hasMore;

    assert.ok(page < 100);
  } while (more);

  assert.equal(new Set(rows.map((row) => row.id)).size, rows.length);

  return rows;
}

async function allRecognitions(user = owner, admin = false, query = "", effect = "ALL") {
  const rows = [];
  let page = 0,
    more;

  do {
    const result = await get(
      `${admin ? adminPath : memberPath}/recognitions?page=${page++}&query=${encodeURIComponent(query)}&effect=${effect}`,
      user,
    );

    rows.push(...result.recognitions);
    more = result.hasMore;

    assert.ok(page < 100);
  } while (more);

  assert.equal(new Set(rows.map((row) => row.claimId)).size, rows.length);

  return rows;
}

async function allEvents(id, user = owner) {
  const rows = [];
  let page = 0,
    more;

  do {
    const result = await get(`${claimPath(id)}?eventPage=${page++}`, user);

    rows.push(...result.events);
    more = result.hasMoreEvents;

    assert.ok(page < 100);
  } while (more);

  assert.equal(new Set(rows.map((row) => row.id)).size, rows.length);

  return rows;
}

// Definitions reject coercion and preserve immutable revisions; no-op content does not invent a revision.
for (const changes of [
  { title: " " },
  { title: "x".repeat(121) },
  { criteriaText: " " },
  { criteriaText: "x".repeat(4001) },
  { description: "x".repeat(2001) },
  { validityDays: 0 },
  { validityDays: 3661 },
  { validityDays: 1.5 },
  { validityDays: "90" },
  { acceptingApplications: "true" },
  { acceptingApplications: null },
  { expectedVersion: 0 },
  { expectedVersion: "0" },
]) {
  await api("POST", `${adminPath}/types`, typeBody("잘못된 자격 기준", changes), owner, 400);
}

await api("POST", `${adminPath}/types`, typeBody("일반 회원 기준 생성"), alice, 403);
await api("POST", `${adminPath}/types`, typeBody("조회자 기준 생성"), viewer, 403);

let finite = await post(`${adminPath}/types`, typeBody(`Finite-${run}`));
let permanent = await post(
  `${adminPath}/types`,
  typeBody(`Permanent-${run}`, { validityDays: null }),
);
const oneDay = await post(`${adminPath}/types`, typeBody(`One-day-${run}`, { validityDays: 1 }));

assert.deepEqual(
  [finite.version, finite.currentRevisionNumber, finite.validityDays, permanent.validityDays],
  [0, 1, 90, null],
);

await api("POST", `${adminPath}/types`, typeBody(` finite-${run} `), owner, 409);

const unchanged = await saveType(finite);

assert.deepEqual(unchanged, finite);
assert.equal((await typeDetail(finite.id)).revisions.length, 1);

const publicTypes = await get(`${memberPath}/types`, alice);

noPrivate(publicTypes);

assert.ok(publicTypes.types.every((row) => row.allowedActions.length === 0));

for (const suffix of ["", "/types", "/recognitions"]) {
  for (const query of ["page=-1", "page=10001", `query=${"x".repeat(101)}`]) {
    await api("GET", `${memberPath}${suffix}?${query}`, undefined, alice, 400);
  }
}

for (const query of ["status=INVALID", "claimId=0", "claimId=-1"]) {
  await api("GET", `${memberPath}?${query}`, undefined, alice, 400);
}

await api("GET", `${memberPath}/types?status=INVALID`, undefined, alice, 400);
await api("GET", `${memberPath}/recognitions?effect=INVALID`, undefined, alice, 400);

// Evidence is scoped to its owner/operator and must use valid local dates and bounded HTTPS links.
for (const changes of [
  { typeId: null },
  { typeId: 0 },
  { typeId: "1" },
  { criterionId: 0 },
  { criterionId: 1.5 },
  { evidenceText: " " },
  { evidenceText: "x".repeat(2001) },
  { completedOn: "2026-02-30" },
  { completedOn: "2026-9-09" },
  { completedOn: `${date(0)}T00:00` },
  { completedOn: date(1) },
  { completedOn: "1999-12-31" },
  { previousClaimId: 0 },
  { previousClaimId: "1" },
  { expectedVersion: 0 },
  { evidenceUrl: "http://example.com/proof" },
  { evidenceUrl: "https://user:secret@example.com/proof" },
  { evidenceUrl: "https:///proof" },
  { evidenceUrl: "javascript:alert(1)" },
]) {
  await api("POST", `${memberPath}/claims`, claimBody(finite, changes), alice, 400);
}

const main = await create(finite),
  bobDraft = await create(finite, bob);

assert.deepEqual(
  [main.applicationKind, main.statusCode, main.effectCode, main.version, main.mine],
  ["NEW", "DRAFT", "NONE", 0, true],
);

await api("GET", claimPath(main.id), undefined, bob, 404);
await api("GET", `${memberPath}?claimId=${main.id}`, undefined, bob, 404);
await api("GET", `${memberPath}?claimId=${main.id}`, undefined, owner, 404);

assert.equal((await get(memberPath)).claims.length, 0);
assert.equal((await detail(main.id, viewer)).claim.id, main.id);

await api("PUT", claimPath(main.id, true), claimBody(finite, { expectedVersion: 0 }), owner, 403);
await api("PUT", claimPath(main.id), claimBody(finite, { expectedVersion: 0 }), bob, 404);
await api("POST", `${memberPath}/claims`, claimBody(finite), alice, 409);

for (const changes of [
  { operationKey: "bad" },
  { actionCode: "SUPERSEDE" },
  { expectedVersion: null },
  { expectedVersion: "0" },
  { sourceEventId: 0 },
  { sourceEventId: "1" },
  { sourceEventId: (await detail(main.id)).events[0].id },
]) {
  await api("POST", eventPath(main.id), eventBody("SUBMIT", 0, null, changes), alice, 400);
}

const originalSubmit = await submit(main.id);

await reject(main.id, "APPROVE", alice, {}, 403);
await reject(main.id, "APPROVE", viewer, {}, 403);
finite = await saveType(finite, {
  title: `Finite-renamed-${run}`,
  criteriaText: "개정 교육·실습 기준을 설명합니다.",
  validityDays: 365,
});
await api(
  "PUT",
  `${adminPath}/types/${finite.id}`,
  typeBody(finite.title, { expectedVersion: 0 }),
  owner,
  409,
);

const changed = await detail(main.id, alice);

assert.deepEqual(
  [
    changed.claim.criteriaChanged,
    changed.criterion.revisionNumber,
    changed.currentCriterion.revisionNumber,
  ],
  [true, 1, 2],
);

const firstApproval = await approve(main.id, manager);

assert.deepEqual(
  [
    firstApproval.event.validityDays,
    firstApproval.event.validFrom,
    firstApproval.event.validUntil,
    firstApproval.event.title,
  ],
  [90, date(0), date(89), `Finite-${run}`],
);

const initialShelf = (await allRecognitions(alice)).find((row) => row.claimId === main.id);

assert.deepEqual(
  [initialShelf.typeTitle, initialShelf.recognizedTitle, initialShelf.effectCode],
  [finite.title, `Finite-${run}`, "VALID"],
);

noPrivate(await allRecognitions(alice));
await reject(bobDraft.id, "SUBMIT", bob);

assert.ok(!(await detail(bobDraft.id, bob)).claim.allowedActions.includes("SUBMIT"));

await api(
  "PUT",
  claimPath(bobDraft.id),
  claimBody(finite, { criterionId: main.criterionId, expectedVersion: 0 }),
  bob,
  409,
);
await put(
  claimPath(bobDraft.id),
  claimBody(finite, { expectedVersion: 0, evidenceText: `${privateProof} 개정 기준 보완` }),
  bob,
);

const bobSubmit = await submit(bobDraft.id, bob);

await perform(bobDraft.id, "RETURN", manager);

const returnedBob = (await detail(bobDraft.id, bob)).claim;

await put(
  claimPath(bobDraft.id),
  claimBody(finite, {
    expectedVersion: returnedBob.version,
    evidenceText: `${privateProof} 재제출 자료`,
  }),
  bob,
);

const bobResubmit = await submit(bobDraft.id, bob);

await reject(bobDraft.id, "APPROVE", owner, { sourceEventId: bobSubmit.event.id });
await reject(bobDraft.id, "APPROVE", owner, { sourceEventId: originalSubmit.event.id }, 404);

const bobApproval = await approve(bobDraft.id);

assert.equal(bobApproval.event.sourceEventId, bobResubmit.event.id);

replay(await post(eventPath(main.id), originalSubmit.body, alice), originalSubmit.event);

// Renewal starts on its own approval day, keeps old recognition effective while pending, and never restores ancestors.
await phase(main.id, "OUTSIDE");

assert.equal((await typeDetail(finite.id, alice)).canApply, false);

await api(
  "POST",
  `${memberPath}/claims`,
  claimBody(finite, { previousClaimId: main.id }),
  alice,
  409,
);
await phase(main.id, "DUE");

const eligible = await typeDetail(finite.id, alice);

assert.deepEqual(
  [eligible.canApply, eligible.applicationKind, eligible.previousClaimId],
  [true, "RENEWAL", main.id],
);
assert.ok(
  (await allRecognitions(alice))
    .find((row) => row.claimId === main.id)
    .allowedActions.includes("RENEW"),
);
assert.ok(
  !(await allRecognitions(owner, true))
    .find((row) => row.claimId === main.id)
    .allowedActions.includes("RENEW"),
);

const renewal = await create(finite, alice, {
  previousClaimId: main.id,
  evidenceText: `${privateProof} 새로운 갱신 증빙`,
});
const pendingShelf = (await allRecognitions(alice)).find((row) => row.claimId === main.id);

assert.deepEqual(
  [
    pendingShelf.statusCode,
    pendingShelf.effectCode,
    pendingShelf.ongoingClaimId,
    pendingShelf.ongoingStatusCode,
  ],
  ["APPROVED", "VALID", renewal.id, "DRAFT"],
);
assert.deepEqual(
  [(await get(memberPath, alice)).pendingCount, (await get(memberPath, alice)).overdueCount],
  [1, 0],
);

await submit(renewal.id);

assert.equal(
  (await get(memberPath, alice)).pendingCount,
  0,
  "갱신 심사 중에는 과거 자격을 다시 갱신할 일로 중복 집계하지 않습니다.",
);

finite = await saveType(finite, {
  criteriaText: "세 번째 기준과 짧아진 갱신 기간",
  validityDays: 30,
});

const replacement = await approve(renewal.id, manager);

assert.deepEqual(
  [
    replacement.event.validityDays,
    replacement.event.validFrom,
    replacement.event.validUntil,
    replacement.event.previousClaimId,
  ],
  [365, date(0), date(364), main.id],
);
assert.deepEqual(
  [(await detail(main.id)).claim.statusCode, (await detail(main.id)).claim.effectCode],
  ["SUPERSEDED", "NONE"],
);

const supersede = (await allEvents(main.id)).filter((row) => row.actionCode === "SUPERSEDE");

assert.equal(supersede.length, 1);
assert.equal(supersede[0].sourceEventId, firstApproval.event.id);

replay(await post(eventPath(renewal.id), replacement.body, manager), replacement.event);

assert.equal((await allEvents(main.id)).filter((row) => row.actionCode === "SUPERSEDE").length, 1);

replay(await post(eventPath(main.id), firstApproval.body, manager), firstApproval.event);

const relinquished = await perform(renewal.id, "REVOKE", alice);

assert.equal(relinquished.event.toStatusCode, "REVOKED");
assert.ok(
  !(await allRecognitions(alice)).some((row) => row.typeId === finite.id),
  "갱신 철회 후 이전 자격을 유효한 자격으로 되살리면 안 됩니다.",
);

await reject(main.id, "REVOKE", owner);

const reapplyIntent = await typeDetail(finite.id, alice);

assert.deepEqual(
  [
    reapplyIntent.currentRecognition,
    reapplyIntent.canApply,
    reapplyIntent.applicationKind,
    reapplyIntent.previousClaimId,
  ],
  [null, true, "REAPPLICATION", renewal.id],
);

await api(
  "POST",
  `${memberPath}/claims`,
  claimBody(finite, { previousClaimId: main.id }),
  alice,
  409,
);

const reapplication = await create(finite, alice, { previousClaimId: renewal.id });
const reapplicationDetail = await detail(reapplication.id, alice);

assert.deepEqual(
  [
    reapplicationDetail.previousRecognition.statusCode,
    reapplicationDetail.previousRecognition.ongoingClaimId,
    reapplicationDetail.previousRecognition.ongoingStatusCode,
  ],
  ["REVOKED", null, null],
);
assert.equal((await typeDetail(finite.id, alice)).ongoingClaim.id, reapplication.id);

await submit(reapplication.id);

const reapproved = await approve(reapplication.id);

assert.deepEqual(
  [
    reapproved.event.applicationKind,
    reapproved.event.validUntil,
    (await detail(renewal.id)).claim.statusCode,
  ],
  ["REAPPLICATION", date(29), "REVOKED"],
);

// Revoking a renewal's parent leaves a safe return/withdraw/reapplication path, not an approvable orphan.
await phase(bobDraft.id, "DUE");

const invalidRenewal = await create(finite, bob, { previousClaimId: bobDraft.id });

await submit(invalidRenewal.id, bob);
await perform(bobDraft.id, "REVOKE", owner);
await reject(invalidRenewal.id, "APPROVE", manager);
await perform(invalidRenewal.id, "RETURN", manager);
await reject(invalidRenewal.id, "SUBMIT", bob);
await perform(invalidRenewal.id, "WITHDRAW", bob);

const bobReapplication = await create(finite, bob, { previousClaimId: bobDraft.id });

assert.equal(bobReapplication.applicationKind, "REAPPLICATION");

await submit(bobReapplication.id, bob);
await approve(bobReapplication.id);

// A permanent completion has no renewal window; changing future criteria does not revoke it.
const completion = await create(permanent, carol, { completedOn: "2000-01-01", evidenceUrl: null });

await submit(completion.id, carol);

const permanentApproval = await approve(completion.id);

assert.deepEqual(
  [permanentApproval.event.validityDays, permanentApproval.event.validUntil],
  [null, null],
);
assert.equal((await typeDetail(permanent.id, carol)).canApply, false);

await api(
  "POST",
  `${memberPath}/claims`,
  claimBody(permanent, { previousClaimId: completion.id }),
  carol,
  409,
);

assert.ok(
  !(await allRecognitions(carol, false, "", "EXPIRING")).some(
    (row) => row.claimId === completion.id,
  ),
);

permanent = await saveType(permanent, {
  criteriaText: "영구 수료 이후의 새로운 기준",
  validityDays: 365,
});

assert.deepEqual(
  [
    (await detail(completion.id)).claim.effectCode,
    (await detail(completion.id)).claim.validUntil,
    (await typeDetail(permanent.id, carol)).canApply,
  ],
  ["VALID", null, false],
);

// Inclusive one-day recognition remains valid today and expires without mutating status/version/events.
const shortClaim = await create(oneDay, carol);

await submit(shortClaim.id, carol);

const shortApproval = await approve(shortClaim.id);

assert.deepEqual(
  [shortApproval.event.validFrom, shortApproval.event.validUntil],
  [date(0), date(0)],
);

await phase(shortClaim.id, "TODAY");

assert.equal((await detail(shortClaim.id)).claim.effectCode, "VALID");
assert.ok(
  (await allRecognitions(carol, false, "", "EXPIRING")).some(
    (row) => row.claimId === shortClaim.id,
  ),
);

const beforeExpiry = await detail(shortClaim.id);

await phase(shortClaim.id, "EXPIRED");

const expiredClaim = await detail(shortClaim.id);

assert.deepEqual(
  [
    expiredClaim.claim.statusCode,
    expiredClaim.claim.effectCode,
    expiredClaim.claim.version,
    expiredClaim.events,
  ],
  ["APPROVED", "EXPIRED", beforeExpiry.claim.version, beforeExpiry.events],
);
assert.ok(
  (await allRecognitions(carol, false, "", "EXPIRED")).some((row) => row.claimId === shortClaim.id),
);
assert.equal((await get(memberPath, carol)).overdueCount, 1);

await perform(shortClaim.id, "REVOKE", owner);

assert.equal((await get(memberPath, carol)).overdueCount, 0);

// Pause controls new approval/submission, while cleanup and old evidence/recognition remain available.
let pausedType = await post(`${adminPath}/types`, typeBody(`Paused-${run}`));
const pausedDraft = await create(pausedType, alice),
  pausedSubmitted = await create(pausedType, bob),
  pausedApproved = await create(pausedType, carol);

await submit(pausedSubmitted.id, bob);
await submit(pausedApproved.id, carol);

const pausedApproval = await approve(pausedApproved.id);
const revisionBeforePause = pausedType.currentCriterionId;

pausedType = await saveType(pausedType, { acceptingApplications: false });

assert.equal(pausedType.currentCriterionId, revisionBeforePause);
assert.equal((await typeDetail(pausedType.id)).revisions.length, 1);
assert.ok(!(await get(`${memberPath}/types`, alice)).types.some((row) => row.id === pausedType.id));
assert.ok(
  (await get(`${memberPath}/types?status=PAUSED`, alice)).types.some(
    (row) => row.id === pausedType.id,
  ),
);
assert.equal((await detail(pausedApproved.id)).claim.effectCode, "VALID");

replay(await post(eventPath(pausedApproved.id), pausedApproval.body), pausedApproval.event);
await api("POST", `${memberPath}/claims`, claimBody(pausedType), owner, 409);
await put(
  claimPath(pausedDraft.id),
  claimBody(pausedType, { expectedVersion: 0, evidenceText: `${privateProof} 중지 중 작성 보완` }),
  alice,
);
await reject(pausedDraft.id, "SUBMIT", alice);
await reject(pausedSubmitted.id, "APPROVE", owner);
await perform(pausedSubmitted.id, "RETURN", owner);
await perform(pausedSubmitted.id, "WITHDRAW", bob);
await perform(pausedDraft.id, "WITHDRAW", alice);
await perform(pausedApproved.id, "REVOKE", manager);

// Owners also need another reviewer. Dormancy does not prevent an operator from returning/revoking records.
const ownClaim = await create(oneDay, owner, {}, true);

await submit(ownClaim.id, owner);

assert.ok(!(await detail(ownClaim.id)).claim.allowedActions.includes("APPROVE"));

await reject(ownClaim.id, "APPROVE", owner, {}, 403);
await reject(ownClaim.id, "RETURN", owner, {}, 403);

const ownApproval = await approve(ownClaim.id, manager);

assert.equal(ownApproval.event.toStatusCode, "APPROVED");

const dormant = await create(oneDay, alice);

await submit(dormant.id);
await setStatus(alice, "DORMANT");
await api("GET", claimPath(dormant.id), undefined, alice, 404);
await reject(dormant.id, "APPROVE", manager);
await perform(dormant.id, "RETURN", manager);
await perform(reapplication.id, "REVOKE", manager);
replay(await post(eventPath(reapplication.id), reapproved.body), reapproved.event);
await setStatus(alice, "ACTIVE");
await perform(dormant.id, "WITHDRAW", alice);

// Club locking serializes one ongoing application, independent approvals and parent-revoke/renewal races.
const raceType = await post(`${adminPath}/types`, typeBody(`Races-${run}`));
const createRace = await Promise.all(
  [0, 1].map(() => api("POST", `${memberPath}/claims`, claimBody(raceType), alice, null)),
);

assert.deepEqual(createRace.map((row) => row.status).sort(), [200, 409]);

const raced = createRace.find((row) => row.status === 200).data;
const racedSubmit = await submit(raced.id);
const sameApprovalBody = eventBody("APPROVE", racedSubmit.event.version, racedSubmit.event.id);
const sameApprovalRace = await Promise.all(
  [0, 1].map(() => api("POST", eventPath(raced.id), sameApprovalBody, owner, null)),
);

assert.deepEqual(
  sameApprovalRace.map((row) => row.status),
  [200, 200],
);

replay(sameApprovalRace[0].data, sameApprovalRace[1].data);

assert.equal((await allEvents(raced.id)).filter((row) => row.actionCode === "APPROVE").length, 1);

await phase(raced.id, "DUE");

const raceRenewal = await create(raceType, alice, { previousClaimId: raced.id });
const raceRenewalSubmit = await submit(raceRenewal.id);
const parentBeforeRace = (await detail(raced.id)).claim;
const parentRevokeBody = eventBody(
  "REVOKE",
  parentBeforeRace.version,
  parentBeforeRace.latestApprovalEventId,
);
const renewalApproveBody = eventBody(
  "APPROVE",
  raceRenewalSubmit.event.version,
  raceRenewalSubmit.event.id,
);
const parentRace = await Promise.all([
  api("POST", eventPath(raced.id), parentRevokeBody, owner, null),
  api("POST", eventPath(raceRenewal.id), renewalApproveBody, manager, null),
]);

assert.deepEqual(parentRace.map((row) => row.status).sort(), [200, 409]);

const raceParentNow = await detail(raced.id),
  raceChildNow = await detail(raceRenewal.id);

if (parentRace[0].status === 200) {
  assert.deepEqual(
    [
      raceParentNow.claim.statusCode,
      raceChildNow.claim.statusCode,
      raceChildNow.currentRecognition,
    ],
    ["REVOKED", "SUBMITTED", null],
  );
  assert.equal(
    (await allEvents(raced.id)).filter((row) => row.actionCode === "SUPERSEDE").length,
    0,
  );

  await perform(raceRenewal.id, "WITHDRAW", alice);
} else {
  assert.deepEqual(
    [
      raceParentNow.claim.statusCode,
      raceChildNow.claim.statusCode,
      raceChildNow.currentRecognition.claimId,
    ],
    ["SUPERSEDED", "APPROVED", raceRenewal.id],
  );
  assert.equal(
    (await allEvents(raced.id)).filter((row) => row.actionCode === "SUPERSEDE").length,
    1,
  );
}

const collisionClaims = [];

for (const user of [bob, carol]) {
  const row = await create(raceType, user);

  collisionClaims.push({ row, submission: await submit(row.id, user) });
}

const collisionKey = randomUUID();
const collisionBodies = collisionClaims.map(({ submission }) =>
  eventBody("APPROVE", submission.event.version, submission.event.id, {
    operationKey: collisionKey,
  }),
);
const operationRace = await Promise.all(
  collisionClaims.map(({ row }, index) =>
    api("POST", eventPath(row.id), collisionBodies[index], owner, null),
  ),
);

assert.deepEqual(operationRace.map((row) => row.status).sort(), [200, 409]);

for (const [index, { row }] of collisionClaims.entries()) {
  const current = await detail(row.id),
    won = operationRace[index].status === 200;

  assert.deepEqual(
    [current.claim.statusCode, current.claim.version, current.events.length],
    won ? ["APPROVED", 2, 3] : ["SUBMITTED", 1, 2],
  );
}

const collisionWinnerIndex = operationRace.findIndex((row) => row.status === 200),
  collisionWinner = collisionClaims[collisionWinnerIndex].row;

await api(
  "POST",
  eventPath(collisionWinner.id),
  { ...collisionBodies[collisionWinnerIndex], note: "같은 작업 번호의 다른 사유" },
  owner,
  409,
);
await api(
  "POST",
  eventPath(collisionWinner.id),
  collisionBodies[collisionWinnerIndex],
  manager,
  409,
);

// Permission checks precede replay, including after a later criterion/recognition state change.
await setPositions(manager, [roles.VIEWER.clubPositionId]);

assert.equal((await detail(main.id, manager)).canManage, false);

await api("POST", eventPath(main.id), firstApproval.body, manager, 403);
await api("POST", eventPath(main.id, true), firstApproval.body, manager, 403);
await setPositions(manager, []);
await api("GET", claimPath(main.id), undefined, manager, 404);
await api("GET", adminPath, undefined, manager, 403);
await api("POST", eventPath(main.id), firstApproval.body, manager, 404);
await api("POST", eventPath(main.id, true), firstApproval.body, manager, 403);

assert.equal((await get(memberPath, manager)).canViewAdmin, false);

await setPositions(manager, [roles.MANAGER.clubPositionId]);
replay(await post(eventPath(main.id), firstApproval.body, manager), firstApproval.event);

// Independent feeds support more than 30 types, claims, current recognitions and historical criteria.
const pagePrefix = `Qualifications-page-${run}`,
  pageTypes = [],
  pageClaims = [];

for (let index = 0; index < 31; index++) {
  const type = await post(
    `${adminPath}/types`,
    typeBody(`${pagePrefix}-${String(index).padStart(2, "0")}`, {
      validityDays: index === 30 ? null : index + 1,
    }),
  );

  pageTypes.push(type);

  const row = await create(type, bob);

  pageClaims.push(row);
  await submit(row.id, bob);
  await approve(row.id);
}

const encodedPrefix = encodeURIComponent(pagePrefix);

for (const [target, user] of [
  [memberPath, bob],
  [adminPath, owner],
]) {
  const types0 = await get(`${target}/types?query=${encodedPrefix}&page=0`, user),
    types1 = await get(`${target}/types?query=${encodedPrefix}&page=1`, user);

  assert.deepEqual(
    [types0.types.length, types0.hasMore, types1.types.length, types1.hasMore],
    [30, true, 1, false],
  );
  assert.deepEqual(
    [...types0.types, ...types1.types].map((row) => row.id),
    pageTypes.map((row) => row.id),
  );

  const claims0 = await get(`${target}?status=ALL&query=${encodedPrefix}&page=0`, user),
    claims1 = await get(`${target}?status=ALL&query=${encodedPrefix}&page=1`, user);

  assert.deepEqual(
    [claims0.claims.length, claims0.hasMore, claims1.claims.length, claims1.hasMore],
    [30, true, 1, false],
  );
  assert.deepEqual(
    [...claims0.claims, ...claims1.claims].map((row) => row.id),
    pageClaims.map((row) => row.id).toReversed(),
  );

  const shelf0 = await get(`${target}/recognitions?query=${encodedPrefix}&page=0`, user),
    shelf1 = await get(`${target}/recognitions?query=${encodedPrefix}&page=1`, user);

  assert.deepEqual(
    [shelf0.recognitions.length, shelf0.hasMore, shelf1.recognitions.length, shelf1.hasMore],
    [30, true, 1, false],
  );
  assert.deepEqual(
    [...shelf0.recognitions, ...shelf1.recognitions].map((row) => row.claimId),
    pageClaims.map((row) => row.id),
  );
}

assert.equal((await get(`${memberPath}?query=${encodedPrefix}`, alice)).claims.length, 0);
assert.equal(
  (await get(`${memberPath}/recognitions?query=${encodedPrefix}`, alice)).recognitions.length,
  0,
);

let revisionType = pageTypes[0];

for (let index = 0; index < 31; index++) {
  revisionType = await saveType(revisionType, { criteriaText: `구별되는 개정 기준 ${index}` });
}

const revisions0 = await typeDetail(revisionType.id, bob),
  revisions1 = await typeDetail(revisionType.id, bob, 1);

assert.deepEqual(
  [
    revisions0.revisions.length,
    revisions0.hasMoreRevisions,
    revisions1.revisions.length,
    revisions1.hasMoreRevisions,
  ],
  [30, true, 2, false],
);
assert.equal(revisions1.revisions.at(-1).criteriaText, pageTypes[0].criteriaText);
assert.equal(revisions0.currentRecognition.claimId, pageClaims[0].id);
assert.equal(revisions0.currentRecognition.criterionRevisionNumber, 1);

const recognitionBeforeDraft = revisions0.currentRecognition;
const pageRenewal = await create(revisionType, bob, { previousClaimId: pageClaims[0].id });
const typeWithRenewal = await typeDetail(revisionType.id, bob);

assert.deepEqual(
  [
    typeWithRenewal.currentRecognition.claimId,
    typeWithRenewal.currentRecognition.validUntil,
    typeWithRenewal.ongoingClaim.id,
  ],
  [recognitionBeforeDraft.claimId, recognitionBeforeDraft.validUntil, pageRenewal.id],
);
assert.equal((await typeDetail(revisionType.id, owner)).currentRecognition, null);

for (let index = 0; index < 31; index++) {
  const row = (await detail(pageRenewal.id, bob)).claim;

  await put(
    claimPath(pageRenewal.id),
    claimBody(revisionType, {
      previousClaimId: pageClaims[0].id,
      expectedVersion: row.version,
      evidenceText: `${privateProof} 이력 보완 ${index}`,
    }),
    bob,
  );
}

assert.deepEqual(
  [
    (await detail(pageRenewal.id, bob)).events.length,
    (await detail(pageRenewal.id, bob)).hasMoreEvents,
    (await get(`${claimPath(pageRenewal.id)}?eventPage=1`, bob)).events.length,
  ],
  [30, true, 2],
);
assert.equal((await allEvents(pageRenewal.id)).length, 32);

for (const suffix of ["eventPage=-1", "eventPage=10001"]) {
  await api("GET", `${claimPath(main.id)}?${suffix}`, undefined, alice, 400);
}

for (const suffix of ["revisionPage=-1", "revisionPage=10001"]) {
  await api("GET", `${memberPath}/types/${finite.id}?${suffix}`, undefined, alice, 400);
}

const selected = await get(
  `${memberPath}?claimId=${main.id}&status=DRAFT&query=없는검색&page=10000`,
  alice,
);

assert.deepEqual(
  selected.claims.map((row) => row.id),
  [main.id],
);
assert.deepEqual(
  (await get(`${adminPath}?claimId=${main.id}&status=DRAFT&query=없는검색&page=10000`)).claims.map(
    (row) => row.id,
  ),
  [main.id],
);

// Counts and head projections ignore list filters; an ongoing renewal never double-counts its parent.
await phase(pageClaims[1].id, "EXPIRED");

const ownerReview = await create(pageTypes[2], owner);

await submit(ownerReview.id, owner);
await phase(ownerReview.id, "OVERDUE");

const aged = await create(pageTypes[3], alice);

await submit(aged.id, alice);
await phase(aged.id, "OVERDUE");

const pendingPage = await get(`${adminPath}?query=${encodedPrefix}&status=SUBMITTED`);

assert.deepEqual(
  pendingPage.claims.map((row) => row.id),
  [ownerReview.id, aged.id],
);

const typeMap = new Map();

for (let page = 0; ; page++) {
  const result = await get(`${memberPath}/types?status=ALL&page=${page}`);

  for (const row of result.types) {
    typeMap.set(row.id, row);
  }

  if (!result.hasMore) {
    break;
  }

  assert.ok(page < 100);
}

const rows = await allClaims(),
  heads = new Map();

for (const row of rows) {
  if (row.latestApprovalEventId == null) {
    continue;
  }

  const key = `${row.clubProfileId}:${row.typeId}`,
    previous = heads.get(key);

  if (!previous || row.latestApprovalEventId > previous.latestApprovalEventId) {
    heads.set(key, row);
  }
}

const activeHeads = [...heads.values()].filter((row) => row.statusCode === "APPROVED");
const actualHeads = await allRecognitions(owner, true);

assert.deepEqual(
  actualHeads.map((row) => row.claimId).toSorted((a, b) => a - b),
  activeHeads.map((row) => row.id).toSorted((a, b) => a - b),
);

noPrivate(actualHeads);

const ongoingStates = new Set(["DRAFT", "RETURNED", "SUBMITTED"]);

for (const user of [owner, ...users]) {
  const home = await get(memberPath, user),
    own = rows.filter((row) => row.clubProfileId === profileId(user)),
    today = home.serverNow.slice(0, 10);

  assert.ok(home.claims.every((row) => row.clubProfileId === profileId(user)));

  const renewalHeads = activeHeads.filter(
    (row) =>
      row.clubProfileId === profileId(user) &&
      row.validUntil != null &&
      row.validUntil <= date(30) &&
      typeMap.get(row.typeId).acceptingApplications &&
      !own.some((claim) => claim.typeId === row.typeId && ongoingStates.has(claim.statusCode)),
  );
  const ownPending =
    own.filter((row) => ["DRAFT", "RETURNED"].includes(row.statusCode)).length +
    renewalHeads.length;
  const ownOverdue = renewalHeads.filter((row) => row.validUntil < today).length;

  assert.deepEqual([home.pendingCount, home.overdueCount], [ownPending, ownOverdue]);

  const hidden = await get(`${memberPath}?query=없는검색&status=REVOKED&page=10000`, user);

  assert.deepEqual(
    [hidden.pendingCount, hidden.overdueCount],
    [home.pendingCount, home.overdueCount],
  );

  const summary = await get(`${path}/more/summary`, user);

  noPrivate(summary);

  const item = summary.featureStatuses.find(
    (entry) => entry.featureKey === "ACTIVITY_QUALIFICATION",
  );

  assert.ok(item);
  assert.deepEqual([item.userPendingCount, item.userOverdueCount], [ownPending, ownOverdue]);

  if (home.canViewAdmin) {
    const admin = await get(adminPath, user),
      pending = rows.filter(
        (row) => row.statusCode === "SUBMITTED" && row.clubProfileId !== profileId(user),
      );
    const cutoff = Date.parse(`${home.serverNow}Z`) - 7 * 86400000;
    const overdue = pending.filter((row) => Date.parse(`${row.submittedAt}Z`) <= cutoff).length;

    assert.deepEqual(
      [admin.pendingCount, admin.overdueCount, item.adminPendingCount, item.adminOverdueCount],
      [pending.length, overdue, pending.length, overdue],
    );

    const filtered = await get(`${adminPath}?query=없는검색&status=APPROVED&page=10000`, user);

    assert.deepEqual(
      [filtered.pendingCount, filtered.overdueCount],
      [admin.pendingCount, admin.overdueCount],
    );
  } else {
    assert.deepEqual([item.adminPendingCount, item.adminOverdueCount], [0, 0]);
  }
}

const notices = await get("/notifications?size=50", alice);

noPrivate(notices);

assert.ok(
  notices.items.some(
    (entry) =>
      entry.clubId === clubId &&
      entry.resourceId === aged.id &&
      entry.targetPath === `/clubs/${clubId}/more/qualifications?status=ALL&claimId=${aged.id}`,
  ),
);
assert.ok(
  !(await get("/notifications?size=50", viewer)).items.some(
    (entry) =>
      entry.clubId === clubId &&
      entry.targetPath?.startsWith(`/clubs/${clubId}/more/qualifications?`),
  ),
);

// Foreign type/criterion/parent/source references cannot escape club scope; UUID uniqueness is per club.
const otherClubId = (
  await post("/clubs", { name: `활동 자격 타 모임 ${run}`, membershipPolicy: "OPEN" })
).clubId;
const otherPath = `/clubs/${otherClubId}`,
  otherMember = `${otherPath}/more/qualifications`,
  otherAdmin = `${otherPath}/admin/more/qualifications`;

await put(`${otherPath}/features`, { enabledFeatureKeys: ["ACTIVITY_QUALIFICATION"] });

const otherType = await post(`${otherAdmin}/types`, typeBody(finite.title));

await api("GET", `${otherMember}/claims/${main.id}`, undefined, owner, 404);
await api("GET", `${otherMember}/types/${finite.id}`, undefined, owner, 404);
await api(
  "POST",
  `${otherMember}/claims`,
  claimBody(otherType, { criterionId: finite.currentCriterionId }),
  owner,
  404,
);
await api(
  "POST",
  `${otherMember}/claims`,
  claimBody(otherType, { previousClaimId: main.id }),
  owner,
  404,
);

const otherClaim = await post(`${otherMember}/claims`, claimBody(otherType));
const reusedOtherBody = eventBody("SUBMIT", 0, null, {
  operationKey: originalSubmit.body.operationKey,
});

assert.equal(
  (await post(`${otherMember}/claims/${otherClaim.id}/events`, reusedOtherBody)).toStatusCode,
  "SUBMITTED",
);

await api(
  "POST",
  `${otherMember}/claims/${otherClaim.id}/events`,
  eventBody("REVOKE", 1, firstApproval.event.id),
  owner,
  404,
);
await api("POST", `${otherMember}/claims/${main.id}/events`, firstApproval.body, owner, 404);

const beforeOff = withoutClock(await detail(main.id, alice)),
  beforeType = withoutClock(await typeDetail(finite.id, alice));
const beforeShelf = await allRecognitions(bob);

await put(`${path}/features`, { enabledFeatureKeys: [] });

for (const target of [
  memberPath,
  adminPath,
  `${memberPath}/recognitions`,
  `${adminPath}/recognitions`,
  `${memberPath}/types`,
  `${adminPath}/types`,
  `${memberPath}/types/${finite.id}`,
  claimPath(main.id),
  claimPath(main.id, true),
]) {
  await api("GET", target, undefined, owner, 403);
}

await api("POST", eventPath(main.id), firstApproval.body, manager, 403);
await api("POST", eventPath(main.id), originalSubmit.body, alice, 403);
await api("POST", `${memberPath}/claims`, claimBody(finite), alice, 403);
await api("POST", `${adminPath}/types`, typeBody("OFF 생성 금지"), owner, 403);
await api(
  "PUT",
  `${adminPath}/types/${finite.id}`,
  typeBody(finite.title, { expectedVersion: finite.version }),
  owner,
  403,
);
await put(`${path}/features`, { enabledFeatureKeys: ["ACTIVITY_QUALIFICATION"] });

assert.deepEqual(withoutClock(await detail(main.id, alice)), beforeOff);
assert.deepEqual(withoutClock(await typeDetail(finite.id, alice)), beforeType);
assert.deepEqual(await allRecognitions(bob), beforeShelf);

replay(await post(eventPath(main.id), firstApproval.body, manager), firstApproval.event);
console.log(
  JSON.stringify(
    {
      result: "PASS",
      requests,
      clubId,
      typeId: finite.id,
      originalClaimId: main.id,
      replacementClaimId: renewal.id,
      reapplicationClaimId: reapplication.id,
      permanentClaimId: completion.id,
      agedClaimId: aged.id,
      pageRenewalClaimId: pageRenewal.id,
      ownerReviewClaimId: ownerReview.id,
      currentRecognitionCount: activeHeads.length,
      claimCount: rows.length,
      owner,
      alice,
      bob,
      carol,
      viewer,
      manager,
      createRace: createRace.map((row) => row.status),
      sameApprovalRace: sameApprovalRace.map((row) => row.status),
      parentRace: parentRace.map((row) => row.status),
      operationRace: operationRace.map((row) => row.status),
    },
    null,
    2,
  ),
);
