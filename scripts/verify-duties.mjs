/** Exercises only journeyServer's disposable H2. No alternate API/database host is accepted. */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

const base = "http://127.0.0.1:30280/api/semo/v1";
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(fixture.status, 200);
assert.equal((await fixture.json()).fixture, "semo-disposable-h2");

const run = Date.now();
const owner = "semo-journey-owner";
const alice = `duty-alice-${run}`;
const bob = `duty-bob-${run}`;
const charlie = `duty-charlie-${run}`;
const viewer = `duty-viewer-${run}`;
const stranger = `duty-stranger-${run}`;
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

  return { status: response.status, data: envelope.data };
}

const get = async (path, user = owner) => (await api("GET", path, undefined, user)).data;

const post = async (path, body, user = owner) => (await api("POST", path, body, user)).data;

const put = async (path, body, user = owner) => (await api("PUT", path, body, user)).data;

const replay = (actual, original) =>
  assert.deepEqual(
    actual,
    original,
    "같은 행위자/본문의 재시도는 최초 이벤트를 그대로 반환해야 합니다.",
  );

const seoulDate = () => {
  const parts = new Intl.DateTimeFormat("en-US", {
    timeZone: "Asia/Seoul",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).formatToParts(new Date());

  return ["year", "month", "day"]
    .map((part) => parts.find((entry) => entry.type === part).value)
    .join("-");
};

const today = seoulDate();

const dateAfter = (days) => {
  const date = new Date(`${today}T12:00:00Z`);

  date.setUTCDate(date.getUTCDate() + days);

  return date.toISOString().slice(0, 10);
};

for (const user of [owner, alice, bob, charlie, viewer, stranger]) {
  await api("POST", "/profile/initialize", undefined, user);
}

const club = await post("/clubs", { name: `교대 운영 검증 ${run}`, membershipPolicy: "OPEN" });
const clubId = club.clubId;
const path = `/clubs/${clubId}`;
const memberPath = `${path}/more/duties`;
const adminPath = `${path}/admin/more/duties`;

for (const user of [alice, bob, charlie, viewer]) {
  await post(`${path}/join-requests`, {}, user);
}

await api("GET", memberPath, undefined, owner, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["SHIFT_DUTY"] });

const role = (
  await post(`${path}/admin/more/roles`, {
    displayName: "당번 조회 담당",
    positionCode: "DUTY_VIEWER",
    iconName: "event_available",
    colorHex: "#0053dd",
    featureGrants: [
      {
        featureKey: "SHIFT_DUTY",
        accessLevel: "VIEWER",
        policyVersion: 1,
        sensitivePermissionKeys: [],
      },
    ],
  })
).position;
const profiles = new Map();

for (const user of [alice, bob, charlie, viewer]) {
  profiles.set(user, (await get(`${path}/profile`, user)).clubProfile);
}

const roster = (await get(`${path}/admin/members`)).members;
const viewerMember = roster.find((row) => row.clubProfileId === profiles.get(viewer).clubProfileId);

assert.ok(viewerMember);

await put(`${path}/admin/members/${viewerMember.clubMemberId}/positions`, {
  clubPositionIds: [role.clubPositionId],
});

const features = await get(`${path}/features`);

assert.deepEqual(
  features
    .filter((feature) => feature.enabled && !feature.mandatory)
    .map((feature) => feature.featureKey),
  ["SHIFT_DUTY"],
);

const feature = features.find((row) => row.featureKey === "SHIFT_DUTY");

assert.deepEqual(
  [feature.userPath, feature.adminPath],
  [`/clubs/${clubId}/more/duties`, `/clubs/${clubId}/admin/more/duties`],
);

await api("GET", memberPath, undefined, null, 401);
await api("GET", memberPath, undefined, stranger, 404);
await api("GET", adminPath, undefined, alice, 403);

const viewerHome = await get(adminPath, viewer);
const initialMemberHome = await get(memberPath, alice);

assert.deepEqual([viewerHome.canViewAdmin, viewerHome.canManage], [true, false]);
assert.deepEqual([initialMemberHome.canViewAdmin, initialMemberHome.canManage], [false, false]);

for (const query of ["page=-1", "page=10001", "status=INVALID", `query=${"x".repeat(101)}`]) {
  await api("GET", `${memberPath}?${query}`, undefined, alice, 400);
}

const shiftPath = (id, admin = true) => `${admin ? adminPath : memberPath}/shifts/${id}`;

const eventPath = (id, admin = true) => `${shiftPath(id, admin)}/events`;

const detail = (id, user = owner) => get(shiftPath(id, user === owner || user === viewer), user);

const shiftBody = (title, days = 1, capacity = 1, start = "10:00", end = "12:00") => ({
  title,
  location: "모임 활동실",
  instructions: "시작 전에 인수인계를 확인하고 담당 구역을 관리해주세요.",
  startsAt: `${dateAfter(days)}T${start}`,
  endsAt: `${dateAfter(days)}T${end}`,
  capacity,
  expectedVersion: null,
});

const create = (title, days = 1, capacity = 1, start, end) =>
  post(`${adminPath}/shifts`, shiftBody(title, days, capacity, start, end));

const eventBody = (actionCode, expectedVersion, note, target = {}) => ({
  operationKey: randomUUID(),
  actionCode,
  expectedVersion,
  requestId: null,
  assignmentId: null,
  note,
  ...target,
});

async function perform(id, action, user = owner, target = {}, note = `${action} 운영 검증`) {
  const current = await detail(id);
  const body = eventBody(action, current.shift.version, note, target);

  return { event: await post(eventPath(id, user === owner || user === viewer), body, user), body };
}

const assignedIds = (response) =>
  response.assignments.map((row) => row.profileId).sort((a, b) => a - b);

const profileId = (user) => profiles.get(user).clubProfileId;

const onlyAssigned = async (id, user) => {
  const current = await detail(id);

  assert.deepEqual(assignedIds(current), user ? [profileId(user)] : []);
  assert.equal(current.shift.assignedCount, user ? 1 : 0);
  assert.equal(current.shift.vacancies, current.shift.capacity - current.assignments.length);

  return current;
};

const body = shiftBody("주말 활동실 당번");

await api("POST", `${adminPath}/shifts`, body, viewer, 403);

for (const capacity of [null, 0, 51, 1.5, "1", 2147483648]) {
  await api("POST", `${adminPath}/shifts`, { ...body, capacity }, owner, 400);
}

for (const changes of [
  { startsAt: "1999-12-31T10:00", endsAt: "1999-12-31T12:00" },
  { startsAt: "2101-01-01T10:00", endsAt: "2101-01-01T12:00" },
  { startsAt: `${dateAfter(1)}T10:00:30` },
  { startsAt: `${dateAfter(1)}T10:00Z` },
  { endsAt: body.startsAt },
  { endsAt: `${dateAfter(2)}T10:01` },
  { startsAt: "2026-02-30T10:00" },
  { startsAt: "2000-01-01T10:00", endsAt: "2000-01-01T12:00" },
]) {
  await api("POST", `${adminPath}/shifts`, { ...body, ...changes }, owner, 400);
}

const main = await post(`${adminPath}/shifts`, body);

assert.deepEqual(
  [main.statusCode, main.version, main.capacity, main.assignedCount, main.vacancies],
  ["OPEN", 0, 1, 0, 1],
);
assert.ok(main.startsAt.startsWith(body.startsAt) && main.endsAt.startsWith(body.endsAt));

const edited = await put(shiftPath(main.id), {
  ...body,
  title: "주말 활동실 확정 시간",
  expectedVersion: 0,
});

assert.equal(edited.version, 1);

await api("PUT", shiftPath(main.id), { ...body, expectedVersion: 0 }, owner, 409);

for (const expectedVersion of [null, -1, 0.5, "1"]) {
  await api("PUT", shiftPath(main.id), { ...body, expectedVersion }, owner, 400);
}

for (const expectedVersion of [null, -1, 0.5, "1"]) {
  await api(
    "POST",
    eventPath(main.id, false),
    eventBody("APPLY", expectedVersion, "버전 형식 확인"),
    alice,
    400,
  );
}

await api(
  "POST",
  eventPath(main.id, false),
  eventBody("APPLY", undefined, "버전 누락 확인"),
  alice,
  400,
);
await api("POST", eventPath(main.id, false), eventBody("APPLY", 1, ""), alice, 400);
await api("POST", eventPath(main.id, false), eventBody("APPLY", 1, "x".repeat(1001)), alice, 400);
await api(
  "POST",
  eventPath(main.id, false),
  { ...eventBody("APPLY", 1, "작업 번호 확인"), operationKey: "not-a-uuid" },
  alice,
  400,
);
await api(
  "POST",
  eventPath(main.id, false),
  eventBody("APPLY", 1, "사용하지 않는 대상", { assignmentId: 1 }),
  alice,
  400,
);

const first = await perform(main.id, "APPLY", alice, {}, `비공개 참가 사유 ${run}`);

assert.deepEqual(
  [first.event.actionCode, first.event.toStatusCode, first.event.version],
  ["APPLY", "REVIEW_PENDING", 2],
);
assert.ok(first.event.id && first.event.requestId && first.event.createdAt);

replay(await post(eventPath(main.id, false), first.body, alice), first.event);
await api("POST", eventPath(main.id, false), first.body, bob, 409);
await api(
  "POST",
  eventPath(main.id, false),
  { ...first.body, note: "같은 키 다른 사유" },
  alice,
  409,
);
await api("POST", eventPath(main.id, false), eventBody("APPLY", 2, "중복 신청"), alice, 409);
await api("PUT", shiftPath(main.id), { ...body, expectedVersion: 2 }, owner, 409);

const second = await perform(main.id, "APPLY", bob);
const unrelated = await detail(main.id, charlie);

assert.equal(unrelated.requests.length, 0);
assert.ok(!JSON.stringify(unrelated).includes(first.body.note));
assert.ok(unrelated.events.every((event) => ["CREATE", "UPDATE"].includes(event.actionCode)));

for (const action of ["OFFER_REPLACEMENT", "WITHDRAW_OFFER"]) {
  await api(
    "POST",
    eventPath(main.id, false),
    eventBody(action, unrelated.shift.version, "타인 비공개 신청 존재를 숨김", {
      requestId: first.event.requestId,
    }),
    charlie,
    404,
  );
}

const ownHome = await get(memberPath, alice);

assert.deepEqual(
  [ownHome.pendingCount, ownHome.vacancyShiftCount, ownHome.reviewCount, ownHome.overdueCount],
  [1, 0, 0, 0],
);

const pendingHome = await get(adminPath);

assert.deepEqual(
  [pendingHome.vacancyShiftCount, pendingHome.reviewCount, pendingHome.pendingCount],
  [1, 2, 3],
);

await api(
  "POST",
  eventPath(main.id),
  eventBody("APPROVE", 3, "조회자 승인 차단", { requestId: first.event.requestId }),
  viewer,
  403,
);
await api(
  "POST",
  eventPath(main.id, false),
  eventBody("APPROVE", 3, "일반 회원 승인 차단", { requestId: first.event.requestId }),
  alice,
  403,
);

const approved = await perform(main.id, "APPROVE", owner, { requestId: first.event.requestId });
let mainDetail = await onlyAssigned(main.id, alice);

assert.equal(
  mainDetail.requests.find((row) => row.id === second.event.requestId).statusCode,
  "REVIEW_PENDING",
  "정원 초과 대기는 임의 반려하면 안 됩니다.",
);

await api(
  "POST",
  eventPath(main.id),
  eventBody("APPROVE", mainDetail.shift.version, "정원 초과 승인", {
    requestId: second.event.requestId,
  }),
  owner,
  409,
);
await api(
  "POST",
  eventPath(main.id, false),
  eventBody("APPLY", mainDetail.shift.version, "정원 초과 신규 신청"),
  charlie,
  409,
);
await perform(main.id, "CANCEL_REQUEST", bob, { requestId: second.event.requestId });
replay(await post(eventPath(main.id), approved.body), approved.event);

const aliceAssignment = (await detail(main.id, alice)).assignments.find((row) => row.mine);

assert.ok(aliceAssignment.canRequestReplacement);

const replacement = await perform(
  main.id,
  "REQUEST_REPLACEMENT",
  alice,
  { assignmentId: aliceAssignment.id },
  `회원 공개 대체 모집 안내 ${run}`,
);

await onlyAssigned(main.id, alice);

const openToCharlie = await detail(main.id, charlie);
const publicRequest = openToCharlie.requests.find((row) => row.id === replacement.event.requestId);

assert.ok(publicRequest.allowedActions.includes("OFFER_REPLACEMENT"));
assert.equal(publicRequest.note, replacement.body.note);
assert.equal(publicRequest.candidateName, "");
assert.ok(
  !openToCharlie.events.some((row) => row.requestId === replacement.event.requestId),
  "공개 모집 카드가 비공개 이벤트 열람을 허용하면 안 됩니다.",
);

await api(
  "POST",
  eventPath(main.id, false),
  eventBody("REQUEST_REPLACEMENT", openToCharlie.shift.version, "동일 배정의 중복 대체 모집", {
    assignmentId: aliceAssignment.id,
  }),
  alice,
  409,
);
await api(
  "POST",
  eventPath(main.id, false),
  eventBody("OFFER_REPLACEMENT", openToCharlie.shift.version, "본인 대체 지원", {
    requestId: replacement.event.requestId,
  }),
  alice,
  409,
);

// The losing volunteer receives 404: a claimed replacement is no longer publicly visible.
const offerBodies = [bob, charlie].map((user) =>
  eventBody("OFFER_REPLACEMENT", openToCharlie.shift.version, `비공개 대체 지원 ${user}`, {
    requestId: replacement.event.requestId,
  }),
);
const offerAttempts = await Promise.all(
  [bob, charlie].map((user, index) =>
    api("POST", eventPath(main.id, false), offerBodies[index], user, null),
  ),
);

assert.deepEqual(offerAttempts.map((row) => row.status).sort(), [200, 404]);

const offerWinnerIndex = offerAttempts.findIndex((row) => row.status === 200);
const offerWinner = [bob, charlie][offerWinnerIndex];
const offerLoser = [bob, charlie][1 - offerWinnerIndex];

await onlyAssigned(main.id, alice);

const hiddenAfterOffer = await detail(main.id, offerLoser);

assert.ok(!hiddenAfterOffer.requests.some((row) => row.id === replacement.event.requestId));
assert.ok(!JSON.stringify(hiddenAfterOffer).includes(offerBodies[offerWinnerIndex].note));

for (const action of ["OFFER_REPLACEMENT", "WITHDRAW_OFFER"]) {
  await api(
    "POST",
    eventPath(main.id, false),
    eventBody(action, hiddenAfterOffer.shift.version, "타인의 확정 후보를 숨김", {
      requestId: replacement.event.requestId,
    }),
    offerLoser,
    404,
  );
}

replay(
  await post(eventPath(main.id, false), offerBodies[offerWinnerIndex], offerWinner),
  offerAttempts[offerWinnerIndex].data,
);
await api(
  "POST",
  eventPath(main.id, false),
  eventBody(
    "CANCEL_REQUEST",
    (await detail(main.id)).shift.version,
    "후보는 원 모집을 취소할 수 없음",
    { requestId: replacement.event.requestId },
  ),
  offerWinner,
  403,
);
await perform(main.id, "WITHDRAW_OFFER", offerWinner, { requestId: replacement.event.requestId });
await onlyAssigned(main.id, alice);

const reopened = await detail(main.id, offerLoser);

assert.equal(
  reopened.requests.find((row) => row.id === replacement.event.requestId).statusCode,
  "OPEN",
);
assert.equal(
  reopened.requests.find((row) => row.id === replacement.event.requestId).candidateName,
  "",
);

const formerCandidate = await detail(main.id, offerWinner);

assert.ok(
  formerCandidate.events.some((row) => row.id === offerAttempts[offerWinnerIndex].data.id),
  "자신이 참여했던 과거 이벤트는 보존해야 합니다.",
);

await perform(main.id, "OFFER_REPLACEMENT", offerLoser, { requestId: replacement.event.requestId });

assert.ok(
  !(await detail(main.id, offerWinner)).requests.some(
    (row) => row.id === replacement.event.requestId,
  ),
);

replay(
  await post(eventPath(main.id, false), offerBodies[offerWinnerIndex], offerWinner),
  offerAttempts[offerWinnerIndex].data,
);

assert.ok(
  (await get(`${memberPath}?myOnly=true`, offerWinner)).shifts.some((row) => row.id === main.id),
  "철회한 후보도 자신의 과거 참여로 교대를 다시 찾을 수 있어야 합니다.",
);

await perform(main.id, "CANCEL_REQUEST", alice, { requestId: replacement.event.requestId });
await onlyAssigned(main.id, alice);

const rejectedReplacement = await perform(main.id, "REQUEST_REPLACEMENT", alice, {
  assignmentId: aliceAssignment.id,
});

await perform(main.id, "OFFER_REPLACEMENT", bob, {
  requestId: rejectedReplacement.event.requestId,
});

const privateRejection = `운영 검토 비공개 반려 사유 ${run}`;

await perform(
  main.id,
  "REJECT",
  owner,
  { requestId: rejectedReplacement.event.requestId },
  privateRejection,
);
await onlyAssigned(main.id, alice);

assert.ok(!JSON.stringify(await detail(main.id, charlie)).includes(privateRejection));

const finalReplacement = await perform(main.id, "REQUEST_REPLACEMENT", alice, {
  assignmentId: aliceAssignment.id,
});

await perform(main.id, "OFFER_REPLACEMENT", bob, { requestId: finalReplacement.event.requestId });

const transfer = await perform(main.id, "APPROVE", owner, {
  requestId: finalReplacement.event.requestId,
});

mainDetail = await onlyAssigned(main.id, bob);

assert.ok(!mainDetail.assignments.some((row) => row.id === aliceAssignment.id));

const priorRelease = mainDetail.events.find(
  (row) => row.actionCode === "RELEASE_ASSIGNMENT" && row.assignmentId === aliceAssignment.id,
);

assert.ok(priorRelease, "대체 승인 시 전임 담당의 해제도 불변 이벤트로 남아야 합니다.");
assert.deepEqual(
  [
    priorRelease.fromStatusCode,
    priorRelease.toStatusCode,
    priorRelease.subjectName,
    priorRelease.version,
  ],
  ["ACTIVE", "RELEASED", aliceAssignment.name, transfer.event.version],
);

replay(await post(eventPath(main.id), transfer.body), transfer.event);

assert.equal((await detail(main.id, alice)).shift.mine, false);
assert.ok((await detail(main.id, alice)).events.some((row) => row.id === transfer.event.id));
assert.ok((await detail(main.id, alice)).events.some((row) => row.id === priorRelease.id));
assert.equal(
  (await detail(main.id)).events.filter(
    (row) => row.assignmentId === aliceAssignment.id && row.actionCode === "RELEASE_ASSIGNMENT",
  ).length,
  1,
);
assert.ok(!(await detail(main.id, charlie)).events.some((row) => row.id === priorRelease.id));

const bobAssignment = mainDetail.assignments[0];
const awaitingUnassign = await perform(main.id, "REQUEST_REPLACEMENT", bob, {
  assignmentId: bobAssignment.id,
});

await perform(main.id, "OFFER_REPLACEMENT", charlie, {
  requestId: awaitingUnassign.event.requestId,
});
await perform(
  main.id,
  "UNASSIGN",
  owner,
  { assignmentId: bobAssignment.id },
  "운영자가 대체 없이 담당 해제",
);

const freed = await onlyAssigned(main.id, null);

assert.equal(
  freed.requests.find((row) => row.id === awaitingUnassign.event.requestId).statusCode,
  "CANCELLED",
);

// Reapplying after withdrawal creates new history; enough events also exercise the next page's privacy filter.
const privateHistoryNote = `재신청 비공개 사유 ${run}`;

for (let index = 0; index < 3; index++) {
  const retryJoin = await perform(main.id, "APPLY", alice, {}, `${privateHistoryNote} ${index}`);

  await perform(main.id, "CANCEL_REQUEST", alice, { requestId: retryJoin.event.requestId });
}

const charlieJoin = await perform(main.id, "APPLY", charlie);

await perform(main.id, "APPROVE", owner, { requestId: charlieJoin.event.requestId });

const charlieAssignment = (await onlyAssigned(main.id, charlie)).assignments[0];
const openAtCancel = await perform(main.id, "REQUEST_REPLACEMENT", charlie, {
  assignmentId: charlieAssignment.id,
});
const cancelled = await perform(main.id, "CANCEL_SHIFT", owner, {}, `운영자 내부 종결 사유 ${run}`);
const cancelledDetail = await onlyAssigned(main.id, null);

assert.equal(cancelledDetail.shift.statusCode, "CANCELLED");
assert.equal(
  cancelledDetail.requests.find((row) => row.id === openAtCancel.event.requestId).statusCode,
  "CANCELLED",
);
assert.equal(cancelledDetail.hasMoreEvents, true);

const historyPage = await get(`${shiftPath(main.id)}?eventPage=1`);
const eventIds = [...cancelledDetail.events, ...historyPage.events].map((row) => row.id);

assert.ok(eventIds.length > 30);
assert.equal(new Set(eventIds).size, eventIds.length);
assert.ok(cancelledDetail.events.every((row) => row.id > historyPage.events[0].id));
assert.ok(!JSON.stringify(await detail(main.id, charlie)).includes(privateHistoryNote));
assert.ok(
  !JSON.stringify(await get(`${shiftPath(main.id, false)}?eventPage=1`, charlie)).includes(
    privateHistoryNote,
  ),
);

const publicClosure = (await detail(main.id, viewer)).events.find(
  (row) => row.id === cancelled.event.id,
);

assert.equal(
  publicClosure.note,
  cancelled.body.note,
  "운영 조회 권한은 종결 사유를 확인할 수 있어야 합니다.",
);

const unrelatedClosure = (await detail(main.id, alice)).events.find(
  (row) => row.id === cancelled.event.id,
);

assert.equal(unrelatedClosure.note, "");
assert.equal(unrelatedClosure.actorName, "");

replay(await post(eventPath(main.id), cancelled.body), cancelled.event);
await api(
  "POST",
  eventPath(main.id, false),
  eventBody("APPLY", cancelledDetail.shift.version, "종결 뒤 변경"),
  bob,
  409,
);

const selectedClosed = await get(
  `${memberPath}?shiftId=${main.id}&status=OPEN&query=존재하지않는검색`,
  alice,
);

assert.deepEqual(
  selectedClosed.shifts.map((row) => row.id),
  [main.id],
);
assert.equal(selectedClosed.hasMore, false);
assert.equal(
  (await get(`${memberPath}?status=ALL&myOnly=true`)).shifts.length,
  0,
  "운영 승인 행위만으로 내 참여 목록에 들어가면 안 됩니다.",
);

// Different shifts have different versions: only a shared club lock can serialize this conflict.
const overlapShifts = [await create("동시간 교대 A", 2), await create("동시간 교대 B", 2)];
const overlapApplications = [];

for (const shift of overlapShifts) {
  overlapApplications.push(await perform(shift.id, "APPLY", alice));
}

const overlapBodies = overlapApplications.map((row) =>
  eventBody("APPROVE", row.event.version, "교대 간 중복 배정 경합", {
    requestId: row.event.requestId,
  }),
);
const overlapAttempts = await Promise.all(
  overlapShifts.map((shift, index) =>
    api("POST", eventPath(shift.id), overlapBodies[index], owner, null),
  ),
);

assert.deepEqual(overlapAttempts.map((row) => row.status).sort(), [200, 409]);

const overlapWinnerIndex = overlapAttempts.findIndex((row) => row.status === 200);

for (const [index, shift] of overlapShifts.entries()) {
  const current = await onlyAssigned(shift.id, index === overlapWinnerIndex ? alice : null);

  assert.equal(current.shift.version, index === overlapWinnerIndex ? 2 : 1);
  assert.equal(current.events.length, index === overlapWinnerIndex ? 3 : 2);
  assert.equal(
    current.requests[0].statusCode,
    index === overlapWinnerIndex ? "APPROVED" : "REVIEW_PENDING",
  );
}

const adjacent = await create("바로 다음 시간 교대", 2, 1, "12:00", "14:00");
const adjacentJoin = await perform(adjacent.id, "APPLY", alice);

await perform(adjacent.id, "APPROVE", owner, { requestId: adjacentJoin.event.requestId });
await onlyAssigned(adjacent.id, alice);

// A shared version race and a fresh-version retry must both respect the capacity limit.
const capacityShift = await create("마지막 한 자리", 3);
const capacityJoins = [
  await perform(capacityShift.id, "APPLY", bob),
  await perform(capacityShift.id, "APPLY", charlie),
];
const capacityBodies = capacityJoins.map((row) =>
  eventBody("APPROVE", 2, "정원 경합", { requestId: row.event.requestId }),
);
const capacityAttempts = await Promise.all(
  capacityBodies.map((entry) => api("POST", eventPath(capacityShift.id), entry, owner, null)),
);

assert.deepEqual(capacityAttempts.map((row) => row.status).sort(), [200, 409]);

const capacityLoserIndex = capacityAttempts.findIndex((row) => row.status === 409);
const capacityDetail = await detail(capacityShift.id);

assert.deepEqual(
  [
    capacityDetail.shift.assignedCount,
    capacityDetail.shift.vacancies,
    capacityDetail.shift.version,
  ],
  [1, 0, 3],
);

await api(
  "POST",
  eventPath(capacityShift.id),
  { ...capacityBodies[capacityLoserIndex], expectedVersion: 3, operationKey: randomUUID() },
  owner,
  409,
);

assert.deepEqual(await detail(capacityShift.id), capacityDetail);

// One operation UUID spans all shifts and commands. A loser must leave no request/event/version changes.
const collisionShifts = [await create("작업 번호 충돌 A", 4), await create("작업 번호 충돌 B", 4)];
const collisionBody = eventBody("APPLY", 0, "동일 번호로 서로 다른 교대 신청");
const collisionAttempts = await Promise.all(
  collisionShifts.map((shift) =>
    api("POST", eventPath(shift.id, false), collisionBody, alice, null),
  ),
);

assert.deepEqual(collisionAttempts.map((row) => row.status).sort(), [200, 409]);

const collisionWinnerIndex = collisionAttempts.findIndex((row) => row.status === 200);

for (const [index, shift] of collisionShifts.entries()) {
  const current = await detail(shift.id);
  const won = index === collisionWinnerIndex;

  assert.deepEqual(
    [
      current.shift.version,
      current.requests.length,
      current.events.length,
      current.assignments.length,
    ],
    won ? [1, 1, 2, 0] : [0, 0, 1, 0],
  );
}

const collisionWinner = collisionShifts[collisionWinnerIndex];

replay(
  await post(eventPath(collisionWinner.id, false), collisionBody, alice),
  collisionAttempts[collisionWinnerIndex].data,
);
await api(
  "POST",
  eventPath(collisionWinner.id),
  {
    ...eventBody("CANCEL_SHIFT", 1, "같은 키 다른 명령"),
    operationKey: collisionBody.operationKey,
  },
  owner,
  409,
);
await api(
  "POST",
  eventPath(collisionWinner.id),
  eventBody("APPROVE", 1, "다른 교대 신청 ID", { requestId: first.event.requestId }),
  owner,
  404,
);

for (const requestId of [1.5, "1", -1]) {
  await api(
    "POST",
    eventPath(collisionWinner.id),
    eventBody("APPROVE", 1, "대상 ID 정수 검증", { requestId }),
    owner,
    400,
  );
}

for (const query of ["requestPage=-1", "eventPage=10001"]) {
  await api("GET", `${shiftPath(collisionWinner.id)}?${query}`, undefined, owner, 400);
}

// Identical simultaneous retries must have one effect and return the same original event.
const exactRetryShift = await create("동일 요청 동시 재전송", 8);
const exactRetryBody = eventBody("APPLY", 0, "네트워크 재전송 검증");
const exactRetries = await Promise.all(
  [0, 1].map(() => post(eventPath(exactRetryShift.id, false), exactRetryBody, bob)),
);

replay(exactRetries[0], exactRetries[1]);

const afterExactRetry = await detail(exactRetryShift.id);

assert.deepEqual(
  [afterExactRetry.shift.version, afterExactRetry.requests.length, afterExactRetry.events.length],
  [1, 1, 2],
);

// Approval must re-check that the consenting member is still ACTIVE.
const inactiveShift = await create("승인 전 멤버 상태 변경", 9);
const inactiveJoin = await perform(inactiveShift.id, "APPLY", viewer);

await put(`${path}/admin/members/${viewerMember.clubMemberId}/status`, {
  membershipStatus: "DORMANT",
});
await api(
  "POST",
  eventPath(inactiveShift.id),
  eventBody("APPROVE", 1, "휴면 회원 확정 차단", { requestId: inactiveJoin.event.requestId }),
  owner,
  409,
);
await api("POST", eventPath(inactiveShift.id, false), inactiveJoin.body, viewer, 404);

const afterInactiveRejection = await detail(inactiveShift.id);

assert.deepEqual(
  [afterInactiveRejection.shift.version, afterInactiveRejection.assignments.length],
  [1, 0],
);

await put(`${path}/admin/members/${viewerMember.clubMemberId}/status`, {
  membershipStatus: "ACTIVE",
});
await perform(inactiveShift.id, "CANCEL_REQUEST", viewer, {
  requestId: inactiveJoin.event.requestId,
});

// A delegated operator's cached successful command cannot bypass later permission revocation.
const managerRole = (
  await post(`${path}/admin/more/roles`, {
    displayName: "당번 운영 담당",
    positionCode: "DUTY_MANAGER",
    iconName: "event_available",
    colorHex: "#0053dd",
    featureGrants: [
      {
        featureKey: "SHIFT_DUTY",
        accessLevel: "MANAGER",
        policyVersion: 1,
        sensitivePermissionKeys: [],
      },
    ],
  })
).position;

await put(`${path}/admin/members/${viewerMember.clubMemberId}/positions`, {
  clubPositionIds: [managerRole.clubPositionId],
});

assert.equal((await get(adminPath, viewer)).canManage, true);

const delegatedShift = await post(`${adminPath}/shifts`, shiftBody("위임 운영권 확인", 10), viewer);
const delegatedCancelBody = eventBody("CANCEL_SHIFT", 0, "위임 운영자 종결");
const delegatedCancel = await post(eventPath(delegatedShift.id), delegatedCancelBody, viewer);

await put(`${path}/admin/members/${viewerMember.clubMemberId}/positions`, {
  clubPositionIds: [role.clubPositionId],
});
await api("POST", eventPath(delegatedShift.id), delegatedCancelBody, viewer, 403);
await api("POST", eventPath(delegatedShift.id, false), delegatedCancelBody, viewer, 403);

assert.equal(
  (await detail(delegatedShift.id, viewer)).events.find((row) => row.id === delegatedCancel.id)
    .note,
  delegatedCancelBody.note,
);

// A test-only H2 fixture simulates elapsed time; production APIs cannot rewrite an occupied shift's times.
async function elapsed(id, phase) {
  const response = await fetch(
    `${base}/__journey-fixture/duties/${id}/elapsed?clubId=${clubId}&phase=${phase}`,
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

const timed = await create("시간 경계 교대", 5, 2);
const timedJoin = await perform(timed.id, "APPLY", bob);

await perform(timed.id, "APPROVE", owner, { requestId: timedJoin.event.requestId });

const timedAssignment = (await onlyAssigned(timed.id, bob)).assignments[0];
const timedReplacement = await perform(timed.id, "REQUEST_REPLACEMENT", bob, {
  assignmentId: timedAssignment.id,
});

await perform(timed.id, "OFFER_REPLACEMENT", charlie, {
  requestId: timedReplacement.event.requestId,
});

const timedPendingJoin = await perform(timed.id, "APPLY", alice);
const beforeStart = await detail(timed.id);

await api(
  "POST",
  eventPath(timed.id),
  eventBody("COMPLETE_SHIFT", beforeStart.shift.version, "종료 전 완료 금지"),
  owner,
  409,
);
await elapsed(timed.id, "STARTED");

for (const [action, user, target] of [
  ["APPLY", viewer, {}],
  ["APPROVE", owner, { requestId: timedPendingJoin.event.requestId }],
  ["REJECT", owner, { requestId: timedReplacement.event.requestId }],
  ["CANCEL_REQUEST", bob, { requestId: timedReplacement.event.requestId }],
  ["WITHDRAW_OFFER", charlie, { requestId: timedReplacement.event.requestId }],
  ["UNASSIGN", owner, { assignmentId: timedAssignment.id }],
]) {
  await api(
    "POST",
    eventPath(timed.id, user === owner),
    eventBody(action, beforeStart.shift.version, "시작 후 변경 금지", target),
    user,
    409,
  );
}

const started = await detail(timed.id, bob);

assert.ok(!started.shift.allowedActions.includes("REQUEST_REPLACEMENT"));
assert.ok(started.requests.every((row) => row.allowedActions.length === 0));

await api(
  "POST",
  eventPath(timed.id),
  eventBody("COMPLETE_SHIFT", beforeStart.shift.version, "진행 중 완료 금지"),
  owner,
  409,
);
await elapsed(timed.id, "ENDED");

assert.ok((await get(adminPath)).overdueCount >= 1);

const completed = await perform(timed.id, "COMPLETE_SHIFT", owner);
const completedDetail = await onlyAssigned(timed.id, null);

assert.equal(completedDetail.shift.statusCode, "COMPLETED");
assert.ok(
  completedDetail.requests
    .filter((row) => row.id !== timedJoin.event.requestId)
    .every((row) => row.statusCode === "CANCELLED"),
);
assert.ok(
  completedDetail.events.some(
    (row) => row.assignmentId === timedAssignment.id && row.toStatusCode === "COMPLETED",
  ),
);

replay(await post(eventPath(timed.id), completed.body), completed.event);
await api(
  "POST",
  eventPath(timed.id),
  eventBody("CANCEL_SHIFT", completedDetail.shift.version, "완료 뒤 취소 금지"),
  owner,
  409,
);

const otherClub = await post("/clubs", { name: `당번 경계 검증 ${run}`, membershipPolicy: "OPEN" });
const otherPath = `/clubs/${otherClub.clubId}`;

await put(`${otherPath}/features`, { enabledFeatureKeys: ["SHIFT_DUTY"] });
await api("GET", `${otherPath}/more/duties/shifts/${main.id}`, undefined, owner, 404);
await api(
  "POST",
  `${otherPath}/admin/more/duties/shifts/${main.id}/events`,
  eventBody("CANCEL_SHIFT", cancelledDetail.shift.version, "타 모임 교대"),
  owner,
  404,
);

const otherShift = await post(
  `${otherPath}/admin/more/duties/shifts`,
  shiftBody("다른 모임 독립 작업", 7),
);
const independentBody = {
  ...collisionBody,
  actionCode: "CANCEL_SHIFT",
  note: "다른 모임에서 동일 UUID 사용",
};

assert.equal(
  (await post(`${otherPath}/admin/more/duties/shifts/${otherShift.id}/events`, independentBody))
    .toStatusCode,
  "CANCELLED",
);

await put(`${path}/features`, { enabledFeatureKeys: [] });

for (const target of [memberPath, adminPath, shiftPath(main.id), shiftPath(timed.id, false)]) {
  await api("GET", target, undefined, owner, 403);
}

await api("POST", eventPath(main.id, false), first.body, alice, 403);
await api("POST", eventPath(timed.id), completed.body, owner, 403);
await api("POST", `${adminPath}/shifts`, body, owner, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["SHIFT_DUTY"] });

assert.deepEqual(await detail(timed.id), completedDetail);
assert.deepEqual(await detail(main.id), cancelledDetail);
assert.ok(
  (await get(`${path}/more/summary`)).features.some((row) => row.featureKey === "SHIFT_DUTY"),
);

console.log(
  JSON.stringify(
    {
      result: "PASS",
      requests,
      clubId,
      shiftId: main.id,
      completedShiftId: timed.id,
      owner,
      alice,
      bob,
      charlie,
      viewer,
      offerCollisionStatuses: offerAttempts.map((row) => row.status),
      crossShiftApprovalStatuses: overlapAttempts.map((row) => row.status),
      capacityStatuses: capacityAttempts.map((row) => row.status),
      operationCollisionStatuses: collisionAttempts.map((row) => row.status),
    },
    null,
    2,
  ),
);
