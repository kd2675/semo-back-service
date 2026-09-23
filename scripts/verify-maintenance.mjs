/** Exercises only journeyServer's disposable H2. No alternate API/database host is accepted. */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

const base = "http://127.0.0.1:30280/api/semo/v1";
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(fixture.status, 200);
assert.equal((await fixture.json()).fixture, "semo-disposable-h2");

const run = Date.now();
const owner = "semo-journey-owner";
const reporter = `maintenance-reporter-${run}`;
const assignee = `maintenance-assignee-${run}`;
const viewer = `maintenance-viewer-${run}`;
const stranger = `maintenance-stranger-${run}`;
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

const assertReplay = (actual, expected) =>
  assert.deepEqual(actual, expected, "멱등 재시도는 최초 응답을 그대로 반환해야 합니다.");

const todayInSeoul = () => {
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

// Date-only arithmetic: the Korean calendar date is determined before UTC arithmetic.
const plusDays = (date, days) => {
  const result = new Date(`${date}T12:00:00Z`);

  result.setUTCDate(result.getUTCDate() + days);

  return result.toISOString().slice(0, 10);
};

const today = todayInSeoul();

for (const user of [owner, reporter, assignee, viewer, stranger]) {
  await api("POST", "/profile/initialize", undefined, user);
}

const club = await post("/clubs", { name: `시설 점검 운영 검증 ${run}`, membershipPolicy: "OPEN" });
const clubId = club.clubId;
const path = `/clubs/${clubId}`;
const memberPath = `${path}/more/maintenance`;
const adminPath = `${path}/admin/more/maintenance`;

for (const user of [reporter, assignee, viewer]) {
  await post(`${path}/join-requests`, {}, user);
}

await api("GET", memberPath, undefined, owner, 403);

// ROLE_MANAGEMENT is mandatory server-side. Maintenance is the only optional feature enabled.
await put(`${path}/features`, { enabledFeatureKeys: ["FACILITY_MAINTENANCE"] });

const role = (
  await post(`${path}/admin/more/roles`, {
    displayName: "시설 조회 담당",
    positionCode: "MAINTENANCE_VIEWER",
    iconName: "engineering",
    colorHex: "#0053dd",
    featureGrants: [
      {
        featureKey: "FACILITY_MAINTENANCE",
        accessLevel: "VIEWER",
        policyVersion: 1,
        sensitivePermissionKeys: [],
      },
    ],
  })
).position;
const viewerProfile = (await get(`${path}/profile`, viewer)).clubProfile;
const roster = (await get(`${path}/admin/members`)).members;
const viewerMember = roster.find((row) => row.clubProfileId === viewerProfile.clubProfileId);

assert.ok(viewerMember);

await put(`${path}/admin/members/${viewerMember.clubMemberId}/positions`, {
  clubPositionIds: [role.clubPositionId],
});

const features = await get(`${path}/features`);

assert.deepEqual(
  features
    .filter((feature) => feature.enabled && !feature.mandatory)
    .map((feature) => feature.featureKey),
  ["FACILITY_MAINTENANCE"],
);

const feature = features.find((row) => row.featureKey === "FACILITY_MAINTENANCE");

assert.deepEqual(
  [feature.userPath, feature.adminPath],
  [`/clubs/${clubId}/more/maintenance`, `/clubs/${clubId}/admin/more/maintenance`],
);

await api("GET", memberPath, undefined, null, 401);
await api("GET", memberPath, undefined, stranger, 404);
await api("GET", adminPath, undefined, reporter, 403);

const viewerHome = await get(adminPath, viewer);

assert.deepEqual(
  [viewerHome.canViewAdmin, viewerHome.canManage, viewerHome.assignees],
  [true, false, []],
);

const assigneeProfile = (await get(`${path}/profile`, assignee)).clubProfile;
const reporterProfile = (await get(`${path}/profile`, reporter)).clubProfile;
const ownerHome = await get(adminPath);

assert.deepEqual([ownerHome.canViewAdmin, ownerHome.canManage], [true, true]);
assert.ok(ownerHome.assignees.some((row) => row.id === assigneeProfile.clubProfileId));

for (const option of ownerHome.assignees) {
  assert.deepEqual(Object.keys(option).sort(), ["id", "name"]);
}

const facilityBody = {
  name: "활동실 출입문",
  location: "1층 활동실",
  checklist: "경첩 고정, 잠금장치, 개폐 상태",
  inspectionIntervalDays: 30,
  firstInspectionDueDate: today,
  active: true,
  expectedVersion: null,
};

await api("POST", `${adminPath}/facilities`, facilityBody, viewer, 403);

for (const inspectionIntervalDays of [0, 366, 1.5, "30", 2147483648]) {
  await api(
    "POST",
    `${adminPath}/facilities`,
    { ...facilityBody, inspectionIntervalDays },
    owner,
    400,
  );
}

for (const firstInspectionDueDate of ["1999-12-31", "2101-01-01", "2026-02-30"]) {
  await api(
    "POST",
    `${adminPath}/facilities`,
    { ...facilityBody, firstInspectionDueDate },
    owner,
    400,
  );
}

const facility = await post(`${adminPath}/facilities`, facilityBody);

assert.deepEqual(
  [
    facility.nextInspectionDueDate,
    facility.lastInspectedAt,
    facility.inspectionDue,
    facility.inspectionOverdue,
    facility.version,
  ],
  [today, null, true, false, 0],
);

const overdueBody = {
  ...facilityBody,
  name: "샤워실 환기팬",
  firstInspectionDueDate: plusDays(today, -1),
};
const overdueFacility = await post(`${adminPath}/facilities`, overdueBody);

const inspectionPath = (id) => `${adminPath}/facilities/${id}/inspections`;

const ticketPath = (id, admin = true) => `${admin ? adminPath : memberPath}/tickets/${id}`;

const eventPath = (id, admin = true) => `${ticketPath(id, admin)}/events`;

const eventBody = (actionCode, expectedVersion, note, assigneeId = null) => ({
  operationKey: randomUUID(),
  actionCode,
  expectedVersion,
  assigneeId,
  note,
});

const dueHome = await get(adminPath);

assert.deepEqual(
  [dueHome.dueInspectionCount, dueHome.overdueCount, dueHome.pendingCount],
  [2, 1, 2],
);

const privateHome = await get(memberPath, reporter);

assert.deepEqual(
  [
    privateHome.dueInspectionCount,
    privateHome.overdueCount,
    privateHome.pendingCount,
    privateHome.assignees,
  ],
  [0, 0, 0, []],
);

const passBody = {
  operationKey: randomUUID(),
  resultCode: "PASS",
  note: "문 열림과 경첩 고정 정상",
  expectedDueDate: today,
  expectedVersion: 0,
};

await api("POST", inspectionPath(facility.id), passBody, viewer, 403);

const beforePassDate = todayInSeoul();
const pass = await post(inspectionPath(facility.id), passBody);

assert.deepEqual(
  [
    pass.facilityId,
    pass.facilityName,
    pass.checklist,
    pass.resultCode,
    pass.previousDueDate,
    pass.ticketId,
  ],
  [facility.id, facility.name, facilityBody.checklist, "PASS", today, null],
);
assert.ok([plusDays(beforePassDate, 30), plusDays(todayInSeoul(), 30)].includes(pass.nextDueDate));
assert.ok(pass.actorName && pass.inspectedAt);

assertReplay(await post(inspectionPath(facility.id), passBody), pass);
await api(
  "POST",
  inspectionPath(facility.id),
  { ...passBody, note: "기존 작업 번호 내용 변경" },
  owner,
  409,
);
await api(
  "POST",
  inspectionPath(facility.id),
  { ...passBody, operationKey: randomUUID() },
  owner,
  409,
);

assert.equal((await get(inspectionPath(facility.id))).inspections.length, 1);

await api("GET", inspectionPath(facility.id), undefined, reporter, 403);

assert.equal((await get(inspectionPath(facility.id), viewer)).inspections[0].id, pass.id);

// A same-day early recheck can preserve the due date; version must still prevent a stale write.
const earlyBody = {
  ...passBody,
  operationKey: randomUUID(),
  note: "같은 날 조기 재점검",
  expectedDueDate: pass.nextDueDate,
  expectedVersion: 1,
};
const earlyBodies = [earlyBody, { ...earlyBody, operationKey: randomUUID() }];
const earlyAttempts = await Promise.all(
  earlyBodies.map((body) => api("POST", inspectionPath(facility.id), body, owner, null)),
);

assert.deepEqual(earlyAttempts.map((row) => row.status).sort(), [200, 409]);

const earlyWinnerIndex = earlyAttempts.findIndex((row) => row.status === 200);
const early = earlyAttempts[earlyWinnerIndex].data;

assert.equal(early.nextDueDate, pass.nextDueDate);
assert.equal((await get(inspectionPath(facility.id))).facility.version, 2);

await api(
  "POST",
  inspectionPath(facility.id),
  { ...earlyBody, operationKey: randomUUID() },
  owner,
  409,
);
await api(
  "PUT",
  `${adminPath}/facilities/${facility.id}`,
  { ...facilityBody, firstInspectionDueDate: early.nextDueDate, expectedVersion: 1 },
  owner,
  409,
);
assertReplay(await post(inspectionPath(facility.id), earlyBodies[earlyWinnerIndex]), early);

assert.equal((await get(inspectionPath(facility.id))).inspections.length, 2);

const issueBody = {
  operationKey: randomUUID(),
  resultCode: "ISSUE",
  note: "환기팬 회전 불량과 소음",
  expectedDueDate: overdueBody.firstInspectionDueDate,
  expectedVersion: 0,
};
const issue = await post(inspectionPath(overdueFacility.id), issueBody);

assert.ok(issue.ticketId);

const issueTicket = await get(ticketPath(issue.ticketId));

assert.deepEqual(
  [
    issueTicket.ticket.facilityId,
    issueTicket.ticket.description,
    issueTicket.ticket.statusCode,
    issueTicket.ticket.version,
  ],
  [overdueFacility.id, issueBody.note, "RECEIVED", 0],
);
assert.deepEqual(
  issueTicket.events.map((row) => [row.actionCode, row.toStatusCode, row.version]),
  [["REPORT", "RECEIVED", 0]],
);
assert.equal((await post(inspectionPath(overdueFacility.id), issueBody)).ticketId, issue.ticketId);
assert.equal(
  (await get(adminPath)).tickets.length,
  1,
  "점검 재시도로 이상 접수 티켓이 중복되면 안 됩니다.",
);

await post(inspectionPath(overdueFacility.id), {
  operationKey: randomUUID(),
  resultCode: "PASS",
  note: "주변 안전 상태 추가 확인",
  expectedDueDate: issue.nextDueDate,
  expectedVersion: 1,
});

assert.equal(
  (await get(ticketPath(issue.ticketId))).ticket.statusCode,
  "RECEIVED",
  "정상 점검이 미해결 수리 티켓을 종결하면 안 됩니다.",
);

await api("GET", ticketPath(issue.ticketId, false), undefined, reporter, 404);

// Reporter notes are available to that reporter and the current assignee, never unrelated members.
const reportBody = {
  operationKey: randomUUID(),
  facilityId: facility.id,
  title: `비공개 신고 ${run}`,
  description: `신고자 개인 설명 ${run}`,
};
const ticket = await post(`${memberPath}/tickets`, reportBody, reporter);

assert.deepEqual(
  [ticket.statusCode, ticket.version, ticket.mine, ticket.assignedToMe, ticket.assigneeId],
  ["RECEIVED", 0, true, false, null],
);

assertReplay(await post(`${memberPath}/tickets`, reportBody, reporter), ticket);
await api(
  "POST",
  `${memberPath}/tickets`,
  { ...reportBody, description: "같은 번호 다른 설명" },
  reporter,
  409,
);
await api("POST", `${memberPath}/tickets`, reportBody, assignee, 409);

const unrelatedHome = await get(memberPath, assignee);

assert.deepEqual(
  [unrelatedHome.tickets.length, unrelatedHome.pendingCount, unrelatedHome.assignees],
  [0, 0, []],
);
assert.ok(!JSON.stringify(unrelatedHome).includes(reportBody.description));
assert.ok(!JSON.stringify(unrelatedHome).includes(ticket.reporterName));
assert.equal(unrelatedHome.facilities.find((row) => row.id === facility.id).openFaultCount, 1);

await api("GET", ticketPath(ticket.id, false), undefined, assignee, 404);
await api("GET", `${memberPath}?ticketId=${ticket.id}`, undefined, assignee, 404);

assert.equal((await get(ticketPath(ticket.id), viewer)).ticket.id, ticket.id);

await api(
  "POST",
  eventPath(ticket.id),
  eventBody("ASSIGN", 0, "조회자는 배정 불가", assigneeProfile.clubProfileId),
  viewer,
  403,
);
await api("POST", eventPath(ticket.id), eventBody("VERIFY", 0, "조치 전 종결 차단"), owner, 409);
await api(
  "PUT",
  `${adminPath}/facilities/${facility.id}`,
  { ...facilityBody, active: false, expectedVersion: 2 },
  owner,
  409,
);
await api(
  "POST",
  eventPath(ticket.id),
  eventBody("ASSIGN", 0.5, "소수 버전 차단", assigneeProfile.clubProfileId),
  owner,
  400,
);

const assignBody = eventBody("ASSIGN", 0, "시설 담당자 배정", assigneeProfile.clubProfileId);
const assignment = await post(eventPath(ticket.id), assignBody);

assert.deepEqual(
  [
    assignment.actionCode,
    assignment.fromStatusCode,
    assignment.toStatusCode,
    assignment.version,
    assignment.assigneeId,
  ],
  ["ASSIGN", "RECEIVED", "IN_PROGRESS", 1, assigneeProfile.clubProfileId],
);

assertReplay(await post(eventPath(ticket.id), assignBody), assignment);
await api("POST", eventPath(ticket.id), { ...assignBody, operationKey: randomUUID() }, owner, 409);

const assignedDetail = await get(ticketPath(ticket.id, false), assignee);

assert.deepEqual(
  [
    assignedDetail.ticket.mine,
    assignedDetail.ticket.assignedToMe,
    assignedDetail.ticket.description,
  ],
  [false, true, reportBody.description],
);

await api("GET", `${memberPath}?ticketId=${issue.ticketId}`, undefined, assignee, 404);
await api(
  "POST",
  eventPath(ticket.id, false),
  eventBody("CANCEL", 1, "배정 후 신고자 임의 취소"),
  reporter,
  409,
);
await api(
  "POST",
  eventPath(ticket.id, false),
  eventBody("SUBMIT_REPAIR", 1, "담당하지 않은 신고자의 조치"),
  reporter,
  403,
);

const submitBody = eventBody("SUBMIT_REPAIR", 1, "경첩 교체 및 개폐 시험 완료");
const submitted = await post(eventPath(ticket.id, false), submitBody, assignee);

assert.deepEqual([submitted.toStatusCode, submitted.version], ["AWAITING_VERIFICATION", 2]);

assertReplay(await post(eventPath(ticket.id, false), submitBody, assignee), submitted);
await api(
  "POST",
  eventPath(ticket.id),
  eventBody("ASSIGN", 2, "확인 대기에서 재배정 금지", reporterProfile.clubProfileId),
  owner,
  409,
);
await api(
  "POST",
  eventPath(ticket.id, false),
  eventBody("VERIFY", 2, "담당자는 검증 권한 없음"),
  assignee,
  403,
);
await api("POST", eventPath(ticket.id), eventBody("REWORK", 2, ""), owner, 400);

const rework = await post(
  eventPath(ticket.id),
  eventBody("REWORK", 2, "경첩 소음을 다시 확인해주세요"),
);

assert.deepEqual(
  [rework.toStatusCode, rework.version, rework.assigneeId],
  ["IN_PROGRESS", 3, assigneeProfile.clubProfileId],
);

const reassigned = await post(
  eventPath(ticket.id),
  eventBody("ASSIGN", 3, "조치 담당자 변경", reporterProfile.clubProfileId),
);

assert.deepEqual([reassigned.version, reassigned.assigneeId], [4, reporterProfile.clubProfileId]);

const afterReassignment = await get(ticketPath(ticket.id));

await api("POST", eventPath(ticket.id, false), submitBody, assignee, 403);
await api("GET", ticketPath(ticket.id, false), undefined, assignee, 404);

assert.deepEqual(
  (await get(ticketPath(ticket.id))).events,
  afterReassignment.events,
  "이전 담당자의 멱등 재시도가 현재 권한을 우회하면 안 됩니다.",
);

await post(
  eventPath(ticket.id),
  eventBody("ASSIGN", 4, "원 담당자에게 최종 조치 배정", assigneeProfile.clubProfileId),
);
await api(
  "POST",
  eventPath(ticket.id, false),
  eventBody("SUBMIT_REPAIR", 1, "이전 버전에서 제출"),
  assignee,
  409,
);

const parallelSubmits = await Promise.all(
  ["윤활 후 반복 작동 확인", "같은 버전의 다른 조치"].map((note) =>
    api("POST", eventPath(ticket.id, false), eventBody("SUBMIT_REPAIR", 5, note), assignee, null),
  ),
);

assert.deepEqual(parallelSubmits.map((row) => row.status).sort(), [200, 409]);

const awaiting = await get(ticketPath(ticket.id));

assert.deepEqual(
  [awaiting.ticket.statusCode, awaiting.ticket.version, awaiting.events.length],
  ["AWAITING_VERIFICATION", 6, 7],
);

const verification = await post(
  eventPath(ticket.id),
  eventBody("VERIFY", 6, "운영자가 현장에서 복구 확인"),
);

assert.deepEqual([verification.toStatusCode, verification.version], ["RESOLVED", 7]);

const resolved = await get(ticketPath(ticket.id));

assert.equal(resolved.events.length, 8);

assertReplay(await post(eventPath(ticket.id, false), submitBody, assignee), submitted);
assertReplay(await post(`${memberPath}/tickets`, reportBody, reporter), ticket);

assert.deepEqual((await get(ticketPath(ticket.id))).events, resolved.events);
assert.equal((await get(ticketPath(ticket.id))).ticket.version, 7);

await api(
  "POST",
  eventPath(ticket.id),
  eventBody("CANCEL", 7, "해결 후 상태 변경 차단"),
  owner,
  409,
);

const selectedClosed = await get(
  `${memberPath}?ticketId=${ticket.id}&status=RECEIVED&ticketQuery=없는검색어`,
  reporter,
);

assert.deepEqual(
  selectedClosed.tickets.map((row) => [row.id, row.statusCode]),
  [[ticket.id, "RESOLVED"]],
);
assert.equal(selectedClosed.hasMoreTickets, false);

// Being both reporter and assignee must not duplicate the row or pending count.
const ownTicket = await post(
  `${memberPath}/tickets`,
  { ...reportBody, operationKey: randomUUID(), title: "신고와 담당이 같은 회원" },
  reporter,
);

await post(
  eventPath(ownTicket.id),
  eventBody("ASSIGN", 0, "신고자 본인에게 조치 배정", reporterProfile.clubProfileId),
);

const samePersonHome = await get(memberPath, reporter);

assert.deepEqual([samePersonHome.tickets.length, samePersonHome.pendingCount], [1, 1]);
assert.deepEqual(
  [samePersonHome.tickets[0].mine, samePersonHome.tickets[0].assignedToMe],
  [true, true],
);

await post(eventPath(ownTicket.id), eventBody("CANCEL", 1, "담당자 사정으로 운영 종결"));

const cancelTicket = await post(
  `${memberPath}/tickets`,
  { ...reportBody, operationKey: randomUUID(), title: "배정 전 신고 취소" },
  reporter,
);
const cancelBody = eventBody("CANCEL", 0, "신고자가 오인 신고 확인");
const cancellation = await post(eventPath(cancelTicket.id, false), cancelBody, reporter);

assert.deepEqual([cancellation.toStatusCode, cancellation.version], ["CANCELLED", 1]);

assertReplay(await post(eventPath(cancelTicket.id, false), cancelBody, reporter), cancellation);

// Every command kind shares the same club-wide operation key registry.
const beforeCollisionHistory = await get(inspectionPath(facility.id));

await api(
  "POST",
  inspectionPath(facility.id),
  {
    ...passBody,
    operationKey: reportBody.operationKey,
    expectedDueDate: pass.nextDueDate,
    expectedVersion: 2,
  },
  owner,
  409,
);

assert.deepEqual(
  (await get(inspectionPath(facility.id))).inspections,
  beforeCollisionHistory.inspections,
);

await api(
  "POST",
  eventPath(issue.ticketId),
  { ...eventBody("CANCEL", 0, "점검 키를 조치에 재사용"), operationKey: issueBody.operationKey },
  owner,
  409,
);

assert.deepEqual((await get(ticketPath(issue.ticketId))).events, issueTicket.events);

// Cross-facility ISSUE collisions must roll back the losing inspection, date and auto-ticket.
const collisionFacilities = [];

for (const name of ["동시 점검 A", "동시 점검 B"]) {
  collisionFacilities.push(
    await post(`${adminPath}/facilities`, {
      ...facilityBody,
      name,
      firstInspectionDueDate: "2000-01-01",
    }),
  );
}

const collisionInspectionBody = {
  operationKey: randomUUID(),
  resultCode: "ISSUE",
  note: "같은 번호로 동시에 이상 점검 기록",
  expectedDueDate: "2000-01-01",
  expectedVersion: 0,
};
const inspectionAttempts = await Promise.all(
  collisionFacilities.map((row) =>
    api("POST", inspectionPath(row.id), collisionInspectionBody, owner, null),
  ),
);

assert.deepEqual(inspectionAttempts.map((row) => row.status).sort(), [200, 409]);

const inspectionWinnerIndex = inspectionAttempts.findIndex((row) => row.status === 200);
const inspectionLoserIndex = inspectionAttempts.findIndex((row) => row.status === 409);

for (const [index, row] of collisionFacilities.entries()) {
  const inspectionHistory = await get(inspectionPath(row.id));
  const won = index === inspectionWinnerIndex;

  assert.equal(inspectionHistory.inspections.length, won ? 1 : 0);
  assert.equal(inspectionHistory.facility.openFaultCount, won ? 1 : 0);
  assert.equal(inspectionHistory.facility.version, won ? 1 : 0);

  if (!won) {
    assert.deepEqual(
      [
        inspectionHistory.facility.nextInspectionDueDate,
        inspectionHistory.facility.lastInspectedAt,
      ],
      ["2000-01-01", null],
    );
  } else {
    const autoTicket = await get(ticketPath(inspectionAttempts[index].data.ticketId));

    assert.deepEqual([autoTicket.ticket.statusCode, autoTicket.events.length], ["RECEIVED", 1]);
  }
}

assertReplay(
  await post(
    inspectionPath(collisionFacilities[inspectionWinnerIndex].id),
    collisionInspectionBody,
  ),
  inspectionAttempts[inspectionWinnerIndex].data,
);
await api(
  "POST",
  inspectionPath(collisionFacilities[inspectionLoserIndex].id),
  collisionInspectionBody,
  owner,
  409,
);

// Different facility locks must also roll back a conflicting ticket state/version/event.
const collisionTickets = [];

for (const row of collisionFacilities) {
  collisionTickets.push(
    await post(
      `${memberPath}/tickets`,
      {
        ...reportBody,
        operationKey: randomUUID(),
        facilityId: row.id,
        title: `조치 충돌 ${row.name}`,
      },
      reporter,
    ),
  );
}

const collisionEventBody = eventBody("CANCEL", 0, "동일 작업 번호로 다른 티켓 종결");
const eventAttempts = await Promise.all(
  collisionTickets.map((row) => api("POST", eventPath(row.id), collisionEventBody, owner, null)),
);

assert.deepEqual(eventAttempts.map((row) => row.status).sort(), [200, 409]);

const eventWinnerIndex = eventAttempts.findIndex((row) => row.status === 200);
const eventLoserIndex = eventAttempts.findIndex((row) => row.status === 409);
const collisionDetails = await Promise.all(collisionTickets.map((row) => get(ticketPath(row.id))));

for (const [index, detail] of collisionDetails.entries()) {
  assert.deepEqual(
    [detail.ticket.statusCode, detail.ticket.version, detail.events.length],
    index === eventWinnerIndex ? ["CANCELLED", 1, 2] : ["RECEIVED", 0, 1],
  );
}

assertReplay(
  await post(eventPath(collisionTickets[eventWinnerIndex].id), collisionEventBody),
  eventAttempts[eventWinnerIndex].data,
);
await api("POST", eventPath(collisionTickets[eventLoserIndex].id), collisionEventBody, owner, 409);

for (const [index, row] of collisionTickets.entries()) {
  assert.deepEqual(await get(ticketPath(row.id)), collisionDetails[index]);
}

// Facility edits preserve old inspection snapshots and closed repair histories.
const editedFacility = await put(`${adminPath}/facilities/${facility.id}`, {
  ...facilityBody,
  name: "활동실 출입문 새 이름",
  checklist: "새 점검표",
  firstInspectionDueDate: pass.nextDueDate,
  active: false,
  expectedVersion: 2,
});

assert.equal(editedFacility.lastInspectedAt, early.inspectedAt);
assert.equal(editedFacility.version, 3);

const inactiveHistory = await get(inspectionPath(facility.id));

assert.deepEqual(inactiveHistory.inspections, beforeCollisionHistory.inspections);
assert.ok(!(await get(memberPath, reporter)).facilities.some((row) => row.id === facility.id));

await api(
  "POST",
  `${memberPath}/tickets`,
  { ...reportBody, operationKey: randomUUID() },
  reporter,
  409,
);
await api(
  "POST",
  inspectionPath(facility.id),
  {
    ...passBody,
    operationKey: randomUUID(),
    expectedDueDate: pass.nextDueDate,
    expectedVersion: 3,
  },
  owner,
  409,
);

assert.deepEqual((await get(ticketPath(ticket.id))).events, resolved.events);

const otherClub = await post("/clubs", { name: `시설 경계 검증 ${run}`, membershipPolicy: "OPEN" });
const otherRoot = `/clubs/${otherClub.clubId}`;
const otherAdminPath = `${otherRoot}/admin/more/maintenance`;

await put(`${otherRoot}/features`, { enabledFeatureKeys: ["FACILITY_MAINTENANCE"] });
await post(`${otherRoot}/join-requests`, {}, stranger);

const foreignProfile = (await get(`${otherRoot}/profile`, stranger)).clubProfile;

await api("GET", `${otherAdminPath}/tickets/${ticket.id}`, undefined, owner, 404);
await api("GET", `${otherAdminPath}/facilities/${facility.id}/inspections`, undefined, owner, 404);
await api(
  "POST",
  `${otherAdminPath}/tickets/${ticket.id}/events`,
  eventBody("CANCEL", 7, "다른 모임 티켓 조치"),
  owner,
  404,
);
await api(
  "POST",
  eventPath(issue.ticketId),
  eventBody("ASSIGN", 0, "다른 모임 회원 배정", foreignProfile.clubProfileId),
  owner,
  404,
);
await put(`${path}/admin/members/${viewerMember.clubMemberId}/status`, {
  membershipStatus: "DORMANT",
});
await api(
  "POST",
  eventPath(issue.ticketId),
  eventBody("ASSIGN", 0, "휴면 회원 배정 차단", viewerProfile.clubProfileId),
  owner,
  409,
);

assert.ok(!(await get(adminPath)).assignees.some((row) => row.id === viewerProfile.clubProfileId));

await put(`${path}/admin/members/${viewerMember.clubMemberId}/status`, {
  membershipStatus: "ACTIVE",
});

const otherFacility = await post(`${otherAdminPath}/facilities`, facilityBody);
const otherPass = await post(
  `${otherAdminPath}/facilities/${otherFacility.id}/inspections`,
  passBody,
);

assert.equal(
  otherPass.facilityId,
  otherFacility.id,
  "같은 UUID를 다른 모임에서 사용하는 것은 독립 작업입니다.",
);
assert.deepEqual((await get(ticketPath(ticket.id))).events, resolved.events);

await put(`${path}/features`, { enabledFeatureKeys: [] });

for (const target of [memberPath, adminPath, ticketPath(ticket.id), inspectionPath(facility.id)]) {
  await api("GET", target, undefined, owner, 403);
}

await api("POST", `${memberPath}/tickets`, reportBody, reporter, 403);
await api("POST", eventPath(ticket.id, false), submitBody, assignee, 403);
await api("POST", inspectionPath(facility.id), passBody, owner, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["FACILITY_MAINTENANCE"] });

assert.deepEqual((await get(ticketPath(ticket.id))).events, resolved.events);
assert.deepEqual(
  (await get(inspectionPath(facility.id))).inspections,
  beforeCollisionHistory.inspections,
);

const more = await get(`${path}/more/summary`);

assert.ok(more.features.some((row) => row.featureKey === "FACILITY_MAINTENANCE"));

console.log(
  JSON.stringify(
    {
      result: "PASS",
      requests,
      clubId,
      facilityId: facility.id,
      resolvedTicketId: ticket.id,
      inspectionTicketId: issue.ticketId,
      owner,
      reporter,
      assignee,
      viewer,
      inspectionCollisionStatuses: inspectionAttempts.map((row) => row.status),
      eventCollisionStatuses: eventAttempts.map((row) => row.status),
    },
    null,
    2,
  ),
);
