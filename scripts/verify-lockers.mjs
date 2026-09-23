/** Mutates only journeyServer's marked, disposable H2; never accepts another host or database. */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

const base = "http://127.0.0.1:30280/api/semo/v1";
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(fixture.status, 200);
assert.equal((await fixture.json()).fixture, "semo-disposable-h2");

const run = Date.now(),
  owner = "semo-journey-owner";
const alice = `lockers-alice-${run}`,
  bob = `lockers-bob-${run}`,
  carol = `lockers-carol-${run}`;
const viewer = `lockers-viewer-${run}`,
  manager = `lockers-manager-${run}`,
  stranger = `lockers-stranger-${run}`;
const users = [alice, bob, carol, viewer, manager],
  privateNote = `사물함 개인 신청 사유 ${run}`;
let requests = 0;

function noPrivate(value) {
  assert.ok(
    !JSON.stringify(value).includes(privateNote),
    "공개 요약·오류·알림에 개인 신청 사유가 노출되면 안 됩니다.",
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
  if (
    method === "GET" &&
    /\/more\/lockers(?:\/(?:allocations|resources)\/\d+)?(?:\?|$)/.test(path) &&
    response.status !== 401
  ) {
    assert.match(
      response.headers.get("cache-control") ?? "",
      /(?:^|,)\s*no-store\b/i,
      "사물함 신청·배정 응답은 HTTP 캐시에 저장하지 않아야 합니다.",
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
    "재시도는 원본 불변 이벤트를 반환하고 점유를 다시 변경하지 않아야 합니다.",
  );

const withoutClock = ({ serverNow, ...value }) => value;

for (const user of [owner, ...users, stranger]) {
  await post("/profile/initialize", undefined, user);
}

const clubId = (await post("/clubs", { name: `사물함 운영 검증 ${run}`, membershipPolicy: "OPEN" }))
  .clubId;
const path = `/clubs/${clubId}`,
  memberPath = `${path}/more/lockers`,
  adminPath = `${path}/admin/more/lockers`;

for (const user of users) {
  await post(`${path}/join-requests`, {}, user);
}

await api("GET", memberPath, undefined, owner, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["LOCKER_ALLOCATION"] });

const roles = {};

for (const accessLevel of ["VIEWER", "MANAGER"]) {
  roles[accessLevel] = (
    await post(`${path}/admin/more/roles`, {
      displayName: `사물함 ${accessLevel}`,
      positionCode: `LOCKERS_${accessLevel}`,
      iconName: "door_sliding",
      colorHex: "#0053dd",
      featureGrants: [
        {
          featureKey: "LOCKER_ALLOCATION",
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
  feature = features.find((entry) => entry.featureKey === "LOCKER_ALLOCATION");

assert.deepEqual(
  features.filter((entry) => entry.enabled && !entry.mandatory).map((entry) => entry.featureKey),
  ["LOCKER_ALLOCATION"],
);
assert.deepEqual(
  [feature.userPath, feature.adminPath],
  [`/clubs/${clubId}/more/lockers`, `/clubs/${clubId}/admin/more/lockers`],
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
    empty.resources,
    empty.allocations,
    empty.currentAllocation,
    empty.canRequest,
    empty.pendingCount,
    empty.overdueCount,
  ],
  [[], [], null, true, 0, 0],
);
assert.match(empty.serverNow, /^\d{4}-\d{2}-\d{2}T\d{2}:\d{2}(?::00)?$/);

// Treat the server's KST wall-clock date as a coordinate; do not use the device's local date.
const dayZero = Date.parse(`${empty.serverNow.slice(0, 10)}T00:00:00Z`);

const date = (days) => new Date(dayZero + days * 86400000).toISOString().slice(0, 10);

const allocationPath = (id, admin = false) => `${admin ? adminPath : memberPath}/allocations/${id}`;

const eventPath = (id, admin = false) => `${allocationPath(id, admin)}/events`;

const detail = (id, user = owner, admin = false) => get(allocationPath(id, admin), user);

const resourceDetail = (id, user = owner, page = 0) =>
  get(`${adminPath}/resources/${id}?eventPage=${page}`, user);

const resource = async (id) => (await resourceDetail(id)).resource;

const resourceBody = (resourceLabel, changes = {}) => ({
  resourceLabel,
  location: "동아리실",
  description: "개인용 사물함",
  pickupInstructions: "운영 시간에 담당자에게 열쇠를 받고, 반납 시 물품을 모두 비워주세요.",
  active: true,
  expectedVersion: null,
  ...changes,
});

const saveResource = async (row, changes = {}, user = owner) =>
  put(
    `${adminPath}/resources/${row.id}`,
    resourceBody(row.resourceLabel, {
      location: row.location,
      description: row.description,
      pickupInstructions: row.pickupInstructions,
      active: row.active,
      expectedVersion: row.version,
      ...changes,
    }),
    user,
  );

const requestBody = (note = privateNote) => ({ operationKey: randomUUID(), note });

async function request(user, note = privateNote) {
  const body = requestBody(note);

  return { body, event: await post(`${memberPath}/allocations`, body, user) };
}

const sourceFor = (row, action) =>
  ["OFFER", "CANCEL_REQUEST", "REJECT_REQUEST"].includes(action)
    ? row.requestEventId
    : ["ACCEPT", "DECLINE", "CANCEL_OFFER", "EXPIRE_OFFER"].includes(action)
      ? row.latestOfferEventId
      : ["APPROVE_RENEWAL", "REJECT_RENEWAL"].includes(action)
        ? row.latestRenewalRequestEventId
        : action === "CONFIRM_EMPTY"
          ? row.latestReturnRequestEventId
          : action === "REQUEST_RETURN" && row.statusCode === "RENEWAL_PENDING"
            ? row.latestRenewalRequestEventId
            : row.latestTermEventId;

const eventBody = (row, actionCode, changes = {}) => ({
  operationKey: randomUUID(),
  actionCode,
  expectedVersion: row.version,
  sourceEventId: sourceFor(row, actionCode),
  resourceId: null,
  expectedResourceVersion: null,
  proposedEndsOn: null,
  requestedEndsOn: null,
  note: `${actionCode} 처리 내용을 확인했습니다.`,
  ...changes,
});

async function perform(id, action, user = owner, changes = {}, admin = false) {
  const current = (await detail(id)).allocation,
    body = eventBody(current, action, changes);

  return { body, event: await post(eventPath(id, admin), body, user) };
}

async function reject(id, action, user = owner, changes = {}, expected = 409, admin = false) {
  const current = (await detail(id)).allocation;

  return api("POST", eventPath(id, admin), eventBody(current, action, changes), user, expected);
}

async function offer(id, resourceId, user = owner) {
  const current = await resource(resourceId);

  return perform(id, "OFFER", user, {
    resourceId,
    expectedResourceVersion: current.version,
    proposedEndsOn: date(30),
  });
}

async function phase(id, value) {
  const response = await fetch(
    `${base}/__journey-fixture/lockers/${id}/phase?clubId=${clubId}&phase=${value}`,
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

async function allAllocations(user = owner, admin = true, query = "") {
  const rows = [];
  let page = 0,
    more;

  do {
    const result = await get(
      `${admin ? adminPath : memberPath}?status=ALL&allocationPage=${page++}&query=${encodeURIComponent(query)}`,
      user,
    );

    rows.push(...result.allocations);
    more = result.hasMoreAllocations;

    assert.ok(page < 100);
  } while (more);

  assert.equal(new Set(rows.map((entry) => entry.id)).size, rows.length);

  return rows;
}

async function allEvents(id, user = owner) {
  const rows = [];
  let page = 0,
    more;

  do {
    const result = await get(`${allocationPath(id)}?eventPage=${page++}`, user);

    rows.push(...result.events);
    more = result.hasMoreEvents;

    assert.ok(page < 100);
  } while (more);

  assert.equal(new Set(rows.map((entry) => entry.id)).size, rows.length);

  return rows;
}

// Strict resource inputs, unique names, metadata history and denied operator writes.
for (const query of [
  "resourcePage=-1",
  "allocationPage=10001",
  "status=INVALID",
  "allocationId=0",
  "allocationId=-1",
  `query=${"x".repeat(101)}`,
]) {
  await api("GET", `${memberPath}?${query}`, undefined, alice, 400);
}

for (const changes of [
  { resourceLabel: " " },
  { resourceLabel: "x".repeat(81) },
  { pickupInstructions: " " },
  { location: "x".repeat(201) },
  { description: "x".repeat(2001) },
  { active: null },
  { active: "true" },
  { active: 1 },
  { expectedVersion: 0 },
  { expectedVersion: "0" },
  { expectedVersion: 0.5 },
]) {
  await api("POST", `${adminPath}/resources`, resourceBody("잘못된 품목", changes), owner, 400);
}

await api("POST", `${adminPath}/resources`, resourceBody("일반 회원 생성 금지"), alice, 403);
await api("POST", `${adminPath}/resources`, resourceBody("조회자 생성 금지"), viewer, 403);

let firstResource = await post(`${adminPath}/resources`, resourceBody(`Main-${run}`));
const secondResource = await post(`${adminPath}/resources`, resourceBody(`Second-${run}`));
const thirdResource = await post(
  `${adminPath}/resources`,
  resourceBody(`Third-${run}`, { active: false }),
);

assert.deepEqual([firstResource.version, firstResource.occupancyStatus], [0, "AVAILABLE"]);

await api("POST", `${adminPath}/resources`, resourceBody(`  main-${run}  `), owner, 409);
firstResource = await saveResource(firstResource, { description: "처음 수정한 사물함 설명" });
await api(
  "PUT",
  `${adminPath}/resources/${firstResource.id}`,
  resourceBody(firstResource.resourceLabel, { expectedVersion: 0 }),
  owner,
  409,
);

for (const expectedVersion of [null, -1, 1.5, "1"]) {
  await api(
    "PUT",
    `${adminPath}/resources/${firstResource.id}`,
    resourceBody(firstResource.resourceLabel, { expectedVersion }),
    owner,
    400,
  );
}

const metadata = await resourceDetail(firstResource.id, viewer);

assert.deepEqual(
  metadata.events.map((entry) => entry.actionCode),
  ["UPDATE_RESOURCE", "CREATE_RESOURCE"],
);
assert.ok(
  metadata.events.every((entry) => entry.allocationId === null && entry.sourceEventId === null),
);
assert.deepEqual(
  metadata.events.map((entry) => entry.description),
  ["처음 수정한 사물함 설명", "개인용 사물함"],
);

await api("GET", `${adminPath}/resources/${firstResource.id}`, undefined, alice, 403);

const publicResources = (await get(memberPath, alice)).resources;

assert.equal(publicResources.length, 2);
assert.ok(publicResources.every((entry) => entry.allowedActions.length === 0));

for (const row of publicResources) {
  for (const privateKey of [
    "clubProfileId",
    "memberName",
    "requestNote",
    "endsOn",
    "allocationId",
  ]) {
    assert.ok(!(privateKey in row));
  }
}

// One live request includes WAITING. Inactive FIFO heads are explicitly rejected, never skipped.
const aliceBodies = [requestBody(), requestBody()];
const requestRace = await Promise.all(
  aliceBodies.map((body) => api("POST", `${memberPath}/allocations`, body, alice, null)),
);

assert.deepEqual(requestRace.map((entry) => entry.status).sort(), [200, 409]);

const aliceInitial = {
  body: aliceBodies[requestRace.findIndex((entry) => entry.status === 200)],
  event: requestRace.find((entry) => entry.status === 200).data,
};
const bobInitial = await request(bob),
  carolInitial = await request(carol);
const aliceId = aliceInitial.event.allocationId,
  bobId = bobInitial.event.allocationId,
  carolId = carolInitial.event.allocationId;

assert.deepEqual(
  [aliceInitial.event.actionCode, aliceInitial.event.toStatusCode, aliceInitial.event.version],
  ["REQUEST", "WAITING", 0],
);

replay(await post(`${memberPath}/allocations`, aliceInitial.body, alice), aliceInitial.event);
await api("POST", `${memberPath}/allocations`, aliceInitial.body, bob, 409);
await api(
  "POST",
  `${memberPath}/allocations`,
  { ...aliceInitial.body, note: "다른 신청" },
  alice,
  409,
);

const fifo = await get(`${adminPath}?status=WAITING`);

assert.deepEqual(
  fifo.allocations.map((entry) => [entry.id, entry.queuePosition]),
  [
    [aliceId, 1],
    [bobId, 2],
    [carolId, 3],
  ],
);

await reject(bobId, "OFFER", owner, {
  resourceId: firstResource.id,
  expectedResourceVersion: firstResource.version,
  proposedEndsOn: date(30),
});
await setStatus(alice, "DORMANT");
await api("GET", memberPath, undefined, alice, 404);
await reject(aliceId, "OFFER", owner, {
  resourceId: firstResource.id,
  expectedResourceVersion: firstResource.version,
  proposedEndsOn: date(30),
});
await reject(bobId, "OFFER", owner, {
  resourceId: firstResource.id,
  expectedResourceVersion: firstResource.version,
  proposedEndsOn: date(30),
});
await perform(aliceId, "REJECT_REQUEST", manager);
await setStatus(alice, "ACTIVE");

const aliceAgain = await request(alice),
  aliceAgainId = aliceAgain.event.allocationId;

assert.equal((await detail(aliceAgainId, alice)).allocation.queuePosition, 3);
assert.equal(
  (await get(memberPath)).allocations.length,
  0,
  "운영자라도 사용자 목록은 본인 기록만 반환합니다.",
);

await api("GET", allocationPath(bobId), undefined, alice, 404);
await api("GET", `${memberPath}?allocationId=${bobId}`, undefined, alice, 404);
await api("GET", `${memberPath}?allocationId=${bobId}`, undefined, owner, 404);

assert.equal((await detail(bobId, viewer)).allocation.id, bobId);
assert.equal((await detail(bobId, bob)).waitingCount, 0);

await reject(
  bobId,
  "OFFER",
  viewer,
  {
    resourceId: firstResource.id,
    expectedResourceVersion: firstResource.version,
    proposedEndsOn: date(30),
  },
  403,
);

for (const changes of [
  { operationKey: "wrong" },
  { actionCode: "REQUEST" },
  { note: " " },
  { expectedVersion: null },
  { expectedVersion: "0" },
  { sourceEventId: 0 },
  { sourceEventId: "1" },
  { resourceId: 0 },
  { resourceId: "1" },
  { expectedResourceVersion: 1.5 },
  { requestedEndsOn: date(40) },
  { proposedEndsOn: "2026-02-30" },
  { proposedEndsOn: "2026-9-30" },
  { proposedEndsOn: date(3) },
  { proposedEndsOn: date(367) },
]) {
  const body = eventBody((await detail(bobId)).allocation, "OFFER", {
    resourceId: firstResource.id,
    expectedResourceVersion: firstResource.version,
    proposedEndsOn: date(30),
    ...changes,
  });

  await api("POST", eventPath(bobId), body, owner, 400);
}

await reject(bobId, "OFFER", owner, {
  resourceId: thirdResource.id,
  expectedResourceVersion: thirdResource.version,
  proposedEndsOn: date(30),
});

const bobOffer = await offer(bobId, firstResource.id, manager);
const offerReplay = await Promise.all(
  [0, 1].map(() => api("POST", eventPath(bobId), bobOffer.body, manager, null)),
);

assert.deepEqual(
  offerReplay.map((entry) => entry.status),
  [200, 200],
);

offerReplay.forEach((entry) => replay(entry.data, bobOffer.event));

assert.deepEqual(
  [(await resource(firstResource.id)).occupancyStatus, (await resource(firstResource.id)).version],
  ["RESERVED", firstResource.version + 1],
);

await api(
  "PUT",
  `${adminPath}/resources/${firstResource.id}`,
  resourceBody(firstResource.resourceLabel, {
    expectedVersion: firstResource.version + 1,
    active: false,
  }),
  owner,
  409,
);
await reject(bobId, "ACCEPT", owner, {}, 403);
await reject(bobId, "ACCEPT", bob, { resourceId: firstResource.id }, 400);
await phase(bobId, "OFFER_DUE");

const bobAccept = await perform(bobId, "ACCEPT", bob);

assert.deepEqual(
  [bobAccept.event.toStatusCode, bobAccept.event.afterEndsOn],
  ["ASSIGNED", date(30)],
);
assert.equal((await resource(firstResource.id)).occupancyStatus, "OCCUPIED");

// Renewal reserves the old locker. Queue fairness is checked again at approval, with immutable sources.
const renewal = await perform(bobId, "REQUEST_RENEWAL", bob, { requestedEndsOn: date(60) });
const occupiedVersion = (await resource(firstResource.id)).version;

await reject(bobId, "APPROVE_RENEWAL", owner);

assert.ok(!(await detail(bobId)).allocation.allowedActions.includes("APPROVE_RENEWAL"));

const carolOffer = await offer(carolId, secondResource.id);

await reject(bobId, "APPROVE_RENEWAL", owner);
await perform(aliceAgainId, "CANCEL_REQUEST", alice);

const renewalApproval = await perform(bobId, "APPROVE_RENEWAL", manager);

assert.deepEqual(
  [renewalApproval.event.beforeEndsOn, renewalApproval.event.afterEndsOn],
  [date(30), date(60)],
);
assert.equal(
  (await resource(firstResource.id)).version,
  occupiedVersion,
  "갱신으로 물리 점유 버전을 올리지 않습니다.",
);

const originalAssignedAt = (await detail(bobId)).allocation.assignedAt;

replay(await post(eventPath(bobId), bobAccept.body, bob), bobAccept.event);
replay(await post(eventPath(bobId), renewal.body, bob), renewal.event);

const renewalTwo = await perform(bobId, "REQUEST_RENEWAL", bob, { requestedEndsOn: date(90) });

await perform(bobId, "REJECT_RENEWAL", manager);

const renewalThree = await perform(bobId, "REQUEST_RENEWAL", bob, { requestedEndsOn: date(100) });

await reject(bobId, "APPROVE_RENEWAL", owner, { sourceEventId: renewalTwo.event.id });
await reject(bobId, "APPROVE_RENEWAL", owner, { sourceEventId: carolOffer.event.id }, 404);

assert.equal((await detail(bobId)).allocation.assignedAt, originalAssignedAt);

const returned = await perform(bobId, "REQUEST_RETURN", bob);

assert.deepEqual(
  [
    returned.event.fromStatusCode,
    returned.event.beforeRequestedEndsOn,
    returned.event.afterRequestedEndsOn,
    returned.event.sourceEventId,
  ],
  ["RENEWAL_PENDING", date(100), null, renewalThree.event.id],
);

await reject(bobId, "CONFIRM_EMPTY", bob, {}, 403);
await reject(bobId, "CONFIRM_EMPTY", owner, { sourceEventId: renewalThree.event.id });
await phase(bobId, "TERM_EXPIRED");

assert.equal((await resource(firstResource.id)).occupancyStatus, "OCCUPIED");
assert.equal((await detail(bobId, bob)).allocation.assignmentOverdue, true);
assert.deepEqual(
  [(await get(memberPath, bob)).pendingCount, (await get(memberPath, bob)).overdueCount],
  [0, 0],
);

const closed = await perform(bobId, "CONFIRM_EMPTY", manager, {
  note: "내용물이 없고 열쇠가 반납되었음을 현장에서 확인했습니다.",
});

assert.equal(closed.event.toStatusCode, "CLOSED");
assert.equal((await resource(firstResource.id)).occupancyStatus, "AVAILABLE");

replay(await post(eventPath(bobId), closed.body, manager), closed.event);
replay(await post(`${memberPath}/allocations`, bobInitial.body, bob), bobInitial.event);

const bobAgain = await request(bob);

replay(await post(`${memberPath}/allocations`, bobInitial.body, bob), bobInitial.event);

assert.equal((await get(memberPath, bob)).currentAllocation.id, bobAgain.event.allocationId);

await perform(bobAgain.event.allocationId, "CANCEL_REQUEST", bob);

// An expired offer still reserves its locker and blocks another request until explicit expiry.
await phase(carolId, "OFFER_EXPIRED");

assert.deepEqual(
  [
    (await resource(secondResource.id)).occupancyStatus,
    (await detail(carolId, carol)).allocation.offerExpired,
  ],
  ["RESERVED", true],
);

await reject(carolId, "ACCEPT", carol);
await reject(carolId, "DECLINE", carol);
await reject(carolId, "CANCEL_OFFER", owner);
await api("POST", `${memberPath}/allocations`, requestBody(), carol, 409);
await api(
  "PUT",
  `${adminPath}/resources/${secondResource.id}`,
  resourceBody(secondResource.resourceLabel, {
    expectedVersion: (await resource(secondResource.id)).version,
  }),
  owner,
  409,
);

const expired = await perform(carolId, "EXPIRE_OFFER", manager);

assert.deepEqual(
  [expired.event.toStatusCode, (await resource(secondResource.id)).occupancyStatus],
  ["OFFER_EXPIRED", "AVAILABLE"],
);

replay(await post(eventPath(carolId), expired.body, manager), expired.event);
replay(await post(eventPath(carolId), carolOffer.body), carolOffer.event);
await reject(carolId, "ACCEPT", carol);

// Resource snapshots cannot survive reserve/release ABA, and racing offers never double-book.
const aba = await request(alice),
  abaId = aba.event.allocationId;

await reject(abaId, "OFFER", owner, {
  resourceId: firstResource.id,
  expectedResourceVersion: firstResource.version,
  proposedEndsOn: date(30),
});

const abaBefore = withoutClock(await detail(abaId));
const candidates = await Promise.all([firstResource.id, secondResource.id].map(resource));
const abaRow = (await detail(abaId)).allocation;
const sameMemberBodies = candidates.map((entry) =>
  eventBody(abaRow, "OFFER", {
    resourceId: entry.id,
    expectedResourceVersion: entry.version,
    proposedEndsOn: date(30),
  }),
);
const sameMemberRace = await Promise.all(
  sameMemberBodies.map((body) => api("POST", eventPath(abaId), body, owner, null)),
);

assert.deepEqual(sameMemberRace.map((entry) => entry.status).sort(), [200, 409]);

const winnerIndex = sameMemberRace.findIndex((entry) => entry.status === 200);

assert.equal(
  (await resource(candidates[1 - winnerIndex].id)).version,
  candidates[1 - winnerIndex].version,
  "실패한 제안은 다른 사물함 버전을 변경하지 않아야 합니다.",
);
assert.equal((await detail(abaId)).events.length, abaBefore.events.length + 1);

await perform(abaId, "DECLINE", alice);

const bobRaceRequest = await request(bob),
  carolRaceRequest = await request(carol);
const free = await resource(firstResource.id);
const sameResourceBodies = await Promise.all(
  [bobRaceRequest, carolRaceRequest].map(async ({ event }) =>
    eventBody((await detail(event.allocationId)).allocation, "OFFER", {
      resourceId: free.id,
      expectedResourceVersion: free.version,
      proposedEndsOn: date(30),
    }),
  ),
);
const sameResourceRace = await Promise.all(
  [bobRaceRequest, carolRaceRequest].map(({ event }, index) =>
    api("POST", eventPath(event.allocationId), sameResourceBodies[index], owner, null),
  ),
);

assert.deepEqual(
  sameResourceRace.map((entry) => entry.status),
  [200, 409],
  "선두 신청만 동일 사물함을 확보해야 합니다.",
);
assert.deepEqual(
  [
    (await detail(carolRaceRequest.event.allocationId)).allocation.version,
    (await detail(carolRaceRequest.event.allocationId)).events.length,
  ],
  [0, 1],
);

await perform(bobRaceRequest.event.allocationId, "DECLINE", bob);
await perform(carolRaceRequest.event.allocationId, "CANCEL_REQUEST", carol);

const collisionKey = randomUUID(),
  collisionBody = { operationKey: collisionKey, note: "여러 회원의 같은 작업 번호 동시 요청" };
const operationRace = await Promise.all(
  [alice, bob].map((user) => api("POST", `${memberPath}/allocations`, collisionBody, user, null)),
);

assert.deepEqual(operationRace.map((entry) => entry.status).sort(), [200, 409]);

for (const [index, user] of [alice, bob].entries()) {
  const current = await get(memberPath, user);

  if (operationRace[index].status === 200) {
    assert.equal(current.currentAllocation.id, operationRace[index].data.allocationId);

    await perform(current.currentAllocation.id, "CANCEL_REQUEST", user);
  } else {
    assert.equal(
      current.currentAllocation,
      null,
      "UUID 충돌은 대기 신청과 원장을 함께 롤백해야 합니다.",
    );
  }
}

// Inactive members cannot act; current operators can end every outstanding physical state.
const inactiveTerm = await request(carol),
  inactiveTermId = inactiveTerm.event.allocationId;

await offer(inactiveTermId, firstResource.id);
await perform(inactiveTermId, "ACCEPT", carol);
await phase(inactiveTermId, "TERM_EXPIRED");

assert.deepEqual(
  [
    (await resource(firstResource.id)).occupancyStatus,
    (await get(memberPath, carol)).pendingCount,
    (await get(memberPath, carol)).overdueCount,
  ],
  ["OCCUPIED", 1, 1],
);

await perform(inactiveTermId, "REQUEST_RENEWAL", carol, { requestedEndsOn: date(30) });

assert.equal((await resource(firstResource.id)).occupancyStatus, "OCCUPIED");

await setStatus(carol, "DORMANT");
await api("GET", allocationPath(inactiveTermId), undefined, carol, 404);
await reject(inactiveTermId, "APPROVE_RENEWAL", manager);
await perform(inactiveTermId, "REJECT_RENEWAL", manager);
await perform(inactiveTermId, "REQUEST_RETURN", manager);
await perform(inactiveTermId, "CONFIRM_EMPTY", manager);
await setStatus(carol, "ACTIVE");

const inactiveOffer = await request(alice);

await offer(inactiveOffer.event.allocationId, secondResource.id);
await setStatus(alice, "DORMANT");
await perform(inactiveOffer.event.allocationId, "CANCEL_OFFER", manager);
await setStatus(alice, "ACTIVE");

const inactiveExpired = await request(bob);

await offer(inactiveExpired.event.allocationId, secondResource.id);
await phase(inactiveExpired.event.allocationId, "OFFER_EXPIRED");
await setStatus(bob, "DORMANT");
await perform(inactiveExpired.event.allocationId, "EXPIRE_OFFER", manager);
await setStatus(bob, "ACTIVE");

// Mutable operator authority is checked before a past UUID can return its private response.
await setPositions(manager, [roles.VIEWER.clubPositionId]);

assert.equal((await detail(bobId, manager)).canManage, false);

await api("POST", eventPath(bobId), bobOffer.body, manager, 403);
await api("POST", eventPath(bobId, true), bobOffer.body, manager, 403);
await setPositions(manager, []);
await api("GET", allocationPath(bobId), undefined, manager, 404);
await api("GET", adminPath, undefined, manager, 403);
await api("GET", `${adminPath}/resources/${firstResource.id}`, undefined, manager, 403);
await api("POST", eventPath(bobId), bobOffer.body, manager, 404);
await api("POST", eventPath(bobId, true), bobOffer.body, manager, 403);

assert.deepEqual(
  [(await get(memberPath, manager)).canViewAdmin, (await get(memberPath, manager)).canManage],
  [false, false],
);

await setPositions(manager, [roles.MANAGER.clubPositionId]);
replay(await post(eventPath(bobId), bobOffer.body, manager), bobOffer.event);

// More than 30 resources remain selectable; metadata history retains the original fields.
const resourcePrefix = `페이지 사물함 ${run}`,
  pageResources = [];

for (let index = 0; index < 31; index++) {
  pageResources.push(
    await post(`${adminPath}/resources`, resourceBody(`${resourcePrefix} ${index}`)),
  );
}

for (const [target, user] of [
  [memberPath, alice],
  [adminPath, owner],
]) {
  const first = await get(
    `${target}?query=${encodeURIComponent(resourcePrefix)}&resourcePage=0`,
    user,
  );
  const second = await get(
    `${target}?query=${encodeURIComponent(resourcePrefix)}&resourcePage=1`,
    user,
  );

  assert.deepEqual(
    [
      first.resources.length,
      first.hasMoreResources,
      second.resources.length,
      second.hasMoreResources,
    ],
    [30, true, 1, false],
  );
  assert.deepEqual(
    [...first.resources, ...second.resources].map((entry) => entry.id),
    pageResources.map((entry) => entry.id),
  );
}

let historyResource = pageResources[0];

for (let index = 0; index < 31; index++) {
  historyResource = await saveResource(historyResource, {
    description: `사물함 메타데이터 수정 ${index}`,
  });
}

const firstHistory = await resourceDetail(historyResource.id),
  nextHistory = await resourceDetail(historyResource.id, owner, 1);

assert.deepEqual(
  [
    firstHistory.events.length,
    firstHistory.hasMoreEvents,
    nextHistory.events.length,
    nextHistory.hasMoreEvents,
  ],
  [30, true, 2, false],
);
assert.equal(nextHistory.events.at(-1).description, "개인용 사물함");
assert.equal(firstHistory.events[0].version, 31);

for (const target of [allocationPath(bobId), `${adminPath}/resources/${firstResource.id}`]) {
  for (const query of ["eventPage=-1", "eventPage=10001"]) {
    await api("GET", `${target}?${query}`, undefined, owner, 400);
  }
}

// Independent resource/allocation pages cannot hide the viewer's current request or change its owner.
const ownerRequest = await request(owner, "페이지 밖 운영자의 본인 대기"),
  ownerId = ownerRequest.event.allocationId;
const feedPrefix = `신청 이력 페이지 ${run}`,
  feed = [];

for (let index = 0; index < 31; index++) {
  const row = await request(bob, `${feedPrefix} ${index}`);

  feed.push(row.event.allocationId);
  await perform(row.event.allocationId, "CANCEL_REQUEST", bob);
}

const bobCurrent = await request(bob, `${feedPrefix} 현재 신청`);

feed.push(bobCurrent.event.allocationId);

for (const [target, user] of [
  [memberPath, bob],
  [adminPath, owner],
]) {
  const query = `status=ALL&query=${encodeURIComponent(feedPrefix)}`;
  const first = await get(`${target}?${query}&allocationPage=0`, user),
    second = await get(`${target}?${query}&allocationPage=1`, user);

  assert.deepEqual(
    [
      first.allocations.length,
      first.hasMoreAllocations,
      second.allocations.length,
      second.hasMoreAllocations,
    ],
    [30, true, 2, false],
  );
  assert.deepEqual(
    [...first.allocations, ...second.allocations].map((entry) => entry.id),
    feed.toReversed(),
  );
  assert.equal(first.currentAllocation.id, user === bob ? bobCurrent.event.allocationId : ownerId);
}

const hiddenOwn = await get(
  `${adminPath}?status=CLOSED&query=없는검색&allocationPage=10000&resourcePage=10000`,
);

assert.deepEqual(
  [
    hiddenOwn.allocations.length,
    hiddenOwn.resources.length,
    hiddenOwn.currentAllocation.id,
    hiddenOwn.canRequest,
  ],
  [0, 0, ownerId, false],
);

const selected = await get(
  `${adminPath}?allocationId=${bobId}&status=WAITING&query=없는검색&allocationPage=10000`,
);

assert.deepEqual(
  [selected.allocations.map((entry) => entry.id), selected.currentAllocation.id],
  [[bobId], ownerId],
);

const ownSelected = await get(
  `${memberPath}?allocationId=${bobId}&status=WAITING&query=없는검색&allocationPage=10000`,
  bob,
);

assert.deepEqual(
  [ownSelected.allocations.map((entry) => entry.id), ownSelected.currentAllocation.id],
  [[bobId], bobCurrent.event.allocationId],
);

const offPageOffer = await offer(ownerId, pageResources[30].id);

assert.equal(
  offPageOffer.event.resourceId,
  pageResources[30].id,
  "두 번째 자원 페이지의 사물함도 배정할 수 있어야 합니다.",
);

await perform(ownerId, "ACCEPT", owner);
await perform(bobCurrent.event.allocationId, "CANCEL_REQUEST", bob);

// One allocation's event pages preserve every renewal request/review, including an old term source.
for (let index = 0; index < 16; index++) {
  await perform(ownerId, "REQUEST_RENEWAL", owner, { requestedEndsOn: date(60 + index) });
  await perform(ownerId, "REJECT_RENEWAL", owner);
}

const history = await detail(ownerId),
  historyPage = await get(`${allocationPath(ownerId)}?eventPage=1`);

assert.deepEqual(
  [
    history.events.length,
    history.hasMoreEvents,
    historyPage.events.length,
    historyPage.hasMoreEvents,
  ],
  [30, true, 5, false],
);
assert.equal((await allEvents(ownerId)).length, 35);
assert.equal(
  (await detail(ownerId)).allocation.latestTermEventId,
  historyPage.events.find((entry) => entry.actionCode === "ACCEPT").id,
);

// Every aggregate is computed from all scoped records, independently of search or pagination.
const waitingAlice = await request(alice),
  waitingCarol = await request(carol);

await phase(ownerId, "TERM_EXPIRED");

const rows = await allAllocations();

for (const user of [owner, ...users]) {
  const home = await get(memberPath, user),
    own = rows.filter((entry) => entry.clubProfileId === profileId(user));

  assert.ok(home.allocations.every((entry) => entry.clubProfileId === profileId(user)));

  const now = home.serverNow,
    today = now.slice(0, 10);

  const pending = (row) =>
    (row.statusCode === "OFFERED" && row.offerDueAt >= now) ||
    (row.statusCode === "ASSIGNED" && row.endsOn < today);

  const overdue = (row) => row.statusCode === "ASSIGNED" && row.endsOn < today;

  assert.deepEqual(
    [home.pendingCount, home.overdueCount],
    [own.filter(pending).length, own.filter(overdue).length],
  );

  const hidden = await get(`${memberPath}?status=CLOSED&query=없는검색&allocationPage=10000`, user);

  assert.deepEqual(
    [hidden.pendingCount, hidden.overdueCount, hidden.currentAllocation?.id ?? null],
    [home.pendingCount, home.overdueCount, home.currentAllocation?.id ?? null],
  );

  const summary = await get(`${path}/more/summary`, user);

  noPrivate(summary);

  const item = summary.featureStatuses.find((entry) => entry.featureKey === "LOCKER_ALLOCATION");

  assert.ok(item);
  assert.deepEqual(
    [item.userPendingCount, item.userOverdueCount],
    [home.pendingCount, home.overdueCount],
  );

  if (home.canViewAdmin) {
    const admin = await get(adminPath, user);
    const adminPending = rows.filter(
      (row) =>
        ["WAITING", "RENEWAL_PENDING", "RETURN_PENDING"].includes(row.statusCode) ||
        (row.statusCode === "OFFERED" && row.offerDueAt < now) ||
        overdue(row),
    );
    const adminOverdue = rows.filter(
      (row) =>
        (row.statusCode === "OFFERED" && row.offerDueAt < now) ||
        (["ASSIGNED", "RENEWAL_PENDING", "RETURN_PENDING"].includes(row.statusCode) &&
          row.endsOn < today),
    );

    assert.deepEqual(
      [admin.pendingCount, admin.overdueCount, item.adminPendingCount, item.adminOverdueCount],
      [adminPending.length, adminOverdue.length, adminPending.length, adminOverdue.length],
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
      entry.resourceId === waitingAlice.event.allocationId &&
      entry.targetPath ===
        `/clubs/${clubId}/more/lockers?status=ALL&allocationId=${waitingAlice.event.allocationId}`,
  ),
);
assert.ok(
  !(await get("/notifications?size=50", viewer)).items.some(
    (entry) =>
      entry.clubId === clubId && entry.targetPath?.startsWith(`/clubs/${clubId}/more/lockers?`),
  ),
  "조회 운영자에게 타인의 개인 사물함 변경 알림을 보내지 않습니다.",
);

// Club/feature boundaries precede replay; OFF preserves original events, resources and occupancy.
const otherClubId = (
  await post("/clubs", { name: `사물함 타 모임 ${run}`, membershipPolicy: "OPEN" })
).clubId;
const otherPath = `/clubs/${otherClubId}`,
  otherMember = `${otherPath}/more/lockers`,
  otherAdmin = `${otherPath}/admin/more/lockers`;

await put(`${otherPath}/features`, { enabledFeatureKeys: ["LOCKER_ALLOCATION"] });

const otherResource = await post(
  `${otherAdmin}/resources`,
  resourceBody(firstResource.resourceLabel),
);
const otherRequest = await post(`${otherMember}/allocations`, {
  ...requestBody("모임별 독립 작업 번호"),
  operationKey: ownerRequest.body.operationKey,
});
const otherAllocationId = otherRequest.allocationId;

await api("GET", `${otherMember}/allocations/${bobId}`, undefined, owner, 404);
await api("GET", `${otherAdmin}/resources/${firstResource.id}`, undefined, owner, 404);
await api("POST", `${otherMember}/allocations/${bobId}/events`, closed.body, owner, 404);

const otherOfferBody = {
  operationKey: randomUUID(),
  actionCode: "OFFER",
  expectedVersion: 0,
  sourceEventId: otherRequest.id,
  resourceId: firstResource.id,
  expectedResourceVersion: 0,
  proposedEndsOn: date(30),
  requestedEndsOn: null,
  note: "모임 경계 확인",
};

await api(
  "POST",
  `${otherMember}/allocations/${otherAllocationId}/events`,
  otherOfferBody,
  owner,
  404,
);
await api(
  "POST",
  `${otherMember}/allocations/${otherAllocationId}/events`,
  { ...otherOfferBody, resourceId: otherResource.id, sourceEventId: bobInitial.event.id },
  owner,
  404,
);

const beforeOff = withoutClock(await detail(ownerId)),
  beforeResource = withoutClock(await resourceDetail(pageResources[30].id));

await put(`${path}/features`, { enabledFeatureKeys: [] });

for (const target of [
  memberPath,
  adminPath,
  allocationPath(ownerId),
  allocationPath(ownerId, true),
  `${adminPath}/resources/${firstResource.id}`,
]) {
  await api("GET", target, undefined, owner, 403);
}

await api("POST", `${memberPath}/allocations`, ownerRequest.body, owner, 403);
await api("POST", eventPath(bobId), bobOffer.body, manager, 403);
await api("POST", eventPath(bobId), bobAccept.body, bob, 403);
await api("POST", `${adminPath}/resources`, resourceBody("비활성 중 생성 금지"), owner, 403);
await api(
  "PUT",
  `${adminPath}/resources/${firstResource.id}`,
  resourceBody(firstResource.resourceLabel, { expectedVersion: firstResource.version }),
  owner,
  403,
);
await put(`${path}/features`, { enabledFeatureKeys: ["LOCKER_ALLOCATION"] });

assert.deepEqual(withoutClock(await detail(ownerId)), beforeOff);
assert.deepEqual(withoutClock(await resourceDetail(pageResources[30].id)), beforeResource);

replay(await post(eventPath(bobId), bobAccept.body, bob), bobAccept.event);
console.log(
  JSON.stringify(
    {
      result: "PASS",
      requests,
      clubId,
      ownerAllocationId: ownerId,
      closedAllocationId: bobId,
      waitingAllocationIds: [waitingAlice.event.allocationId, waitingCarol.event.allocationId],
      firstResourceId: firstResource.id,
      secondPageResourceId: pageResources[30].id,
      owner,
      alice,
      bob,
      carol,
      viewer,
      manager,
      requestRace: requestRace.map((entry) => entry.status),
      sameMemberRace: sameMemberRace.map((entry) => entry.status),
      sameResourceRace: sameResourceRace.map((entry) => entry.status),
      operationRace: operationRace.map((entry) => entry.status),
    },
    null,
    2,
  ),
);
