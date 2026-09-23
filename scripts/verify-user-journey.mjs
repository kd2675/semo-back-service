/** Run only against `:semo-back-service:journeyServer` (disposable local H2, test identity headers).
 * This verifies real HTTP, authorization and persistence, not production JWT or MySQL behavior.
 */
import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";
const runId = Date.now();
const owner = "semo-journey-owner";
const member = `journey-member-${runId}`;
const outsider = `journey-outsider-${runId}`;
let requests = 0;
const durations = [];

async function request(method, path, user = owner, body, status = 200) {
  const start = performance.now();
  const response = await fetch(`${base}${path}`, {
    method,
    headers: {
      "Content-Type": "application/json",
      ...(user
        ? {
            "X-User-Key": user,
            "X-User-Name": user,
            "X-User-Role": "USER",
          }
        : {}),
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(15000),
  });

  requests++;
  durations.push(Math.round(performance.now() - start));

  const envelope = await response.json();

  assert.equal(response.status, status, `${method} ${path}: ${JSON.stringify(envelope)}`);
  assert.equal(envelope.success, status < 400, `${method} ${path}: response envelope`);

  if (status >= 400) {
    assert.equal(typeof envelope.message, "string");
  }

  return envelope.data;
}

const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(
  (await fixture.json()).fixture,
  "semo-disposable-h2",
  "Refusing to write outside the disposable journey server",
);

for (const user of [owner, member, outsider]) {
  await request("POST", "/profile/initialize", user);
}

const club = await request("POST", "/clubs", owner, {
  name: `Journey ${runId}`,
  activityCategory: "OTHER",
  visibilityStatus: "PUBLIC",
  membershipPolicy: "OPEN",
});
const path = `/clubs/${club.clubId}`;
let setup = await request("GET", `${path}/admin/setup`);

assert.deepEqual(
  setup.steps.map((step) => step.key),
  ["FEATURES", "MEMBERS"],
);

await request("GET", `${path}/admin/setup`, null, undefined, 401);
await request("PUT", `${path}/admin/setup`, owner, { starterKey: "" }, 400);
await request("PUT", `${path}/admin/setup`, owner, { starterKey: "UNSUPPORTED" }, 400);
await request("GET", `${path}/admin/setup`, outsider, undefined, 404);

// Concurrent additive updates must keep every chosen feature, even when a smaller starter wins last.
await Promise.all(
  ["BASIC", "OPERATIONS", "REGULAR"].map((starterKey) =>
    request("PUT", `${path}/admin/setup`, owner, { starterKey }),
  ),
);
setup = await request("GET", `${path}/admin/setup`);

const enabled = setup.features
  .filter((feature) => feature.enabled)
  .map((feature) => feature.featureKey)
  .sort();

assert.ok(
  ["NOTICE", "SCHEDULE_MANAGE", "TODO", "FINANCE", "DECISION_LOG", "POLL", "ATTENDANCE"].every(
    (key) => enabled.includes(key),
  ),
);

const repeated = await request("PUT", `${path}/admin/setup`, owner, { starterKey: "BASIC" });

assert.deepEqual(
  repeated.features
    .filter((feature) => feature.enabled)
    .map((feature) => feature.featureKey)
    .sort(),
  enabled,
);

const noticeBody = {
  title: "첫 공지",
  content: "함께 지킬 약속",
  postToBoard: true,
  postToCalendar: false,
};
const notice = await request("POST", `${path}/board/notices`, owner, noticeBody);

assert.ok(
  (await request("GET", `${path}/admin/setup`)).steps.find((step) => step.key === "NOTICE")
    .completed,
);
assert.equal(
  (await request("GET", `${path}/board/notices/${notice.noticeId}`)).title,
  noticeBody.title,
);

await request("DELETE", `${path}/board/notices/${notice.noticeId}`);

assert.equal(
  (await request("GET", `${path}/admin/setup`)).steps.find((step) => step.key === "NOTICE")
    .completed,
  false,
);

await request("POST", `${path}/board/notices`, owner, noticeBody);

const date = new Date(Date.now() + 86400000).toISOString().slice(0, 10);
const eventBody = {
  title: "첫 정기 모임",
  startDate: date,
  startTime: "10:00",
  endTime: "12:00",
  locationLabel: "모임 공간",
  participationEnabled: true,
  feeRequired: false,
  postToBoard: true,
  postToCalendar: true,
};
const event = await request("POST", `${path}/schedule/events`, owner, eventBody);

assert.ok(
  (await request("GET", `${path}/admin/setup`)).steps.find((step) => step.key === "SCHEDULE")
    .completed,
);

const oldEvent = await request("POST", `${path}/schedule/events`, owner, {
  ...eventBody,
  title: "지난 모임의 후속 준비",
  startDate: new Date(Date.now() - 60 * 86400000).toISOString().slice(0, 10),
  postToBoard: false,
});

assert.equal(
  (await request("GET", `${path}/admin/more/todos`)).scheduleOptions.some(
    (option) => option.eventId === oldEvent.eventId,
  ),
  false,
);
assert.ok(
  (
    await request("GET", `${path}/admin/more/todos?includeScheduleEventId=${oldEvent.eventId}`)
  ).scheduleOptions.some((option) => option.eventId === oldEvent.eventId),
);

await request("POST", `${path}/join-requests`, member, {});
await request("GET", `${path}/admin/setup`, member, undefined, 403);
await request("PUT", `${path}/admin/setup`, member, { starterKey: "OPERATIONS" }, 403);
await request("POST", `${path}/board/notices`, member, noticeBody, 403);

const todos = await request("GET", `${path}/admin/more/todos`);
const assigned = todos.availableMembers.find((item) => item.memberDisplayName === member);

assert.ok(assigned, "new member is available for assignment");

const todoBody = {
  title: "첫 모임 준비",
  description: "일정에서 이어지는 준비 업무",
  todoType: "OPERATIONS",
  assignmentMode: "DIRECT_ASSIGN",
  assignedClubProfileIds: [assigned.clubProfileId],
  priorityCode: "NORMAL",
  recurrenceFrequency: "NONE",
  linkedScheduleEventId: event.eventId,
};
const todo = await request("POST", `${path}/admin/more/todos`, owner, todoBody);

assert.equal(todo.linkedScheduleEventId, event.eventId);
assert.equal(
  (await request("GET", `${path}/more/todos`, member)).myTodos.find(
    (item) => item.todoItemId === todo.todoItemId,
  ).canComplete,
  true,
);

await request("POST", `${path}/more/todos/${todo.todoItemId}/complete`, member);

assert.equal(
  (await request("GET", `${path}/admin/more/todos`)).items.find(
    (item) => item.todoItemId === todo.todoItemId,
  ).statusCode,
  "COMPLETED",
);

const center = await request("GET", `${path}/admin/more/decisions`);
const decider = center.memberOptions.find((item) => item.displayName === owner);
const decision = await request("POST", `${path}/admin/more/decisions/records`, owner, {
  recordType: "DECISION",
  visibilityScope: "MEMBERS",
  title: "다음 모임 운영 결정",
  decisionContent: "준비 업무를 함께 나눕니다.",
  deciderClubProfileIds: [decider.clubProfileId],
  participantClubProfileIds: [],
  relatedResources: [],
  followUpTodoItemIds: [todo.todoItemId],
});

await request("PUT", `${path}/admin/more/decisions/records/${decision.decisionRecordId}/confirm`);

assert.equal(
  (
    await request(
      "GET",
      `${path}/admin/more/todos?includeDecisionRecordId=${decision.decisionRecordId}`,
    )
  ).decisionOptions.filter((option) => option.decisionRecordId === decision.decisionRecordId)
    .length,
  1,
);

const followUp = await request("POST", `${path}/admin/more/todos`, owner, {
  ...todoBody,
  title: "결정에 따른 후속 업무",
  linkedDecisionRecordId: decision.decisionRecordId,
});

assert.equal(followUp.linkedDecisionRecordId, decision.decisionRecordId);

const publicDecision = (await request("GET", `${path}/more/decisions`, member)).records[0];

assert.equal(publicDecision.statusCode, "CONFIRMED");
assert.deepEqual(publicDecision.followUpSummary, {
  totalCount: 2,
  completedCount: 1,
  overdueCount: 0,
});
assert.equal(publicDecision.decisionContent, "준비 업무를 함께 나눕니다.");

const other = await request("POST", "/clubs", owner, {
  name: "다른 모임 경계 검증",
  activityCategory: "OTHER",
  visibilityStatus: "PRIVATE",
  membershipPolicy: "OPEN",
});

await request("PUT", `/clubs/${other.clubId}/admin/setup`, owner, { starterKey: "OPERATIONS" });

const foreignOptions = await request(
  "GET",
  `/clubs/${other.clubId}/admin/more/todos?includeScheduleEventId=${event.eventId}&includeDecisionRecordId=${decision.decisionRecordId}`,
);

assert.deepEqual([foreignOptions.scheduleOptions, foreignOptions.decisionOptions], [[], []]);

await request(
  "POST",
  `/clubs/${other.clubId}/admin/more/todos`,
  owner,
  {
    ...todoBody,
    assignedClubProfileIds: [],
    assignmentMode: "OPEN_SUPPORT",
  },
  400,
);
await request("POST", `${path}/admin/more/todos`, owner, { ...todoBody, title: "" }, 400);

await request("PUT", `${path}/features`, owner, {
  enabledFeatureKeys: enabled.filter((key) => key !== "TODO"),
});
await request("GET", `${path}/more/todos`, member, undefined, 403);

assert.equal(
  (await request("GET", `${path}/more/decisions`, member)).records[0].followUpSummary,
  null,
);

await request("PUT", `${path}/admin/setup`, owner, { starterKey: "OPERATIONS" });

assert.ok(
  (await request("GET", `${path}/admin/more/todos`)).items.some(
    (item) => item.todoItemId === followUp.todoItemId,
  ),
);

setup = await request("GET", `${path}/admin/setup`);

assert.equal(setup.completedCount, setup.totalCount);

const summary = await request("GET", `${path}/more/summary`, member);

assert.deepEqual(
  summary.features.map((feature) => feature.featureKey).sort(),
  setup.features.map((feature) => feature.featureKey).sort(),
);
assert.equal(summary.fullAdmin, false);

durations.sort((a, b) => a - b);
console.log(
  JSON.stringify(
    {
      passed: true,
      requests,
      clubId: club.clubId,
      setup: `${setup.completedCount}/${setup.totalCount}`,
      medianMs: durations[Math.floor(durations.length / 2)],
      p95Ms: durations[Math.floor(durations.length * 0.95)],
      coverage: [
        "create",
        "concurrent-additive-setup",
        "idempotence",
        "notice-create-delete",
        "schedule",
        "join",
        "member-denial",
        "schedule-todo-complete",
        "decision-follow-up",
        "cross-club-denial",
        "feature-disable-restore",
      ],
    },
    null,
    2,
  ),
);
