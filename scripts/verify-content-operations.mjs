import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";

assert.equal(
  (await (await fetch(`${base}/__journey-fixture`)).json()).fixture,
  "semo-disposable-h2",
);

let checks = 0;

const dateAfter = (days) =>
  new Date(Date.now() + (days * 24 + 9) * 60 * 60 * 1000).toISOString().slice(0, 10);

async function request(path, method = "GET", body, user = "semo-journey-owner", expected = 200) {
  const response = await fetch(base + path, {
    method,
    headers: {
      "Content-Type": "application/json",
      "X-User-Key": user,
      "X-User-Name": user,
      "X-User-Role": "USER",
    },
    body: body === undefined ? undefined : JSON.stringify(body),
  });
  const result = await response.json();

  assert.equal(response.status, expected, `${method} ${path}: ${JSON.stringify(result)}`);

  checks++;

  return result.data;
}

for (const user of ["semo-journey-owner", "content-member", "content-outsider"]) {
  await request("/profile/initialize", "POST", {}, user);
}

const club = await request("/clubs", "POST", {
  name: "운영 분리 검증 모임",
  membershipPolicy: "OPEN",
});
const path = `/clubs/${club.clubId}`;

await request(`${path}/features`, "PUT", {
  enabledFeatureKeys: ["NOTICE", "SCHEDULE_MANAGE", "POLL", "ATTENDANCE", "ROLE_MANAGEMENT"],
});
await request(`${path}/join-requests`, "POST", {}, "content-member");

const eventInput = {
  title: "지난 일정 출석 확인",
  startDate: dateAfter(7),
  participationEnabled: true,
  feeRequired: false,
  postToBoard: false,
  postToCalendar: true,
};
const event = await request(`${path}/schedule/events`, "POST", eventInput);

await request(`${path}/schedule/events/${event.eventId}/participation`, "PUT", {
  participationStatus: "GOING",
});
await request(`${path}/schedule/events/${event.eventId}`, "PUT", {
  ...eventInput,
  startDate: dateAfter(-180),
});
await request(`${path}/schedule/events`, "POST", {
  ...eventInput,
  title: "다음 정기 모임",
  postToBoard: true,
});
await request(`${path}/board/notices`, "POST", {
  title: "운영 점검 공지",
  content: "게시판 공지와 운영 목록이 같은 기록을 사용합니다.",
  pinned: true,
  postToBoard: true,
  postToCalendar: false,
});
await request(`${path}/schedule/votes`, "POST", {
  title: "다음 모임 장소",
  voteStartDate: dateAfter(0),
  voteEndDate: dateAfter(14),
  optionLabels: ["공원", "실내"],
  postToBoard: true,
  postToCalendar: true,
});

const pending = await request(`${path}/admin/content/schedule?filter=PENDING`);

assert.equal(pending.attendancePendingCount, 1);
assert.equal(pending.items.length, 1);
assert.equal(pending.items[0].id, event.eventId);
assert.equal(pending.items[0].pendingCount, 1);

const summary = await request(`${path}/more/summary`);

assert.equal(
  summary.featureStatuses.find((f) => f.featureKey === "ATTENDANCE").adminPendingCount,
  pending.attendancePendingCount,
);
assert.equal(
  summary.features.find((f) => f.featureKey === "NOTICE").adminPath,
  `${path}/admin/more/notices`,
);

const board = await request(`${path}/admin/content/board`);

assert.deepEqual(
  new Set(board.items.map((item) => item.kind)),
  new Set(["NOTICE", "SCHEDULE_EVENT", "SCHEDULE_VOTE"]),
);
assert.equal(board.items.filter((item) => item.kind === "NOTICE").length, 1);
assert.equal((await request(`${path}/admin/content/board?filter=PINNED`)).items.length, 1);
assert.equal(
  (await request(`${path}/admin/content/schedule?search=${encodeURIComponent("출석")}`)).items[0]
    .id,
  event.eventId,
);

await request(`${path}/admin/content/schedule`, "GET", undefined, "content-member", 403);
await request(`${path}/admin/content/board`, "GET", undefined, "content-member", 403);
await request(`${path}/admin/content/schedule`, "GET", undefined, "content-outsider", 404);
await request(
  `${path}/admin/content/schedule?filter=INVALID`,
  "GET",
  undefined,
  "semo-journey-owner",
  400,
);
console.log(
  JSON.stringify({ checks, clubId: club.clubId, pendingEventId: event.eventId, result: "PASS" }),
);
