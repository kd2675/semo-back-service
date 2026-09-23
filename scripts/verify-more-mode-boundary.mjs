// Runs only against the disposable memory-H2 journey server. No production JWT assertions.
import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";

assert.equal(
  (await (await fetch(`${base}/__journey-fixture`)).json()).fixture,
  "semo-disposable-h2",
);

const owner = "semo-journey-owner",
  member = `more-member-${Date.now()}`;
let requests = 0;

async function api(method, path, body, user = owner, status = 200) {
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

  assert.equal(response.status, status, `${method} ${path}: ${JSON.stringify(result)}`);

  return result.data;
}

for (const user of [owner, member]) {
  await api("POST", "/profile/initialize", undefined, user);
}

const club = await api("POST", "/clubs", {
  name: "더보기 모드 분리 검증",
  activityCategory: "OTHER",
  visibilityStatus: "PUBLIC",
  membershipPolicy: "OPEN",
});
const path = `/clubs/${club.clubId}`;
const tools = [
  ["EQUIPMENT_RENTAL", "equipment"],
  ["SPACE_RESERVATION", "reservations"],
  ["DOCUMENT_LIBRARY", "documents"],
  ["GROUP_BUY", "group-buy"],
  ["LOST_FOUND", "lost-found"],
  ["CONSUMABLE_STOCK", "consumables"],
  ["FACILITY_MAINTENANCE", "maintenance"],
  ["SHIFT_DUTY", "duties"],
  ["CARPOOL", "carpool"],
  ["MENTORING", "mentoring"],
  ["MEMBERSHIP_BENEFIT", "benefits"],
  ["SPONSORSHIP", "sponsorships"],
  ["VOLUNTEER_HOURS", "volunteer-hours"],
  ["LOCKER_ALLOCATION", "lockers"],
  ["ACTIVITY_QUALIFICATION", "qualifications"],
];

await api("PUT", `${path}/features`, {
  enabledFeatureKeys: ["ROLE_MANAGEMENT", "TODO", ...tools.map(([key]) => key)],
});
await api("POST", `${path}/join-requests`, {}, member);

for (const [, slug] of tools) {
  const userHome = await api("GET", `${path}/more/${slug}`);

  assert.equal(
    userHome.canManage,
    false,
    `${slug}: administrator's user screen must not become management`,
  );

  const adminHome = await api("GET", `${path}/admin/more/${slug}`);

  assert.equal(adminHome.canManage, true, `${slug}: operator must retain management`);

  await api("GET", `${path}/more/${slug}`, undefined, member);
  await api("GET", `${path}/admin/more/${slug}`, undefined, member, 403);
}

const role = await api("POST", `${path}/admin/more/roles`, {
  displayName: "공지관리인",
  positionCode: "NOTICE_KEEPER",
  description: "공지와 기록 정리",
  iconName: "badge",
  colorHex: "#0053dd",
  featureGrants: [
    { featureKey: "TODO", accessLevel: "OPERATOR", policyVersion: 1, sensitivePermissionKeys: [] },
  ],
});
const positionId = role.position.clubPositionId;
const roster = await api("GET", `${path}/admin/members`);
const assignee = roster.members.find((item) => item.displayName === member);
const changes = [
  { clubMemberId: assignee.clubMemberId, addPositionIds: [positionId], removePositionIds: [] },
];
const preview = await api("POST", `${path}/admin/more/roles/assignments/preview`, { changes });

await api("PUT", `${path}/admin/more/roles/assignments`, { changes, revision: preview.revision });

const mine = await api("GET", `${path}/more/roles`, undefined, member);

assert.equal(mine.positions.length, 1);
assert.equal(mine.canManageWork, false);
assert.equal(mine.admin, false);
assert.equal((await api("GET", `${path}/more/roles`)).positions.length, 0);

await api("GET", `${path}/more/roles?positionId=${positionId}`, undefined, owner, 403);

const administrative = await api(
  "GET",
  `${path}/admin/more/roles/activity?positionId=${positionId}`,
);

assert.equal(administrative.canManageWork, true);
assert.equal(administrative.admin, true);

await api("GET", `${path}/admin/more/roles/activity`, undefined, member, 403);

const task = await api("POST", `${path}/admin/more/roles/${positionId}/todos`, {
  title: "다음 공지 확인",
  description: "사용자는 수행하고 운영자는 등록합니다.",
});
const ownWork = await api("GET", `${path}/more/roles`, undefined, member);

assert.equal(
  ownWork.work.find((item) => item.id === task).targetPath,
  `${path}/more/todos#todo-${task}`,
);

const summary = await api("GET", `${path}/more/summary`, undefined, member);

assert.equal(summary.fullAdmin, false);
assert.ok(summary.adminToolFeatureKeys.includes("TODO"));

await api("GET", `${path}/admin/more/todos`, undefined, member);
console.log(
  JSON.stringify({ passed: true, requests, clubId: club.clubId, positionId, owner, member, task }),
);
