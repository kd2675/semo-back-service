/** Exercises only journeyServer's disposable H2. No alternate API/database host is accepted. */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

const base = "http://127.0.0.1:30280/api/semo/v1";
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(fixture.status, 200);
assert.equal((await fixture.json()).fixture, "semo-disposable-h2");

const run = Date.now();
const owner = "semo-journey-owner";
const alice = `volunteer-alice-${run}`,
  bob = `volunteer-bob-${run}`,
  carol = `volunteer-carol-${run}`;
const viewer = `volunteer-viewer-${run}`,
  manager = `volunteer-manager-${run}`,
  stranger = `volunteer-stranger-${run}`;
const privateTitle = `개인 봉사 활동 ${run}`,
  privateDescription = `공개하지 않을 활동 설명 ${run}`,
  privateProof = `개인 활동의 비공개 증빙 ${run}`;
let requests = 0;

function noPrivate(value) {
  const json = JSON.stringify(value);

  for (const value of [privateTitle, privateDescription, privateProof]) {
    assert.ok(!json.includes(value), "오류·공개 요약·알림에 개인 활동 내용이 노출되면 안 됩니다.");
  }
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
    assert.ok(envelope.message.length > 0);

    noPrivate(envelope);
  }
  if (
    method === "GET" &&
    /\/more\/volunteer-hours(?:\/claims\/\d+)?(?:\?|$)/.test(path) &&
    response.status !== 401
  ) {
    assert.match(
      response.headers.get("cache-control") ?? "",
      /(?:^|,)\s*no-store\b/i,
      "봉사시간·증빙은 HTTP 캐시에 남기지 않아야 합니다.",
    );
  }

  return { status: response.status, data: envelope.data };
}

const get = async (path, user = owner) => (await api("GET", path, undefined, user)).data;

const post = async (path, body, user = owner) => (await api("POST", path, body, user)).data;

const put = async (path, body, user = owner) => (await api("PUT", path, body, user)).data;

const replay = (actual, original) =>
  assert.deepEqual(actual, original, "같은 UUID 재시도는 최초 불변 이벤트를 반환해야 합니다.");

const withoutClock = ({ serverNow, ...value }) => value;

const users = [alice, bob, carol, viewer, manager];

for (const user of [owner, ...users, stranger]) {
  await post("/profile/initialize", undefined, user);
}

const clubId = (
  await post("/clubs", { name: `봉사시간 운영 검증 ${run}`, membershipPolicy: "OPEN" })
).clubId;
const path = `/clubs/${clubId}`,
  memberPath = `${path}/more/volunteer-hours`,
  adminPath = `${path}/admin/more/volunteer-hours`;

for (const user of users) {
  await post(`${path}/join-requests`, {}, user);
}

await api("GET", memberPath, undefined, owner, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["VOLUNTEER_HOURS"] });

const roles = {};

for (const accessLevel of ["VIEWER", "MANAGER"]) {
  roles[accessLevel] = (
    await post(`${path}/admin/more/roles`, {
      displayName: `봉사시간 ${accessLevel}`,
      positionCode: `VOLUNTEER_${accessLevel}`,
      iconName: "volunteer_activism",
      colorHex: "#0053dd",
      featureGrants: [
        {
          featureKey: "VOLUNTEER_HOURS",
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

const features = await get(`${path}/features`);

assert.deepEqual(
  features.filter((entry) => entry.enabled && !entry.mandatory).map((entry) => entry.featureKey),
  ["VOLUNTEER_HOURS"],
);

const feature = features.find((entry) => entry.featureKey === "VOLUNTEER_HOURS");

assert.deepEqual(
  [feature.userPath, feature.adminPath],
  [`/clubs/${clubId}/more/volunteer-hours`, `/clubs/${clubId}/admin/more/volunteer-hours`],
);

await api("GET", memberPath, undefined, null, 401);
await api("GET", memberPath, undefined, stranger, 404);
await api("GET", adminPath, undefined, alice, 403);

assert.deepEqual(
  [(await get(adminPath, viewer)).canViewAdmin, (await get(adminPath, viewer)).canManage],
  [true, false],
);

const empty = await get(memberPath, alice);

assert.deepEqual(
  [
    empty.canViewAdmin,
    empty.canManage,
    empty.approvedMinutes,
    empty.pendingCount,
    empty.overdueCount,
    empty.claims.length,
  ],
  [false, false, 0, 0, 0, 0],
);
assert.match(empty.serverNow, /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::00)?$/);

// UTC arithmetic here treats the server's KST wall-clock string as a coordinate, not a device timezone.
const clock = new Date(`${empty.serverNow.slice(0, 16)}:00Z`).getTime();

const time = (minutes) => new Date(clock + minutes * 60_000).toISOString().slice(0, 16);

const claimPath = (id, admin = false) => `${admin ? adminPath : memberPath}/claims/${id}`;

const eventPath = (id, admin = false) => `${claimPath(id, admin)}/events`;

const detail = (id, user = owner, admin = false) => get(claimPath(id, admin), user);

const claimBody = (title, changes = {}) => ({
  activityTitle: title,
  description: privateDescription,
  startsAt: time(-3000),
  endsAt: time(-2880),
  breakMinutes: 30,
  evidenceText: privateProof,
  evidenceUrl: "https://example.com/volunteer-proof",
  previousClaimId: null,
  expectedVersion: null,
  ...changes,
});

const tracked = [];

async function create(title, user = alice, changes = {}, admin = false) {
  const row = await post(
    `${admin ? adminPath : memberPath}/claims`,
    claimBody(title, changes),
    user,
  );

  tracked.push({ id: row.id, user });

  return row;
}

const eventBody = (
  actionCode,
  expectedVersion,
  sourceEventId = null,
  note = `${actionCode} 확인 내용`,
) => ({ operationKey: randomUUID(), actionCode, expectedVersion, sourceEventId, note });

async function perform(
  id,
  action,
  user = alice,
  source = null,
  note = `${action} 확인 내용`,
  admin = false,
) {
  const current = await detail(id, user);
  const body = eventBody(action, current.claim.version, source, note);

  return { event: await post(eventPath(id, admin), body, user), body };
}

async function reject(
  id,
  action,
  user = owner,
  source = null,
  expected = 409,
  note = "거부 경계 확인",
) {
  const current = await detail(id);

  return api(
    "POST",
    eventPath(id),
    eventBody(action, current.claim.version, source, note),
    user,
    expected,
  );
}

const submit = (id, user = alice) => perform(id, "SUBMIT", user, null, null);

const approve = (id, submission, user = owner) =>
  perform(id, "APPROVE", user, submission.event.id, "활동 내용·시간·증빙을 대조했습니다.");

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

  assert.equal(new Set(rows.map((entry) => entry.id)).size, rows.length);

  return rows;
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

  assert.equal(new Set(rows.map((entry) => entry.id)).size, rows.length);

  return rows;
}

async function checkLedger() {
  const rows = await allClaims();
  let ledger = 0;

  for (const row of rows) {
    const events = await allEvents(row.id);
    const delta = events.reduce((sum, event) => sum + event.creditDeltaMinutes, 0);

    assert.equal(
      delta,
      row.creditedMinutes,
      `신청 ${row.id}의 불변 인정 증감 합계가 현재 인정 분과 달라서는 안 됩니다.`,
    );
    assert.equal(row.creditedMinutes, row.statusCode === "APPROVED" ? row.recordedMinutes : 0);

    for (const event of events) {
      assert.deepEqual(
        [event.creditDeltaMinutes, event.creditedMinutesAfter],
        event.actionCode === "APPROVE"
          ? [event.recordedMinutes, event.recordedMinutes]
          : event.actionCode === "REVOKE"
            ? [-event.recordedMinutes, 0]
            : [0, 0],
      );
    }

    ledger += delta;
  }

  for (const filter of ["", "?status=DRAFT&query=없는검색&page=10000", "?status=APPROVED"]) {
    assert.equal((await get(`${adminPath}${filter}`)).approvedMinutes, ledger);
  }

  for (const user of [owner, ...users]) {
    const expected = rows
      .filter((entry) => entry.clubProfileId === profileId(user))
      .reduce((sum, entry) => sum + entry.creditedMinutes, 0);

    for (const filter of ["", "?status=WITHDRAWN&query=없는검색&page=10000"]) {
      assert.equal((await get(`${memberPath}${filter}`, user)).approvedMinutes, expected);
    }
  }

  return ledger;
}

// Strict minute inputs, evidence and historical boundaries must be validated without coercion.
for (const query of [
  "page=-1",
  "page=10001",
  "status=INVALID",
  "claimId=0",
  "claimId=-1",
  `query=${"x".repeat(101)}`,
]) {
  await api("GET", `${memberPath}?${query}`, undefined, alice, 400);
}

const initial = claimBody(privateTitle);

for (const changes of [
  { activityTitle: " " },
  { activityTitle: "x".repeat(121) },
  { description: " " },
  { evidenceText: " " },
  { evidenceText: "x".repeat(2001) },
  { startsAt: "2026-02-30T12:00" },
  { startsAt: "2026-9-08T12:00" },
  { startsAt: `${time(-3000)}:00` },
  { startsAt: `${time(-3000)}+09:00` },
  { startsAt: "1999-12-31T00:00" },
  { endsAt: time(10) },
  { endsAt: time(-3000) },
  { startsAt: time(-5000) },
  { breakMinutes: 120 },
  { breakMinutes: -1 },
  { breakMinutes: 1440 },
  { breakMinutes: null },
  { breakMinutes: 1.5 },
  { breakMinutes: "30" },
  { breakMinutes: true },
  { previousClaimId: 0 },
  { previousClaimId: "1" },
  { previousClaimId: 1.5 },
  { expectedVersion: 0 },
]) {
  await api("POST", `${memberPath}/claims`, { ...initial, ...changes }, alice, 400);
}

for (const evidenceUrl of [
  "http://example.com/proof",
  "javascript:alert(1)",
  "https://user:pass@example.com/proof",
  "https:///proof",
]) {
  await api("POST", `${memberPath}/claims`, { ...initial, evidenceUrl }, alice, 400);
}

for (const numeric of ["3e1", "30.0"]) {
  await api(
    "POST",
    `${memberPath}/claims`,
    undefined,
    alice,
    400,
    JSON.stringify(initial).replace('"breakMinutes":30', `"breakMinutes":${numeric}`),
  );
}

const old = await create("2000년의 완료한 활동", carol, {
  startsAt: "2000-01-01T00:00",
  endsAt: "2000-01-01T00:01",
  breakMinutes: 0,
  evidenceUrl: null,
});

assert.equal(old.recordedMinutes, 1);

const crossMidnight = await create("자정을 넘긴 하루 활동", carol, {
  startsAt: "2001-01-01T23:30",
  endsAt: "2001-01-02T23:30",
  breakMinutes: 1439,
});

assert.equal(crossMidnight.recordedMinutes, 1);

await approve(old.id, await submit(old.id, carol));
await approve(crossMidnight.id, await submit(crossMidnight.id, carol));

const fullDay = await create("24시간 인정 분의 정수 합계", carol, {
  startsAt: "2001-12-31T23:30",
  endsAt: "2002-01-01T23:30",
  breakMinutes: 0,
});

assert.equal(
  (await approve(fullDay.id, await submit(fullDay.id, carol))).event.creditDeltaMinutes,
  1440,
);

// Every user owns their draft. Admin visibility never permits editing another member's proof.
const main = await create(privateTitle);

assert.deepEqual(
  [
    main.statusCode,
    main.version,
    main.recordedMinutes,
    main.creditedMinutes,
    main.clubProfileId,
    main.mine,
  ],
  ["DRAFT", 0, 90, 0, profileId(alice), true],
);
assert.ok(main.allowedActions.includes("SUBMIT"));

const originalCreate = (await detail(main.id, alice)).events[0];

assert.deepEqual(
  [originalCreate.actionCode, originalCreate.evidenceText, originalCreate.creditDeltaMinutes],
  ["CREATE", privateProof, 0],
);

await api("GET", claimPath(main.id), undefined, bob, 404);
await api("GET", `${memberPath}?claimId=${main.id}`, undefined, bob, 404);
await api("GET", `${memberPath}?claimId=${main.id}`, undefined, owner, 404);

assert.equal(
  (await get(memberPath)).claims.length,
  0,
  "운영자라도 사용자 목록은 본인 기록만 반환해야 합니다.",
);
assert.equal((await detail(main.id, viewer)).claim.id, main.id);

await api("PUT", claimPath(main.id, true), { ...initial, expectedVersion: 0 }, owner, 403);
await api("PUT", claimPath(main.id), { ...initial, expectedVersion: 0 }, bob, 404);

const firstEdit = await put(
  claimPath(main.id),
  { ...initial, evidenceText: `${privateProof} 최초 보완`, expectedVersion: 0 },
  alice,
);

assert.equal(firstEdit.version, 1);

await api("PUT", claimPath(main.id), { ...initial, expectedVersion: 0 }, alice, 409);

for (const expectedVersion of [null, -1, 1.5, "1"]) {
  await api("PUT", claimPath(main.id), { ...initial, expectedVersion }, alice, 400);
}

for (const changes of [
  { operationKey: "invalid" },
  { actionCode: "CORRECT" },
  { expectedVersion: null },
  { expectedVersion: "1" },
  { sourceEventId: 0 },
  { sourceEventId: "1" },
  { sourceEventId: originalCreate.id },
]) {
  await api(
    "POST",
    eventPath(main.id),
    { ...eventBody("SUBMIT", 1, null, null), ...changes },
    alice,
    400,
  );
}

assert.equal(
  (await get("/notifications?size=50", alice)).items.filter(
    (entry) => entry.clubId === clubId && entry.resourceType === "VOLUNTEER_TIME_CLAIM",
  ).length,
  0,
  "개인 초안 저장과 수정은 처리 알림을 만들지 않아야 합니다.",
);

const firstSubmit = await submit(main.id);

assert.deepEqual(
  [
    firstSubmit.event.toStatusCode,
    firstSubmit.event.version,
    firstSubmit.event.recordedMinutes,
    firstSubmit.event.creditDeltaMinutes,
  ],
  ["SUBMITTED", 2, 90, 0],
);
assert.equal((await get(memberPath, alice)).pendingCount, 0);
assert.equal((await get(adminPath)).pendingCount, 1);
assert.equal((await get(adminPath)).overdueCount, 0);

await api("PUT", claimPath(main.id), { ...initial, expectedVersion: 2 }, alice, 409);
await reject(main.id, "APPROVE", viewer, firstSubmit.event.id, 403);
await reject(main.id, "APPROVE", alice, firstSubmit.event.id, 403);
await reject(main.id, "RETURN", alice, firstSubmit.event.id, 403);

for (const action of ["APPROVE", "RETURN"]) {
  await reject(main.id, action, owner, null, 400);
  await reject(main.id, action, owner, firstSubmit.event.id, 400, " ");
}

await reject(main.id, "WITHDRAW", owner, null, 403);

const returned = await perform(
  main.id,
  "RETURN",
  manager,
  firstSubmit.event.id,
  "시간과 증빙 내용을 보완해주세요.",
  true,
);

assert.equal(returned.event.creditDeltaMinutes, 0);
assert.equal((await get(memberPath, alice)).pendingCount, 1);

const revisedBody = {
  ...initial,
  startsAt: time(-3030),
  breakMinutes: 20,
  evidenceText: `${privateProof} 새 증빙`,
  expectedVersion: returned.event.version,
};
const revised = await put(claimPath(main.id), revisedBody, alice);

assert.deepEqual(
  [revised.statusCode, revised.recordedMinutes, revised.version],
  ["RETURNED", 130, 4],
);

const secondSubmit = await submit(main.id);
const beforeStaleReview = withoutClock(await detail(main.id));

await reject(main.id, "APPROVE", owner, firstSubmit.event.id);
await reject(main.id, "RETURN", owner, firstSubmit.event.id);

assert.deepEqual(withoutClock(await detail(main.id)), beforeStaleReview);

const firstApproval = await approve(main.id, secondSubmit);

assert.deepEqual(
  [
    firstApproval.event.creditDeltaMinutes,
    firstApproval.event.creditedMinutesAfter,
    firstApproval.event.version,
  ],
  [130, 130, 6],
);
assert.equal((await get(memberPath, alice)).approvedMinutes, 130);

const noticeCount = (await get("/notifications?size=50", alice)).items.length;

replay(await post(eventPath(main.id), firstSubmit.body, alice), firstSubmit.event);
replay(
  await post(
    eventPath(main.id),
    { ...firstSubmit.body, operationKey: firstSubmit.body.operationKey.toUpperCase() },
    alice,
  ),
  firstSubmit.event,
);
replay(await post(eventPath(main.id), returned.body, manager), returned.event);
replay(await post(eventPath(main.id), firstApproval.body), firstApproval.event);

assert.equal(
  (await get("/notifications?size=50", alice)).items.length,
  noticeCount,
  "원본 재시도는 처리 알림을 중복 발송하면 안 됩니다.",
);

const unchanged = withoutClock(await detail(main.id));

await api(
  "POST",
  eventPath(main.id),
  { ...firstApproval.body, note: "같은 UUID의 다른 사유" },
  owner,
  409,
);
await api("POST", eventPath(main.id), firstApproval.body, manager, 409);

assert.deepEqual(withoutClock(await detail(main.id)), unchanged);

const immutable = await allEvents(main.id);

replay(
  immutable.find((entry) => entry.id === originalCreate.id),
  originalCreate,
);
replay(
  immutable.find((entry) => entry.id === firstSubmit.event.id),
  firstSubmit.event,
);

assert.ok(
  immutable.some(
    (entry) => entry.actionCode === "UPDATE" && entry.evidenceText === revisedBody.evidenceText,
  ),
);

// Self-review is forbidden even for club owners; another manager provides independent approval.
const ownerClaim = await create(
  "운영자 본인의 활동",
  owner,
  { startsAt: time(-7000), endsAt: time(-6940), breakMinutes: 0 },
  true,
);
const ownerSubmit = await submit(ownerClaim.id, owner);
const ownerPending = (await get(adminPath)).pendingCount;

assert.ok(
  !(await detail(ownerClaim.id)).claim.allowedActions.some(
    (entry) => entry === "APPROVE" || entry === "RETURN",
  ),
);

await reject(ownerClaim.id, "APPROVE", owner, ownerSubmit.event.id, 403);
await reject(ownerClaim.id, "RETURN", owner, ownerSubmit.event.id, 403);

assert.equal((await get(adminPath, manager)).pendingCount, ownerPending + 1);

const ownerApproval = await approve(ownerClaim.id, ownerSubmit, manager);

assert.equal((await get(memberPath)).approvedMinutes, 60);

// Pending submissions do not reserve time. Only approval locks recognized intervals across all claims.
const overlap = await create("휴게가 있어도 중복 구간인 신청", alice, {
  startsAt: time(-3000),
  endsAt: time(-2970),
  breakMinutes: 29,
});
const overlapSubmit = await submit(overlap.id);

assert.equal(overlap.recordedMinutes, 1);

const beforeOverlap = withoutClock(await detail(overlap.id));
const conflict = await reject(overlap.id, "APPROVE", owner, overlapSubmit.event.id);

assert.equal(conflict.status, 409);
assert.deepEqual(withoutClock(await detail(overlap.id)), beforeOverlap);

const adjacent = await create("끝 시각부터 인접한 활동", alice, {
  startsAt: time(-2880),
  endsAt: time(-2820),
  breakMinutes: 0,
});
const adjacentApproval = await approve(adjacent.id, await submit(adjacent.id));

assert.equal(adjacentApproval.event.creditDeltaMinutes, 60);

const bobSame = await create("다른 회원은 같은 시간 활동 가능", bob, {
  startsAt: time(-3030),
  endsAt: time(-2880),
  breakMinutes: 20,
});

await approve(bobSame.id, await submit(bobSame.id, bob));

const raceClaims = [];

for (const name of ["A", "B"]) {
  const row = await create(`동시 중복 승인 ${name}`, alice, {
    startsAt: time(-6000),
    endsAt: time(-5880),
    breakMinutes: 0,
  });

  raceClaims.push({ row, submission: await submit(row.id) });
}

const raceBodies = raceClaims.map(({ submission }) =>
  eventBody("APPROVE", submission.event.version, submission.event.id, "서로 다른 신청의 동시 검토"),
);
const raceAttempts = await Promise.all(
  raceClaims.map(({ row }, index) =>
    api("POST", eventPath(row.id), raceBodies[index], [owner, manager][index], null),
  ),
);

assert.deepEqual(raceAttempts.map((entry) => entry.status).sort(), [200, 409]);

const raceRows = await Promise.all(raceClaims.map(({ row }) => detail(row.id)));

assert.deepEqual(raceRows.map((entry) => entry.claim.statusCode).sort(), ["APPROVED", "SUBMITTED"]);
assert.equal(
  raceRows.reduce((sum, entry) => sum + entry.claim.creditedMinutes, 0),
  120,
);

// Revoke subtracts exactly the credited amount. Correction creates a new independent draft and proof chain.
await reject(main.id, "REVOKE", owner, secondSubmit.event.id);
await reject(main.id, "REVOKE", bob, firstApproval.event.id, 404);
await reject(main.id, "REVOKE", viewer, firstApproval.event.id, 403);
await reject(main.id, "REVOKE", alice, firstApproval.event.id, 400, " ");

const revoked = await perform(
  main.id,
  "REVOKE",
  alice,
  firstApproval.event.id,
  "활동시간 일부를 잘못 입력해 인정 취소합니다.",
);

assert.deepEqual(
  [
    revoked.event.toStatusCode,
    revoked.event.creditDeltaMinutes,
    revoked.event.creditedMinutesAfter,
  ],
  ["REVOKED", -130, 0],
);

replay(await post(eventPath(main.id), revoked.body, alice), revoked.event);
replay(await post(eventPath(main.id), firstApproval.body), firstApproval.event);

assert.equal((await detail(main.id, alice)).claim.creditedMinutes, 0);

await reject(main.id, "APPROVE", owner, secondSubmit.event.id);
await api(
  "PUT",
  claimPath(main.id),
  { ...revisedBody, expectedVersion: revoked.event.version },
  alice,
  409,
);
await api(
  "POST",
  `${memberPath}/claims`,
  claimBody("다른 회원 원본 정정", { previousClaimId: main.id }),
  bob,
  404,
);
await api(
  "POST",
  `${memberPath}/claims`,
  claimBody("운영자도 다른 회원 원본 정정 불가", { previousClaimId: main.id }),
  owner,
  404,
);
await api(
  "POST",
  `${memberPath}/claims`,
  claimBody("승인 상태 원본 정정 불가", { previousClaimId: adjacent.id }),
  alice,
  409,
);

const corrected = await create("인정 취소 후 정정 신청", alice, {
  previousClaimId: main.id,
  startsAt: time(-3000),
  endsAt: time(-2880),
  breakMinutes: 10,
});
const duplicateDraft = await create("같은 원본의 또 다른 정정 초안", alice, {
  previousClaimId: main.id,
});

assert.deepEqual(
  [corrected.statusCode, corrected.version, corrected.previousClaimId, corrected.creditedMinutes],
  ["DRAFT", 0, main.id, 0],
);
assert.equal((await detail(corrected.id)).events.length, 1);

await api(
  "PUT",
  claimPath(corrected.id),
  claimBody("원본 연결 변경 시도", { expectedVersion: 0 }),
  alice,
  400,
);

const correctedSubmit = await submit(corrected.id);

await reject(corrected.id, "APPROVE", owner, secondSubmit.event.id, 404);

const correctedApproval = await approve(corrected.id, correctedSubmit);

assert.equal(correctedApproval.event.creditDeltaMinutes, 110);

await reject(overlap.id, "APPROVE", owner, overlapSubmit.event.id);

assert.equal((await detail(duplicateDraft.id)).claim.statusCode, "DRAFT");

// Actor/action authorization precedes original-operation replay; revoking a role removes private history.
await setPositions(manager, [roles.VIEWER.clubPositionId]);
await api("POST", eventPath(ownerClaim.id), ownerApproval.body, manager, 403);

assert.equal((await detail(ownerClaim.id, manager)).claim.id, ownerClaim.id);

await setPositions(manager, []);
await api("GET", claimPath(ownerClaim.id), undefined, manager, 404);
await api("GET", claimPath(ownerClaim.id, true), undefined, manager, 403);
await api("POST", eventPath(ownerClaim.id), ownerApproval.body, manager, 404);
await api("POST", eventPath(ownerClaim.id, true), ownerApproval.body, manager, 403);

const downgraded = await get(memberPath, manager);

assert.deepEqual(
  [
    downgraded.canViewAdmin,
    downgraded.canManage,
    downgraded.claims.length,
    downgraded.approvedMinutes,
  ],
  [false, false, 0, 0],
);

noPrivate(downgraded);
await setPositions(manager, [roles.MANAGER.clubPositionId]);
replay(await post(eventPath(ownerClaim.id), ownerApproval.body, manager), ownerApproval.event);

const managerRevoked = await perform(
  ownerClaim.id,
  "REVOKE",
  manager,
  ownerApproval.event.id,
  "운영 검토 결과 원본 시간을 취소합니다.",
);

assert.deepEqual(
  [managerRevoked.event.creditDeltaMinutes, managerRevoked.event.creditedMinutesAfter],
  [-60, 0],
);

await setPositions(manager, []);
await api("POST", eventPath(ownerClaim.id), managerRevoked.body, manager, 404);
await setPositions(manager, [roles.MANAGER.clubPositionId]);

// Inactive claimants cannot receive new credit, but review return/revocation can clear their records.
const inactive = await create("휴면 회원 대기 신청", carol, {
  startsAt: time(-9000),
  endsAt: time(-8910),
  breakMinutes: 0,
});
const inactiveSubmit = await submit(inactive.id, carol);
const inactiveApproved = await create("휴면 이전 인정 활동", carol, {
  startsAt: time(-8900),
  endsAt: time(-8840),
  breakMinutes: 0,
});
const inactiveApproval = await approve(
  inactiveApproved.id,
  await submit(inactiveApproved.id, carol),
);

await setStatus(carol, "DORMANT");
await api("GET", memberPath, undefined, carol, 404);
await api("POST", eventPath(inactive.id), inactiveSubmit.body, carol, 404);

assert.equal((await detail(inactive.id)).claim.memberActive, false);
assert.ok(!(await detail(inactive.id)).claim.allowedActions.includes("APPROVE"));

await reject(inactive.id, "APPROVE", owner, inactiveSubmit.event.id);

const inactiveReturn = await perform(
  inactive.id,
  "RETURN",
  owner,
  inactiveSubmit.event.id,
  "회원 활동 재개 후 확인이 필요합니다.",
);

assert.equal(inactiveReturn.event.toStatusCode, "RETURNED");

replay(await post(eventPath(inactiveApproved.id), inactiveApproval.body), inactiveApproval.event);

const inactiveRevoke = await perform(
  inactiveApproved.id,
  "REVOKE",
  owner,
  inactiveApproval.event.id,
  "휴면 여부와 무관하게 잘못된 인정을 정정합니다.",
);

assert.equal(inactiveRevoke.event.creditDeltaMinutes, -60);

await setStatus(carol, "ACTIVE");

// UUID collisions span different claims, and the failed transaction must not leave events or credit.
const collisionClaims = [];

for (const [index, user] of [alice, bob].entries()) {
  const row = await create(`작업 번호 충돌 ${index}`, user, {
    startsAt: time(-11000),
    endsAt: time(-10940),
    breakMinutes: 0,
  });

  collisionClaims.push({ row, user, submission: await submit(row.id, user) });
}

const collisionKey = randomUUID();
const collisionBodies = collisionClaims.map(({ submission }) => ({
  ...eventBody("APPROVE", submission.event.version, submission.event.id, "같은 작업 번호의 승인"),
  operationKey: collisionKey,
}));
const collisionAttempts = await Promise.all(
  collisionClaims.map(({ row }, index) =>
    api("POST", eventPath(row.id), collisionBodies[index], owner, null),
  ),
);

assert.deepEqual(collisionAttempts.map((entry) => entry.status).sort(), [200, 409]);

for (const [index, { row }] of collisionClaims.entries()) {
  const current = await detail(row.id),
    won = collisionAttempts[index].status === 200;

  assert.deepEqual(
    [
      current.claim.statusCode,
      current.claim.version,
      current.claim.creditedMinutes,
      current.events.length,
    ],
    won ? ["APPROVED", 2, 60, 3] : ["SUBMITTED", 1, 0, 2],
  );
}

const same = await create("같은 승인 요청 동시 재시도", bob, {
  startsAt: time(-12000),
  endsAt: time(-11940),
  breakMinutes: 0,
});
const sameSubmit = await submit(same.id, bob),
  sameBody = eventBody("APPROVE", 1, sameSubmit.event.id, "응답 유실로 동일 요청 재시도");
const sameAttempts = await Promise.all(
  [0, 1].map(() => api("POST", eventPath(same.id), sameBody, owner, null)),
);

assert.deepEqual(
  sameAttempts.map((entry) => entry.status),
  [200, 200],
);

replay(sameAttempts[0].data, sameAttempts[1].data);

assert.deepEqual(
  [(await detail(same.id)).claim.creditedMinutes, (await detail(same.id)).events.length],
  [60, 3],
);

const revokeRace = await Promise.all(
  [owner, bob].map((user) =>
    api(
      "POST",
      eventPath(same.id),
      eventBody("REVOKE", 2, sameAttempts[0].data.id, "본인·운영자 동시 인정 취소"),
      user,
      null,
    ),
  ),
);

assert.deepEqual(revokeRace.map((entry) => entry.status).sort(), [200, 409]);
assert.deepEqual(
  [
    (await detail(same.id)).claim.creditedMinutes,
    (await allEvents(same.id)).filter((entry) => entry.actionCode === "REVOKE").length,
  ],
  [0, 1],
);

// Withdrawal is terminal and subtracts no recognition. The personal queue includes only draft/returned.
for (const state of ["DRAFT", "SUBMITTED", "RETURNED"]) {
  const row = await create(`본인 철회 ${state}`, bob);

  if (state !== "DRAFT") {
    const submitted = await submit(row.id, bob);

    if (state === "RETURNED") {
      await perform(row.id, "RETURN", owner, submitted.event.id);
    }
  }

  await reject(row.id, "WITHDRAW", owner, null, 403);
  await reject(row.id, "WITHDRAW", bob, null, 400, " ");

  const withdrawn = await perform(row.id, "WITHDRAW", bob, null, "신청을 철회합니다.");

  assert.deepEqual(
    [withdrawn.event.toStatusCode, withdrawn.event.creditDeltaMinutes],
    ["WITHDRAWN", 0],
  );

  await reject(row.id, "SUBMIT", bob);
  await api(
    "PUT",
    claimPath(row.id),
    claimBody("철회 후 수정", { expectedVersion: withdrawn.event.version }),
    bob,
    409,
  );
  replay(await post(eventPath(row.id), withdrawn.body, bob), withdrawn.event);
}

// Immutable histories and lists remain complete beyond the 30-row page; summary ignores all filters.
const history = await create("여러 차례 보완한 신청", bob);
let historyVersion = 0;

for (let index = 0; index < 31; index++) {
  const saved = await put(
    claimPath(history.id),
    claimBody(`여러 차례 보완한 신청 ${index}`, {
      expectedVersion: historyVersion,
      evidenceText: `보완 기록 ${index}`,
    }),
    bob,
  );

  historyVersion = saved.version;
}

const historyFirst = await detail(history.id, bob),
  historySecond = await get(`${claimPath(history.id)}?eventPage=1`, bob);

assert.deepEqual(
  [
    historyFirst.events.length,
    historyFirst.hasMoreEvents,
    historySecond.events.length,
    historySecond.hasMoreEvents,
  ],
  [30, true, 2, false],
);
assert.equal((await allEvents(history.id, bob)).length, 32);

for (const query of ["eventPage=-1", "eventPage=10001"]) {
  await api("GET", `${claimPath(history.id)}?${query}`, undefined, bob, 400);
}

const feedPrefix = `봉사시간 페이지 ${run}`,
  feed = [];

for (let index = 0; index < 31; index++) {
  feed.push(await create(`${feedPrefix} ${index}`, bob));
}

const feedQuery = `query=${encodeURIComponent(feedPrefix)}&status=DRAFT`;

for (const [target, user] of [
  [memberPath, bob],
  [adminPath, owner],
]) {
  const first = await get(`${target}?${feedQuery}&page=0`, user),
    second = await get(`${target}?${feedQuery}&page=1`, user);

  assert.deepEqual(
    [first.claims.length, first.hasMore, second.claims.length, second.hasMore],
    [30, true, 1, false],
  );
  assert.deepEqual(
    [...first.claims, ...second.claims].map((entry) => entry.id),
    feed.map((entry) => entry.id).reverse(),
  );
}

assert.equal((await get(`${memberPath}?${feedQuery}`, alice)).claims.length, 0);

const selected = await get(
  `${memberPath}?claimId=${feed[0].id}&query=없는검색&status=APPROVED&page=10000`,
  bob,
);

assert.deepEqual(
  selected.claims.map((entry) => entry.id),
  [feed[0].id],
);

const operatorSelected = await get(
  `${adminPath}?claimId=${main.id}&query=없는검색&status=DRAFT&page=10000`,
);

assert.deepEqual(
  operatorSelected.claims.map((entry) => entry.id),
  [main.id],
);

const aged = await create("7일 이상 검토 대기", bob);

await submit(aged.id, bob);

const beforeAged = (await get(adminPath)).overdueCount;
const agedResponse = await fetch(
  `${base}/__journey-fixture/volunteer-hours/${aged.id}/aged?clubId=${clubId}`,
  {
    method: "POST",
    headers: { "X-Journey-Fixture": "semo-disposable-h2" },
    signal: AbortSignal.timeout(3000),
  },
);

assert.equal(agedResponse.status, 200);

const agedFixture = await agedResponse.json();

assert.equal(agedFixture.fixture, "semo-disposable-h2");
assert.equal(agedFixture.updated, 1);
assert.equal((await get(adminPath)).overdueCount, beforeAged + 1);

const ledgerTotal = await checkLedger();
const rows = await allClaims();

assert.equal(
  (await get(adminPath)).pendingCount,
  rows.filter(
    (entry) => entry.statusCode === "SUBMITTED" && entry.clubProfileId !== profileId(owner),
  ).length,
);

for (const user of [owner, ...users]) {
  const home = await get(memberPath, user);

  assert.equal(
    home.pendingCount,
    rows.filter(
      (entry) =>
        entry.clubProfileId === profileId(user) && ["DRAFT", "RETURNED"].includes(entry.statusCode),
    ).length,
  );
  assert.equal(home.overdueCount, 0);
  assert.ok(home.claims.every((entry) => entry.clubProfileId === profileId(user)));

  const summary = await get(`${path}/more/summary`, user);

  noPrivate(summary);

  const item = summary.featureStatuses.find((entry) => entry.featureKey === "VOLUNTEER_HOURS");

  assert.ok(item);
  assert.deepEqual([item.userPendingCount, item.userOverdueCount], [home.pendingCount, 0]);

  if (home.canViewAdmin) {
    const admin = await get(adminPath, user);

    assert.deepEqual(
      [item.adminPendingCount, item.adminOverdueCount],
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
      entry.resourceType === "VOLUNTEER_TIME_CLAIM" &&
      entry.resourceId === main.id &&
      entry.targetPath === `/clubs/${clubId}/more/volunteer-hours?status=ALL&claimId=${main.id}`,
  ),
  "처리 알림은 본인 신청으로 연결되어야 합니다.",
);
assert.ok(
  !(await get("/notifications?size=50", viewer)).items.some(
    (entry) => entry.clubId === clubId && entry.resourceType === "VOLUNTEER_TIME_CLAIM",
  ),
  "조회 운영자에게 회원의 개인 신청 알림을 보내면 안 됩니다.",
);

// Club scope and feature activation are checked before old UUID replay; OFF does not alter the ledger.
const otherClub = await post("/clubs", {
  name: `봉사시간 타 모임 ${run}`,
  membershipPolicy: "OPEN",
});
const otherPath = `/clubs/${otherClub.clubId}`;

await put(`${otherPath}/features`, { enabledFeatureKeys: ["VOLUNTEER_HOURS"] });
await api("GET", `${otherPath}/more/volunteer-hours/claims/${main.id}`, undefined, owner, 404);
await api(
  "POST",
  `${otherPath}/more/volunteer-hours/claims/${main.id}/events`,
  firstApproval.body,
  owner,
  404,
);
await api(
  "POST",
  `${otherPath}/more/volunteer-hours/claims`,
  claimBody("타 모임 원본 정정 금지", { previousClaimId: main.id }),
  owner,
  404,
);

const otherDraft = await post(
  `${otherPath}/more/volunteer-hours/claims`,
  claimBody("다른 모임의 독립 UUID"),
);
const otherBody = {
  ...eventBody("SUBMIT", 0, null, null),
  operationKey: firstSubmit.body.operationKey,
};

assert.equal(
  (await post(`${otherPath}/more/volunteer-hours/claims/${otherDraft.id}/events`, otherBody))
    .toStatusCode,
  "SUBMITTED",
);
assert.equal((await get(`${otherPath}/admin/more/volunteer-hours`)).approvedMinutes, 0);

const beforeOff = withoutClock(await detail(main.id, alice));

await put(`${path}/features`, { enabledFeatureKeys: [] });

for (const target of [memberPath, adminPath, claimPath(main.id), claimPath(main.id, true)]) {
  await api("GET", target, undefined, owner, 403);
}

await api("POST", eventPath(main.id), firstApproval.body, owner, 403);
await api("POST", eventPath(main.id), revoked.body, alice, 403);
await api("POST", `${memberPath}/claims`, initial, alice, 403);
await api(
  "PUT",
  claimPath(history.id),
  claimBody("OFF 후 초안 변경", { expectedVersion: historyVersion }),
  bob,
  403,
);
await put(`${path}/features`, { enabledFeatureKeys: ["VOLUNTEER_HOURS"] });

assert.deepEqual(withoutClock(await detail(main.id, alice)), beforeOff);
assert.equal((await get(adminPath)).approvedMinutes, ledgerTotal);

replay(await post(eventPath(main.id), revoked.body, alice), revoked.event);
console.log(
  JSON.stringify(
    {
      result: "PASS",
      requests,
      clubId,
      claimId: main.id,
      correctedClaimId: corrected.id,
      agedClaimId: aged.id,
      recognizedMinutes: ledgerTotal,
      claimCount: tracked.length,
      owner,
      alice,
      bob,
      carol,
      viewer,
      manager,
      approvalRace: raceAttempts.map((entry) => entry.status),
      operationRace: collisionAttempts.map((entry) => entry.status),
    },
    null,
    2,
  ),
);
