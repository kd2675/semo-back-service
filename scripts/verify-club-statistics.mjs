/** Real HTTP checks and browser data in the explicitly identified, disposable H2 only. */
import assert from "node:assert/strict";
import { writeFile } from "node:fs/promises";

const base = "http://127.0.0.1:30280/api/semo/v1";
const marker = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(
  (await marker.json()).fixture,
  "semo-disposable-h2",
  "Refusing to write outside disposable H2",
);

const run = Date.now();
const owner = "semo-statistics-owner";
const member = `statistics-member-${run}`;
const outsider = `statistics-outsider-${run}`;
let requests = 0;

async function request(method, path, user = owner, body, status = 200) {
  const response = await fetch(`${base}${path}`, {
    method,
    signal: AbortSignal.timeout(15000),
    headers: {
      "Content-Type": "application/json",
      ...(user ? { "X-User-Key": user, "X-User-Name": user, "X-User-Role": "USER" } : {}),
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  });

  requests++;

  const result = await response.json();

  assert.equal(response.status, status, `${method} ${path}: ${JSON.stringify(result)}`);
  assert.equal(result.success, status < 400);

  if (method === "GET" && path.includes("/admin/statistics") && status === 200) {
    assert.match(response.headers.get("cache-control"), /no-store/);
  }

  return result.data;
}

const date = (offset) => {
  const today = new Intl.DateTimeFormat("en-CA", {
    timeZone: "Asia/Seoul",
    year: "numeric",
    month: "2-digit",
    day: "2-digit",
  }).format(new Date());

  return new Date(Date.parse(`${today}T00:00:00Z`) + offset * 86400000).toISOString().slice(0, 10);
};

for (const user of [owner, member, outsider]) {
  await request("POST", "/profile/initialize", user);
}

const club = await request("POST", "/clubs", owner, {
  name: `토요일의 러닝 · 통계 ${run}`,
  summary: "작은 기록이 모여 함께 성장하는 모임",
  description: "주말마다 달리고, 경험을 나누는 우리 모임",
  activityCategory: "SPORTS",
  activityTags: ["RUNNING"],
  membershipPolicy: "OPEN",
  visibilityStatus: "PUBLIC",
});
const path = `/clubs/${club.clubId}`;
const stats = `${path}/admin/statistics`;
const empty = await request("GET", stats);

assert.deepEqual(
  [empty.period.days, empty.period.to, empty.daily.length, empty.successfulActivities.current],
  [30, date(-1), 30, 0],
);

await request("GET", stats, null, undefined, 401);
await request("GET", stats, outsider, undefined, 404);
await request("POST", `${path}/join-requests`, member, {});
await request("GET", stats, member, undefined, 403);

for (const starterKey of ["OPERATIONS", "REGULAR"]) {
  await request("PUT", `${path}/admin/setup`, owner, { starterKey });
}

const members = (await request("GET", `${path}/admin/more/todos`)).availableMembers;
const assigned = members.find((item) => item.memberDisplayName === member);

assert.ok(assigned);

for (const offset of [-2, -8, -34]) {
  const event = await request("POST", `${path}/schedule/events`, owner, {
    title: "함께 달리는 토요일",
    startDate: date(offset),
    startTime: "10:00",
    endTime: "12:00",
    locationLabel: "모임 공간",
    participationEnabled: true,
    feeRequired: false,
    postToBoard: false,
    postToCalendar: true,
  });

  await request("PUT", `${path}/schedule/events/${event.eventId}/participation`, member, {
    participationStatus: "GOING",
  });
  await request(
    "PUT",
    `${path}/schedule/events/${event.eventId}/attendance/${assigned.clubProfileId}`,
    owner,
    { attendanceStatus: offset === -8 ? "LATE" : "PRESENT" },
  );
}

const todoBody = {
  title: "다음 러닝 코스 정리",
  description: "모임 준비",
  todoType: "OPERATIONS",
  assignmentMode: "DIRECT_ASSIGN",
  assignedClubProfileIds: [assigned.clubProfileId],
  priorityCode: "NORMAL",
  recurrenceFrequency: "NONE",
  dueAt: `${date(-1)}T12:00:00`,
};
const completed = await request("POST", `${path}/admin/more/todos`, owner, todoBody);

await request("POST", `${path}/more/todos/${completed.todoItemId}/complete`, member);
await request("POST", `${path}/admin/more/todos`, owner, {
  ...todoBody,
  title: "다음 모임 장소 확인",
});

const obligation = await request("POST", `${path}/admin/more/finance/obligations`, owner, {
  title: "9월 모임 운영비",
  amount: 15000,
  dueAt: `${date(-1)}T18:00:00`,
  targetScopeCode: "ALL_ACTIVE_MEMBERS",
  recurrenceFrequency: "NONE",
});
const payments = (
  await request("GET", `${path}/admin/more/finance/obligations/${obligation.obligationId}/payments`)
).payments;

assert.equal(payments.length, 2);

await request(
  "PATCH",
  `${path}/admin/more/finance/payments/${payments[0].paymentId}/status`,
  owner,
  { paymentStatusCode: "PAID" },
);

const history = await fetch(`${base}/__journey-fixture/statistics/${club.clubId}`, {
  method: "POST",
  headers: { "X-Journey-Fixture": "semo-disposable-h2", "X-User-Key": owner },
  signal: AbortSignal.timeout(10000),
});

assert.equal(history.status, 200);
assert.equal((await history.json()).fixture, "semo-disposable-h2");

requests++;

for (const days of [7, 30, 90]) {
  const data = await request("GET", `${stats}?days=${days}`);

  assert.equal(data.daily.length, days);
  assert.ok(data.successfulActivities.current > 5, "Full period, not a five-row feed");
  assert.equal(
    data.daily.reduce((sum, point) => sum + point.activities, 0),
    data.successfulActivities.current,
  );
  assert.equal(
    data.daily.reduce((sum, point) => sum + point.previousActivities, 0),
    data.successfulActivities.previous,
  );
  assert.equal(data.recordedMembers.current, 2);
  assert.equal(data.members.active, 2);
  assert.equal(data.tasks.completed.current, 1);
  assert.equal(data.tasks.overdue, 1);
  assert.equal(data.finance[0].collected, 15000);
  assert.equal(data.finance[0].pendingAmount, 15000);
  assert.equal(data.finance[0].overdueCount, 1);
  assert.equal(data.schedule.started.current, days === 7 ? 1 : days === 30 ? 2 : 3);
  assert.equal(data.attendance.present, days === 90 ? 2 : 1);
  assert.equal(data.attendance.late, days === 7 ? 0 : 1);
}

for (const query of [
  "days=365",
  "days=0",
  "days=garbage",
  "endDate=2026-02-30",
  `endDate=${date(0)}`,
  "endDate=1899-12-31",
]) {
  await request("GET", `${stats}?${query}`, owner, undefined, 400);
}

const previous = await request("GET", `${stats}?days=7&endDate=${date(-15)}`);

assert.equal(previous.period.to, date(-15));
assert.equal(previous.members.active, 2, "Current membership is independent of selected history");
assert.equal(previous.tasks.completed.current, 0);

await request("PATCH", `${path}/admin/settings`, owner, { membershipPolicy: "APPROVAL" });

const pending = await request("POST", `${path}/join-requests`, outsider, {
  requestMessage: "다음 모임에 함께하고 싶어요.",
});

assert.equal(pending.joinStatus, "PENDING");

const report = await request("GET", stats);

assert.equal(report.pendingJoinRequests, 1);

await request("PUT", `${path}/features`, owner, {
  enabledFeatureKeys: report.enabledFeatures.filter(
    (key) => !["TODO", "FINANCE", "ATTENDANCE"].includes(key),
  ),
});

const disabled = await request("GET", stats);

assert.deepEqual([disabled.tasks, disabled.finance, disabled.attendance], [null, null, null]);
assert.ok(disabled.schedule);

await request("PUT", `${path}/features`, owner, { enabledFeatureKeys: report.enabledFeatures });

const other = await request("POST", "/clubs", owner, { name: `다른 통계 모임 ${run}` });

assert.equal(
  (await request("GET", `/clubs/${other.clubId}/admin/statistics`)).successfulActivities.current,
  0,
);

const result = { fixture: "semo-disposable-h2", requests, clubId: club.clubId, owner, report };

if (process.argv[2]) {
  await writeFile(process.argv[2], JSON.stringify(result, null, 2));
}

console.log(
  JSON.stringify(
    {
      passed: true,
      requests,
      clubId: club.clubId,
      owner,
      successfulActivities: report.successfulActivities,
    },
    null,
    2,
  ),
);
