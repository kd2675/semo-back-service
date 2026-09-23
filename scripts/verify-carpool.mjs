/** Exercises only journeyServer's disposable H2. No alternate API/database host is accepted. */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

const base = "http://127.0.0.1:30280/api/semo/v1";
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(fixture.status, 200);
assert.equal((await fixture.json()).fixture, "semo-disposable-h2");

const run = Date.now();
const owner = "semo-journey-owner";
const driver = `carpool-driver-${run}`;
const otherDriver = `carpool-other-driver-${run}`;
const alice = `carpool-alice-${run}`;
const bob = `carpool-bob-${run}`;
const viewer = `carpool-viewer-${run}`;
const stranger = `carpool-stranger-${run}`;
const privateText = `비공개 집결 위치 차량 연락 방법 ${run}`;
let requests = 0;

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
  }
  if (path.endsWith("/meeting") && response.status < 400) {
    assert.match(
      response.headers.get("cache-control") ?? "",
      /(?:^|,)\s*no-store\b/i,
      "승인된 상세 집결 정보도 HTTP 캐시에 저장하면 안 됩니다.",
    );
  } else {
    noMeeting(envelope);
  }

  return { status: response.status, data: envelope.data };
}

const get = async (path, user = owner) => (await api("GET", path, undefined, user)).data;

const post = async (path, body, user = owner) => (await api("POST", path, body, user)).data;

const put = async (path, body, user = owner) => (await api("PUT", path, body, user)).data;

const replay = (actual, original) =>
  assert.deepEqual(actual, original, "멱등 재시도는 최초 이벤트를 그대로 반환해야 합니다.");

function noMeeting(value) {
  const json = JSON.stringify(value);

  assert.ok(
    !json.includes('"meetingDetails"') && !json.includes(privateText),
    "공개 DTO·이벤트에 상세 집결 정보가 포함되면 안 됩니다.",
  );
}

const parts = new Intl.DateTimeFormat("en-US", {
  timeZone: "Asia/Seoul",
  year: "numeric",
  month: "2-digit",
  day: "2-digit",
}).formatToParts(new Date());
const today = ["year", "month", "day"]
  .map((part) => parts.find((entry) => entry.type === part).value)
  .join("-");

const dateAfter = (days) => {
  const date = new Date(`${today}T12:00:00Z`);

  date.setUTCDate(date.getUTCDate() + days);

  return date.toISOString().slice(0, 10);
};

for (const user of [owner, driver, otherDriver, alice, bob, viewer, stranger]) {
  await api("POST", "/profile/initialize", undefined, user);
}

const club = await post("/clubs", { name: `카풀 운영 검증 ${run}`, membershipPolicy: "OPEN" });
const clubId = club.clubId;
const path = `/clubs/${clubId}`;
const memberPath = `${path}/more/carpool`;
const adminPath = `${path}/admin/more/carpool`;

for (const user of [driver, otherDriver, alice, bob, viewer]) {
  await post(`${path}/join-requests`, {}, user);
}

await api("GET", memberPath, undefined, owner, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["CARPOOL"] });

const role = (
  await post(`${path}/admin/more/roles`, {
    displayName: "카풀 조회 담당",
    positionCode: "CARPOOL_VIEWER",
    iconName: "directions_car",
    colorHex: "#0053dd",
    featureGrants: [
      {
        featureKey: "CARPOOL",
        accessLevel: "VIEWER",
        policyVersion: 1,
        sensitivePermissionKeys: [],
      },
    ],
  })
).position;
const profiles = new Map();

for (const user of [driver, otherDriver, alice, bob, viewer]) {
  profiles.set(user, (await get(`${path}/profile`, user)).clubProfile);
}

const roster = (await get(`${path}/admin/members`)).members;

const member = (user) =>
  roster.find((row) => row.clubProfileId === profiles.get(user).clubProfileId);

await put(`${path}/admin/members/${member(viewer).clubMemberId}/positions`, {
  clubPositionIds: [role.clubPositionId],
});

const features = await get(`${path}/features`);

assert.deepEqual(
  features
    .filter((feature) => feature.enabled && !feature.mandatory)
    .map((feature) => feature.featureKey),
  ["CARPOOL"],
);

const feature = features.find((row) => row.featureKey === "CARPOOL");

assert.deepEqual(
  [feature.userPath, feature.adminPath],
  [`/clubs/${clubId}/more/carpool`, `/clubs/${clubId}/admin/more/carpool`],
);

await api("GET", memberPath, undefined, null, 401);
await api("GET", memberPath, undefined, stranger, 404);
await api("GET", adminPath, undefined, driver, 403);

const viewerHome = await get(adminPath, viewer);

assert.deepEqual([viewerHome.canViewAdmin, viewerHome.canManage], [true, false]);

const driverHome = await get(memberPath, driver);

assert.deepEqual([driverHome.canViewAdmin, driverHome.canManage], [false, false]);

for (const query of ["page=-1", "page=10001", "status=INVALID", `query=${"x".repeat(101)}`]) {
  await api("GET", `${memberPath}?${query}`, undefined, alice, 400);
}

const ridePath = (id, admin = false) => `${admin ? adminPath : memberPath}/rides/${id}`;

const eventPath = (id, admin = false) => `${ridePath(id, admin)}/events`;

const meetingPath = (id, admin = false) => `${ridePath(id, admin)}/meeting`;

const detail = (id, user = driver, admin = false) => get(ridePath(id, admin), user);

const rideBody = (title, days = 1, seats = 1, start = "10:00", end = "12:00") => ({
  title,
  originArea: "서울 서쪽",
  destinationArea: "모임 운동장 근처",
  instructions: "편도 동승을 모집합니다. 일반 안내만 공개합니다.",
  meetingDetails: privateText,
  departsAt: `${dateAfter(days)}T${start}`,
  arrivesAt: `${dateAfter(days)}T${end}`,
  passengerSeats: seats,
  expectedVersion: null,
});

const create = (title, user = driver, days = 1, seats = 1, start, end) =>
  post(`${memberPath}/rides`, rideBody(title, days, seats, start, end), user);

const eventBody = (actionCode, expectedVersion, note, requestId = null) => ({
  operationKey: randomUUID(),
  actionCode,
  expectedVersion,
  requestId,
  note,
});

async function perform(id, action, user = driver, requestId = null, note = `${action} 운영 검증`) {
  const current = await detail(id, user);
  const body = eventBody(action, current.ride.version, note, requestId);

  return { event: await post(eventPath(id), body, user), body };
}

const assertSeats = (ride, approved) =>
  assert.deepEqual(
    [ride.approvedCount, ride.availableSeats],
    [approved, ride.passengerSeats - approved],
  );

const body = rideBody("주말 활동 편도 이동");

for (const passengerSeats of [null, 0, 9, 1.5, "1", 2147483648]) {
  await api("POST", `${memberPath}/rides`, { ...body, passengerSeats }, driver, 400);
}

for (const changes of [
  { departsAt: "1999-12-31T10:00", arrivesAt: "1999-12-31T12:00" },
  { departsAt: "2101-01-01T10:00", arrivesAt: "2101-01-01T12:00" },
  { departsAt: `${dateAfter(1)}T10:00:01` },
  { departsAt: `${dateAfter(1)}T10:00Z` },
  { arrivesAt: body.departsAt },
  { arrivesAt: `${dateAfter(2)}T10:01` },
  { departsAt: "2026-02-30T10:00" },
  { meetingDetails: " " },
]) {
  await api("POST", `${memberPath}/rides`, { ...body, ...changes }, driver, 400);
}

const main = await post(`${memberPath}/rides`, body, driver);

assert.deepEqual(
  [main.statusCode, main.version, main.isDriver, main.canSeeMeetingDetails, main.passengerSeats],
  ["OPEN", 0, true, true, 1],
);

assertSeats(main, 0);
noMeeting(main);

assert.deepEqual(await get(meetingPath(main.id), driver), {
  rideId: main.id,
  meetingDetails: privateText,
});

await api("GET", meetingPath(main.id), undefined, alice, 403);
await api("GET", meetingPath(main.id, true), undefined, owner, 403);
await api("GET", meetingPath(main.id, true), undefined, viewer, 403);
await api("GET", meetingPath(main.id, true), undefined, driver, 403);
await api(
  "POST",
  eventPath(main.id, true),
  eventBody("CANCEL_RIDE", 0, "운전자라도 운영 경로에는 별도 조회 권한 필요"),
  driver,
  403,
);
await api("PUT", ridePath(main.id), { ...body, expectedVersion: 0 }, owner, 403);

const edited = await put(
  ridePath(main.id),
  { ...body, title: "주말 편도 확정 시간", expectedVersion: 0 },
  driver,
);

assert.equal(edited.version, 1);

noMeeting(edited);
await api("PUT", ridePath(main.id), { ...body, expectedVersion: 0 }, driver, 409);

for (const expectedVersion of [null, -1, 0.5, "1"]) {
  await api("PUT", ridePath(main.id), { ...body, expectedVersion }, driver, 400);
}

for (const expectedVersion of [null, undefined, -1, 0.5, "1"]) {
  await api(
    "POST",
    eventPath(main.id),
    eventBody("APPLY", expectedVersion, "버전 검증"),
    alice,
    400,
  );
}

await api("POST", eventPath(main.id), eventBody("APPLY", 1, "불필요 대상", 1), alice, 400);
await api("POST", eventPath(main.id), eventBody("APPLY", 1, ""), alice, 400);
await api(
  "POST",
  eventPath(main.id),
  { ...eventBody("APPLY", 1, "잘못된 작업 번호"), operationKey: "not-a-uuid" },
  alice,
  400,
);
await api("POST", eventPath(main.id), eventBody("APPLY", 1, "운전자 본인 신청"), driver, 409);

const aliceApply = await perform(main.id, "APPLY", alice, null, `비공개 탑승 사유 ${run}`);

assert.deepEqual(
  [aliceApply.event.actionCode, aliceApply.event.toStatusCode, aliceApply.event.version],
  ["APPLY", "REQUESTED", 2],
);

replay(await post(eventPath(main.id), aliceApply.body, alice), aliceApply.event);
await api("POST", eventPath(main.id), aliceApply.body, bob, 409);
await api(
  "POST",
  eventPath(main.id),
  { ...aliceApply.body, note: "같은 작업 번호 다른 내용" },
  alice,
  409,
);
await api("POST", eventPath(main.id), eventBody("APPLY", 2, "중복 신청"), alice, 409);
await api("PUT", ridePath(main.id), { ...body, expectedVersion: 2 }, driver, 409);

const bobApply = await perform(main.id, "APPLY", bob);
const hidden = await detail(main.id, otherDriver);

assert.equal(hidden.requests.length, 0);
assert.ok(!JSON.stringify(hidden).includes(aliceApply.body.note));
assert.ok(hidden.events.every((row) => ["CREATE", "UPDATE"].includes(row.actionCode)));

noMeeting(hidden);
noMeeting(await detail(main.id, driver));
noMeeting(await detail(main.id, owner, true));

for (const action of ["APPROVE", "REJECT", "CANCEL_REQUEST"]) {
  await api(
    "POST",
    eventPath(main.id),
    eventBody(action, 3, "타인 신청 범위 확인", aliceApply.event.requestId),
    otherDriver,
    404,
  );
}

await api(
  "POST",
  eventPath(main.id, true),
  eventBody("APPROVE", 3, "운영자는 운전자 대신 승인 불가", aliceApply.event.requestId),
  owner,
  403,
);
await api(
  "POST",
  eventPath(main.id, true),
  eventBody("REJECT", 3, "조회 전용은 조정 불가", aliceApply.event.requestId),
  viewer,
  403,
);

const approval = await perform(main.id, "APPROVE", driver, aliceApply.event.requestId);
const approvedAlice = await detail(main.id, alice);

assertSeats(approvedAlice.ride, 1);

assert.equal(approvedAlice.ride.canSeeMeetingDetails, true);
assert.equal((await get(meetingPath(main.id), alice)).meetingDetails, privateText);
assert.equal((await detail(main.id, bob)).ride.canSeeMeetingDetails, false);

await api("GET", meetingPath(main.id), undefined, bob, 403);
await api("GET", meetingPath(main.id), undefined, owner, 403);
await api(
  "POST",
  eventPath(main.id),
  eventBody("APPROVE", approvedAlice.ride.version, "좌석 초과 승인", bobApply.event.requestId),
  driver,
  409,
);
await api(
  "POST",
  eventPath(main.id),
  eventBody("APPLY", approvedAlice.ride.version, "좌석 초과 신규 신청"),
  viewer,
  409,
);

const rejection = await perform(
  main.id,
  "REJECT",
  owner,
  bobApply.event.requestId,
  `운영 조정 사유 ${run}`,
);

assert.equal(rejection.event.toStatusCode, "REJECTED");

const cancellation = await perform(main.id, "CANCEL_REQUEST", alice, aliceApply.event.requestId);
const revokedAlice = await detail(main.id, alice);

assert.equal(revokedAlice.ride.canSeeMeetingDetails, false);

assertSeats(revokedAlice.ride, 0);
await api("GET", meetingPath(main.id), undefined, alice, 403);
replay(await post(eventPath(main.id), aliceApply.body, alice), aliceApply.event);
replay(await post(eventPath(main.id), approval.body, driver), approval.event);
replay(await post(eventPath(main.id), cancellation.body, alice), cancellation.event);
noMeeting(await detail(main.id, alice));
noMeeting(approval.event);
await api("GET", meetingPath(main.id), undefined, alice, 403);

const bobReapply = await perform(main.id, "APPLY", bob);

assert.notEqual(bobReapply.event.requestId, bobApply.event.requestId);

await perform(main.id, "APPROVE", driver, bobReapply.event.requestId);

assert.equal((await get(meetingPath(main.id), bob)).meetingDetails, privateText);

await perform(
  main.id,
  "CANCEL_REQUEST",
  owner,
  bobReapply.event.requestId,
  "운영자가 확정 탑승 조정",
);

assert.equal((await detail(main.id, bob)).ride.canSeeMeetingDetails, false);

await api("GET", meetingPath(main.id), undefined, bob, 403);

assert.equal(
  (await get(`${memberPath}?query=${encodeURIComponent(privateText)}`, otherDriver)).rides.length,
  0,
  "상세 집결 정보를 공개 검색하면 안 됩니다.",
);
assert.equal(
  (await get(`${memberPath}?myOnly=true&status=ALL`, owner)).rides.length,
  0,
  "운영 조정만 한 운행은 내 참여가 아닙니다.",
);

const closingAlice = await perform(main.id, "APPLY", alice);

await perform(main.id, "APPLY", bob);
await perform(main.id, "APPLY", viewer);
await perform(main.id, "APPROVE", driver, closingAlice.event.requestId);

const rideCancellation = await perform(
  main.id,
  "CANCEL_RIDE",
  driver,
  null,
  `운전자 비공개 운행 취소 사유 ${run}`,
);
const closed = await detail(main.id, driver);

assert.equal(closed.ride.statusCode, "CANCELLED");

assertSeats(closed.ride, 0);

assert.ok(closed.requests.every((row) => ["REJECTED", "CANCELLED"].includes(row.statusCode)));
assert.equal(
  (await get(meetingPath(main.id), driver)).meetingDetails,
  privateText,
  "운전자는 종결 후에도 본인이 작성한 정보에 접근할 수 있습니다.",
);

await api("GET", meetingPath(main.id), undefined, alice, 403);

const unrelatedClosure = (await detail(main.id, otherDriver)).events.find(
  (row) => row.id === rideCancellation.event.id,
);

assert.deepEqual(
  [unrelatedClosure.note, unrelatedClosure.actorName, unrelatedClosure.subjectName],
  ["", "", ""],
);

replay(await post(eventPath(main.id), rideCancellation.body, driver), rideCancellation.event);
await api(
  "POST",
  eventPath(main.id),
  eventBody("APPLY", closed.ride.version, "종결 뒤 재신청"),
  alice,
  409,
);

const selectedClosed = await get(
  `${memberPath}?rideId=${main.id}&status=OPEN&query=없는검색어`,
  alice,
);

assert.deepEqual(
  selectedClosed.rides.map((row) => row.id),
  [main.id],
);

// Driver creation itself is a time commitment; one member cannot also be an approved rider.
const sourceRide = await create("역할 간 시간 충돌", driver, 2);

await create("신청자의 직접 운전", alice, 2);

const aliceAsRider = await perform(sourceRide.id, "APPLY", alice);

await api(
  "POST",
  eventPath(sourceRide.id),
  eventBody("APPROVE", 1, "다른 운행의 운전자를 승객 승인", aliceAsRider.event.requestId),
  driver,
  409,
);
await api("POST", `${memberPath}/rides`, rideBody("운전자 중복 운행", 2), driver, 409);

const otherDriverAsRider = await perform(sourceRide.id, "APPLY", otherDriver);

await perform(sourceRide.id, "APPROVE", driver, otherDriverAsRider.event.requestId);
await api("POST", `${memberPath}/rides`, rideBody("승객의 동시 운전", 2), otherDriver, 409);
await perform(sourceRide.id, "CANCEL_REQUEST", otherDriver, otherDriverAsRider.event.requestId);
await create("탑승 취소 후 운전 가능", otherDriver, 2);
await create("직전 운행과 인접한 운전", driver, 2, 1, "12:00", "14:00");

// Simultaneous ride creation versus rider approval must share the club-level lock.
const roleRaceRide = await create("운전자 생성과 승객 승인 경합", driver, 3);
const roleRaceApplication = await perform(roleRaceRide.id, "APPLY", alice);
const racingTitle = `동시 생성 운행 ${run}`;
const roleRace = await Promise.all([
  api("POST", `${memberPath}/rides`, rideBody(racingTitle, 3), alice, null),
  api(
    "POST",
    eventPath(roleRaceRide.id),
    eventBody("APPROVE", 1, "동시 탑승 승인", roleRaceApplication.event.requestId),
    driver,
    null,
  ),
]);

assert.deepEqual(roleRace.map((row) => row.status).sort(), [200, 409]);

const afterRoleRace = await detail(roleRaceRide.id, driver);

assert.deepEqual(
  [afterRoleRace.ride.approvedCount, afterRoleRace.ride.version],
  roleRace[1].status === 200 ? [1, 2] : [0, 1],
);
assert.equal(
  (await get(`${memberPath}?query=${encodeURIComponent(racingTitle)}`, alice)).rides.length,
  roleRace[0].status === 200 ? 1 : 0,
);

const overlapRides = [
  await create("동시간 승객 승인 A", driver, 4),
  await create("동시간 승객 승인 B", otherDriver, 4),
];
const overlapApplications = [];

for (const ride of overlapRides) {
  overlapApplications.push(await perform(ride.id, "APPLY", bob));
}

const overlapAttempts = await Promise.all(
  overlapRides.map((ride, index) =>
    api(
      "POST",
      eventPath(ride.id),
      eventBody("APPROVE", 1, "운행 간 승인 경합", overlapApplications[index].event.requestId),
      [driver, otherDriver][index],
      null,
    ),
  ),
);

assert.deepEqual(overlapAttempts.map((row) => row.status).sort(), [200, 409]);

for (const [index, ride] of overlapRides.entries()) {
  const current = await detail(ride.id, [driver, otherDriver][index]);
  const won = overlapAttempts[index].status === 200;

  assert.deepEqual(
    [current.ride.approvedCount, current.ride.version, current.events.length],
    won ? [1, 2, 3] : [0, 1, 2],
  );
}

const capacityRide = await create("마지막 동승 좌석", driver, 5);
const capacityApplications = [
  await perform(capacityRide.id, "APPLY", alice),
  await perform(capacityRide.id, "APPLY", bob),
];
const capacityBodies = capacityApplications.map((row) =>
  eventBody("APPROVE", 2, "한 자리 승인 경합", row.event.requestId),
);
const capacityAttempts = await Promise.all(
  capacityBodies.map((entry) => api("POST", eventPath(capacityRide.id), entry, driver, null)),
);

assert.deepEqual(capacityAttempts.map((row) => row.status).sort(), [200, 409]);

const capacityAfter = await detail(capacityRide.id, driver);

assertSeats(capacityAfter.ride, 1);

const capacityLoser = capacityAttempts.findIndex((row) => row.status === 409);

await api(
  "POST",
  eventPath(capacityRide.id),
  {
    ...capacityBodies[capacityLoser],
    expectedVersion: capacityAfter.ride.version,
    operationKey: randomUUID(),
  },
  driver,
  409,
);

assert.deepEqual(await detail(capacityRide.id, driver), capacityAfter);

// Operation UUIDs are shared across rides/commands and roll the losing mutation back.
const collisionRides = [
  await create("작업 번호 충돌 A", driver, 6),
  await create("작업 번호 충돌 B", otherDriver, 6),
];
const collisionBody = eventBody("APPLY", 0, "같은 작업 번호 다른 운행");
const collisionAttempts = await Promise.all(
  collisionRides.map((ride) => api("POST", eventPath(ride.id), collisionBody, alice, null)),
);

assert.deepEqual(collisionAttempts.map((row) => row.status).sort(), [200, 409]);

const collisionWinnerIndex = collisionAttempts.findIndex((row) => row.status === 200);

for (const [index, ride] of collisionRides.entries()) {
  const current = await detail(ride.id, [driver, otherDriver][index]);

  assert.deepEqual(
    [current.ride.version, current.requests.length, current.events.length],
    index === collisionWinnerIndex ? [1, 1, 2] : [0, 0, 1],
  );
}

replay(
  await post(eventPath(collisionRides[collisionWinnerIndex].id), collisionBody, alice),
  collisionAttempts[collisionWinnerIndex].data,
);

const exactRide = await create("동일 작업 동시 재시도", driver, 7);
const exactBody = eventBody("APPLY", 0, "응답 유실 재시도");
const exactResults = await Promise.all(
  [0, 1].map(() => post(eventPath(exactRide.id), exactBody, bob)),
);

replay(exactResults[0], exactResults[1]);

const exactAfter = await detail(exactRide.id, driver);

assert.deepEqual(
  [exactAfter.ride.version, exactAfter.requests.length, exactAfter.events.length],
  [1, 1, 2],
);

for (const requestId of [null, -1, 1.5, "1"]) {
  await api(
    "POST",
    eventPath(exactRide.id),
    eventBody("APPROVE", 1, "요청 ID 형식", requestId),
    driver,
    400,
  );
}

await api(
  "POST",
  eventPath(exactRide.id),
  eventBody("APPROVE", 1, "다른 운행의 신청 ID", aliceApply.event.requestId),
  driver,
  404,
);

// ACTIVE status is required both for a newly approved rider and the offering driver.
const dormantRide = await create("휴면 상태 경계", driver, 8);
const dormantApplication = await perform(dormantRide.id, "APPLY", viewer);

await put(`${path}/admin/members/${member(viewer).clubMemberId}/status`, {
  membershipStatus: "DORMANT",
});
await api(
  "POST",
  eventPath(dormantRide.id),
  eventBody("APPROVE", 1, "휴면 승객 승인 차단", dormantApplication.event.requestId),
  driver,
  409,
);
await api("POST", eventPath(dormantRide.id), dormantApplication.body, viewer, 404);
await put(`${path}/admin/members/${member(viewer).clubMemberId}/status`, {
  membershipStatus: "ACTIVE",
});
await put(`${path}/admin/members/${member(driver).clubMemberId}/status`, {
  membershipStatus: "DORMANT",
});

assert.ok(!(await detail(dormantRide.id, alice)).ride.allowedActions.includes("APPLY"));

await api(
  "POST",
  eventPath(dormantRide.id),
  eventBody("APPLY", 1, "휴면 운전자 운행 신청 차단"),
  alice,
  409,
);
await api("GET", meetingPath(main.id), undefined, driver, 404);
await perform(dormantRide.id, "CANCEL_RIDE", owner, null, "활동 중단 운전자 운행 조정");
await put(`${path}/admin/members/${member(driver).clubMemberId}/status`, {
  membershipStatus: "ACTIVE",
});

async function elapsed(id, phase) {
  const response = await fetch(
    `${base}/__journey-fixture/carpool/${id}/elapsed?clubId=${clubId}&phase=${phase}`,
    {
      method: "POST",
      headers: { "X-Journey-Fixture": "semo-disposable-h2" },
      signal: AbortSignal.timeout(5000),
    },
  );

  requests++;

  assert.equal(response.status, 200);
  assert.deepEqual(await response.json(), { fixture: "semo-disposable-h2", updated: 1, phase });
}

const timed = await create("운행 시간 경계", driver, 9, 2);
const timedAlice = await perform(timed.id, "APPLY", alice);

await perform(timed.id, "APPROVE", driver, timedAlice.event.requestId);

const timedBob = await perform(timed.id, "APPLY", bob);
const beforeElapsed = await detail(timed.id, driver);

await api(
  "POST",
  eventPath(timed.id),
  eventBody("COMPLETE_RIDE", beforeElapsed.ride.version, "도착 전 완료 금지"),
  driver,
  409,
);
await elapsed(timed.id, "STARTED");

for (const [action, user, target] of [
  ["APPLY", viewer, null],
  ["APPROVE", driver, timedBob.event.requestId],
  ["REJECT", driver, timedBob.event.requestId],
  ["CANCEL_REQUEST", alice, timedAlice.event.requestId],
]) {
  await api(
    "POST",
    eventPath(timed.id),
    eventBody(action, beforeElapsed.ride.version, "출발 이후 변경 금지", target),
    user,
    409,
  );
}

assert.equal((await get(meetingPath(timed.id), alice)).meetingDetails, privateText);

await api(
  "POST",
  eventPath(timed.id),
  eventBody("COMPLETE_RIDE", beforeElapsed.ride.version, "운영자는 운전자 대신 완료 불가"),
  owner,
  403,
);
await elapsed(timed.id, "ENDED");

assert.ok((await get(memberPath, driver)).overdueCount >= 1);

const completion = await perform(timed.id, "COMPLETE_RIDE", driver);
const completed = await detail(timed.id, driver);

assert.equal(completed.ride.statusCode, "COMPLETED");

assertSeats(completed.ride, 0);

assert.equal(
  completed.requests.find((row) => row.id === timedAlice.event.requestId).statusCode,
  "COMPLETED",
);
assert.equal(
  completed.requests.find((row) => row.id === timedBob.event.requestId).statusCode,
  "CANCELLED",
);
assert.equal((await detail(timed.id, alice)).ride.canSeeMeetingDetails, false);

await api("GET", meetingPath(timed.id), undefined, alice, 403);

assert.equal((await get(meetingPath(timed.id), driver)).meetingDetails, privateText);

replay(await post(eventPath(timed.id), completion.body, driver), completion.event);
noMeeting(completion.event);
noMeeting(completed);

// More than 30 live requests must all close; the second page is not skipped.
const bulkRide = await create("31명 신청 일괄 종결", driver, 10);

for (let index = 0; index < 31; index++) {
  const user = `carpool-bulk-${run}-${index}`;

  await api("POST", "/profile/initialize", undefined, user);
  await post(`${path}/join-requests`, {}, user);
  await post(eventPath(bulkRide.id), eventBody("APPLY", index, "대기 신청"), user);
}

const beforeBulk = await detail(bulkRide.id, driver);

assert.deepEqual(
  [beforeBulk.requests.length, beforeBulk.hasMoreRequests, beforeBulk.ride.approvedCount],
  [30, true, 0],
);

await perform(bulkRide.id, "CANCEL_RIDE", driver, null, "운전자 운행 사정으로 전체 취소");

const bulkFirst = await detail(bulkRide.id, driver);
const bulkSecond = await get(`${ridePath(bulkRide.id)}?requestPage=1`, driver);
const bulkRequests = [...bulkFirst.requests, ...bulkSecond.requests];

assert.equal(bulkRequests.length, 31);
assert.equal(new Set(bulkRequests.map((row) => row.id)).size, 31);
assert.ok(bulkRequests.every((row) => row.statusCode === "CANCELLED"));
assert.equal(bulkSecond.hasMoreRequests, false);

let closureEvents = [...bulkFirst.events];
let page = 0;
let hasMore = bulkFirst.hasMoreEvents;

while (hasMore) {
  assert.ok(page < 10, "이벤트 페이지가 종료되지 않습니다.");

  const next = await get(`${ridePath(bulkRide.id)}?eventPage=${++page}`, driver);

  closureEvents = [...closureEvents, ...next.events];
  hasMore = next.hasMoreEvents;
}

assert.equal(closureEvents.filter((row) => row.actionCode === "CANCEL_REQUEST").length, 31);
assert.equal(new Set(closureEvents.map((row) => row.id)).size, closureEvents.length);

noMeeting({ bulkRequests, closureEvents });

for (const query of ["requestPage=-1", "eventPage=10001"]) {
  await api("GET", `${ridePath(bulkRide.id)}?${query}`, undefined, driver, 400);
}

// Admin URLs require present operational access even when replaying the driver's own action.
const viewerRide = await create("조회 담당자의 직접 운행", viewer, 13);

assert.equal((await get(meetingPath(viewerRide.id, true), viewer)).meetingDetails, privateText);

const viewerCloseBody = eventBody("CANCEL_RIDE", 0, "운영 조회 담당자도 본인 운행은 직접 취소");
const viewerClosure = await post(eventPath(viewerRide.id, true), viewerCloseBody, viewer);

assert.equal((await get(meetingPath(viewerRide.id, true), viewer)).meetingDetails, privateText);

await put(`${path}/admin/members/${member(viewer).clubMemberId}/positions`, {
  clubPositionIds: [],
});
await api("GET", meetingPath(viewerRide.id, true), undefined, viewer, 403);
await api("POST", eventPath(viewerRide.id, true), viewerCloseBody, viewer, 403);

assert.equal((await get(meetingPath(viewerRide.id), viewer)).meetingDetails, privateText);

replay(await post(eventPath(viewerRide.id), viewerCloseBody, viewer), viewerClosure);

// Feed pages must preserve soonest-departure order rather than insertion order.
const feedPrefix = `카풀 페이지 검증 ${run}`;
const feedRides = [];

for (let index = 0; index < 31; index++) {
  feedRides.push(await create(`${feedPrefix} ${index}`, owner, 20 + ((index * 7) % 31)));
}

const feedQuery = `query=${encodeURIComponent(feedPrefix)}`;
const feedFirst = await get(`${memberPath}?${feedQuery}&status=OPEN&page=0`, alice);
const feedSecond = await get(`${memberPath}?${feedQuery}&status=OPEN&page=1`, alice);
const soonestIds = [...feedRides]
  .sort((a, b) => a.departsAt.localeCompare(b.departsAt) || b.id - a.id)
  .map((row) => row.id);

assert.deepEqual(
  [feedFirst.rides.length, feedFirst.hasMore, feedSecond.rides.length, feedSecond.hasMore],
  [30, true, 1, false],
);
assert.deepEqual(
  [...feedFirst.rides, ...feedSecond.rides].map((row) => row.id),
  soonestIds,
);
assert.equal((await get(`${memberPath}?${feedQuery}&status=OPEN&page=2`, alice)).rides.length, 0);
assert.equal((await get(`${memberPath}?${feedQuery}&myOnly=true`, alice)).rides.length, 0);

const ownFeed = await get(`${memberPath}?${feedQuery}&status=ALL&myOnly=true`, owner);

assert.deepEqual(
  ownFeed.rides.map((row) => row.id),
  [...feedRides]
    .sort((a, b) => b.id - a.id)
    .slice(0, 30)
    .map((row) => row.id),
);

const otherClub = await post("/clubs", {
  name: `카풀 타 모임 경계 ${run}`,
  membershipPolicy: "OPEN",
});
const otherPath = `/clubs/${otherClub.clubId}`;

await put(`${otherPath}/features`, { enabledFeatureKeys: ["CARPOOL"] });
await api("GET", `${otherPath}/more/carpool/rides/${main.id}`, undefined, owner, 404);
await api("GET", `${otherPath}/more/carpool/rides/${main.id}/meeting`, undefined, owner, 404);
await api(
  "POST",
  `${otherPath}/more/carpool/rides/${main.id}/events`,
  eventBody("CANCEL_RIDE", closed.ride.version, "다른 모임 운행"),
  owner,
  404,
);

const otherRide = await post(
  `${otherPath}/more/carpool/rides`,
  rideBody("다른 모임 독립 UUID", 11),
);
const otherCancellation = await post(`${otherPath}/more/carpool/rides/${otherRide.id}/events`, {
  ...eventBody("CANCEL_RIDE", 0, "다른 모임 작업"),
  operationKey: collisionBody.operationKey,
});

assert.equal(otherCancellation.toStatusCode, "CANCELLED");

await put(`${path}/features`, { enabledFeatureKeys: [] });

for (const target of [memberPath, adminPath, ridePath(main.id), meetingPath(main.id)]) {
  await api("GET", target, undefined, owner, 403);
}

await api("GET", meetingPath(main.id), undefined, driver, 403);
await api("POST", eventPath(main.id), aliceApply.body, alice, 403);
await api("POST", eventPath(timed.id), completion.body, driver, 403);
await api("POST", `${memberPath}/rides`, rideBody("기능 중지 후 생성", 12), driver, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["CARPOOL"] });

assert.deepEqual(await detail(timed.id, driver), completed);
assert.deepEqual(await detail(main.id, driver), closed);
assert.equal((await get(meetingPath(main.id), driver)).meetingDetails, privateText);

await api("GET", meetingPath(timed.id), undefined, alice, 403);

assert.ok((await get(`${path}/more/summary`)).features.some((row) => row.featureKey === "CARPOOL"));

console.log(
  JSON.stringify(
    {
      result: "PASS",
      requests,
      clubId,
      rideId: main.id,
      completedRideId: timed.id,
      bulkRideId: bulkRide.id,
      owner,
      driver,
      otherDriver,
      alice,
      bob,
      viewer,
      crossRoleStatuses: roleRace.map((row) => row.status),
      crossRideStatuses: overlapAttempts.map((row) => row.status),
      capacityStatuses: capacityAttempts.map((row) => row.status),
      operationStatuses: collisionAttempts.map((row) => row.status),
    },
    null,
    2,
  ),
);
