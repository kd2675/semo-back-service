import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";

assert.equal(
  (await (await fetch(`${base}/__journey-fixture`)).json()).fixture,
  "semo-disposable-h2",
);

const owner = "semo-journey-owner";
const next = `position-successor-${Date.now()}`;
let requests = 0;

async function api(method, path, body, user = owner, expected = 200) {
  const response = await fetch(base + path, {
    method,
    headers: {
      "Content-Type": "application/json",
      "X-User-Key": user,
      "X-User-Name": user,
      "X-User-Role": "USER",
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(15000),
  });
  const result = await response.json();

  requests++;

  assert.equal(response.status, expected, `${method} ${path}: ${JSON.stringify(result)}`);

  return result.data;
}

for (const user of [owner, next]) {
  await api("POST", "/profile/initialize", undefined, user);
}

const club = await api("POST", "/clubs", {
  name: `직책 운영 검증 ${Date.now()}`,
  activityCategory: "OTHER",
  visibilityStatus: "PUBLIC",
  membershipPolicy: "OPEN",
});
const path = `/clubs/${club.clubId}`;

await api("PUT", `${path}/features`, { enabledFeatureKeys: ["ROLE_MANAGEMENT", "TODO", "NOTICE"] });
await api("POST", `${path}/join-requests`, {}, next);

const roster = await api("GET", `${path}/admin/members`);
const ownerMember = roster.members.find((m) => m.displayName === owner);
const nextMember = roster.members.find((m) => m.displayName === next);

assert.ok(ownerMember && nextMember);

const role = await api("POST", `${path}/admin/more/roles`, {
  displayName: "총무",
  positionCode: "TREASURER",
  description: "월말 수납 확인과 정산 자료 정리",
  iconName: "badge",
  colorHex: "#0053dd",
  featureGrants: [],
});
const positionId = role.position.clubPositionId;

async function assign(changes) {
  const preview = await api("POST", `${path}/admin/more/roles/assignments/preview`, { changes });

  await api("PUT", `${path}/admin/more/roles/assignments`, { changes, revision: preview.revision });
}

await assign([
  { clubMemberId: ownerMember.clubMemberId, addPositionIds: [positionId], removePositionIds: [] },
]);

const completed = await api("POST", `${path}/admin/more/roles/${positionId}/todos`, {
  title: "전임자가 마친 8월 마감",
  description: "8월 수납을 확인했습니다",
});

await api("POST", `${path}/more/todos/${completed}/complete`);

const pending = await api("POST", `${path}/admin/more/roles/${positionId}/todos`, {
  title: "이어서 할 9월 마감",
  description: "9월 수납 내역을 대조하고 누락된 자료를 확인하세요",
});

await assign([
  { clubMemberId: ownerMember.clubMemberId, addPositionIds: [], removePositionIds: [positionId] },
  { clubMemberId: nextMember.clubMemberId, addPositionIds: [positionId], removePositionIds: [] },
]);

let workspace = await api("GET", `${path}/more/roles?positionId=${positionId}`, undefined, next);

assert.ok(workspace.activities.some((a) => a.action === "completeTodo" && a.actorName === owner));
assert.ok(workspace.work.some((t) => t.id === pending && t.status === "OPEN"));

const myTodos = await api("GET", `${path}/more/todos`, undefined, next);

assert.ok(
  myTodos.myTodos.some(
    (t) => t.todoItemId === pending && t.canComplete && t.responsiblePositionId === positionId,
  ),
);

await api("POST", `${path}/more/todos/${pending}/complete`, undefined, owner, 403);
await api("POST", `${path}/more/todos/${pending}/complete`, undefined, next);
workspace = await api("GET", `${path}/more/roles?positionId=${positionId}`, undefined, next);

assert.ok(workspace.activities.some((a) => a.action === "completeTodo" && a.actorName === next));

const openForBrowser = await api("POST", `${path}/admin/more/roles/${positionId}/todos`, {
  title: "다음 달 정산 준비",
  description: "신규 총무가 이어서 처리할 업무입니다",
});
const history = await api("GET", `${path}/more/roles/${positionId}/history`, undefined, next);

assert.ok(history.items.some((item) => item.id === completed));

const previousWork = await api(
  "GET",
  `${path}/more/roles/${positionId}/todos/${completed}`,
  undefined,
  next,
);

assert.equal(previousWork.canComplete, false);
assert.equal(previousWork.status, "COMPLETED");

const detail = await api(
  "GET",
  `${path}/more/roles/${positionId}/todos/${openForBrowser}`,
  undefined,
  next,
);

assert.equal(detail.canComplete, true);
assert.ok(workspace.activities.some((item) => item.targetPath?.includes(`todoId=${completed}`)));

await api("GET", `${path}/more/roles/${positionId}/history`, undefined, owner, 403);
await api("GET", `${path}/more/roles/${positionId}/todos/${completed}`, undefined, owner, 403);

const registered = await api("POST", `${path}/admin/more/todos`, {
  title: "매월 자료 확인",
  description: "기존 기록을 읽고 이번 달 내용을 대조합니다.",
  todoType: "OPERATIONS",
  assignmentMode: "DIRECT_ASSIGN",
  assignedClubProfileIds: [],
  responsiblePositionId: positionId,
  dueAt: "2027-01-31T18:00:00",
  recurrenceFrequency: "MONTHLY",
  recurrenceInterval: 1,
});

assert.equal(registered.responsiblePositionId, positionId);
assert.equal(registered.recurrenceFrequency, "MONTHLY");

const options = await api("GET", `${path}/admin/more/todos`);

assert.ok(options.availablePositions.some((item) => item.id === positionId));

console.log(
  JSON.stringify({
    passed: true,
    requests,
    clubId: club.clubId,
    positionId,
    completed,
    pending,
    openForBrowser,
    successor: next,
  }),
);
