import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";

assert.equal(
  (await (await fetch(`${base}/__journey-fixture`)).json()).fixture,
  "semo-disposable-h2",
);

let checks = 0;

const dateAfter = (days) =>
  new Date(Date.now() + (days * 24 + 9) * 60 * 60 * 1000).toISOString().slice(0, 10);

async function request(
  path,
  method = "GET",
  body,
  user = "semo-journey-owner",
  expected = 200,
  mode = "USER",
) {
  const response = await fetch(base + path, {
    method,
    headers: {
      "Content-Type": "application/json",
      "X-User-Key": user,
      "X-User-Name": user,
      "X-User-Role": "USER",
      "X-Semo-Usage-Mode": mode,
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

const input = {
  title: "사용자로 만든 일정",
  startDate: dateAfter(7),
  participationEnabled: true,
  postToBoard: true,
  postToCalendar: true,
};
const personal = await request(`${path}/schedule/events`, "POST", input);
const official = await request(
  `${path}/schedule/events`,
  "POST",
  { ...input, title: "운영자로 만든 일정" },
  "semo-journey-owner",
  200,
  "ADMIN",
);

assert.equal((await request(`${path}/schedule/events/${personal.eventId}`)).creatorMode, "USER");
assert.equal((await request(`${path}/schedule/events/${official.eventId}`)).creatorMode, "ADMIN");

await request(
  `${path}/schedule/events/${personal.eventId}`,
  "PUT",
  { ...input, title: "사용자 일정 운영자로 수정" },
  "semo-journey-owner",
  200,
  "ADMIN",
);

assert.equal((await request(`${path}/schedule/events/${personal.eventId}`)).creatorMode, "USER");

await request(`${path}/schedule/events/${official.eventId}`, "PUT", {
  ...input,
  title: "운영자 일정 사용자로 수정",
});

assert.equal((await request(`${path}/schedule/events/${official.eventId}`)).creatorMode, "ADMIN");

const noticeInput = {
  title: "운영 공지",
  content: "운영자로 작성한 내용",
  postToBoard: true,
  postToCalendar: false,
};
const notice = await request(
  `${path}/board/notices`,
  "POST",
  noticeInput,
  "semo-journey-owner",
  200,
  "ADMIN",
);

assert.equal((await request(`${path}/board/notices/${notice.noticeId}`)).creatorMode, "ADMIN");

await request(`${path}/board/notices/${notice.noticeId}`, "PUT", {
  ...noticeInput,
  title: "사용자 화면에서 수정한 운영 공지",
});

assert.equal((await request(`${path}/board/notices/${notice.noticeId}`)).creatorMode, "ADMIN");

const poll = await request(
  `${path}/schedule/votes`,
  "POST",
  {
    title: "운영 투표",
    voteStartDate: dateAfter(0),
    voteEndDate: dateAfter(14),
    optionLabels: ["공원", "실내"],
    postToBoard: true,
  },
  "semo-journey-owner",
  200,
  "ADMIN",
);

assert.equal((await request(`${path}/schedule/votes/${poll.voteId}`)).creatorMode, "ADMIN");

const listing = await request(
  `${path}/admin/content/schedule`,
  "GET",
  undefined,
  "semo-journey-owner",
  200,
  "ADMIN",
);

assert.equal(
  listing.items.find((item) => item.kind === "SCHEDULE_EVENT" && item.id === official.eventId)
    .creatorMode,
  "ADMIN",
);

const logs = await request(
  `${path}/admin/activity?size=50`,
  "GET",
  undefined,
  "semo-journey-owner",
  200,
  "ADMIN",
);

assert.equal(
  logs.activities.find(
    (item) => item.detail.includes("사용자로 만든 일정") && item.detail.includes("수정"),
  ).actorMode,
  "ADMIN",
);
assert.equal(
  logs.activities.find(
    (item) => item.detail.includes("운영자로 만든 일정") && item.detail.includes("수정"),
  ).actorMode,
  "USER",
);

await request(`${path}/schedule/events`, "POST", input, "content-member", 403, "ADMIN");
await request(`${path}/schedule/events`, "POST", input, "content-member", 403, "USER");
await request(`${path}/schedule/events`, "POST", input, "semo-journey-owner", 400, "OWNER");
console.log(JSON.stringify({ checks, clubId: club.clubId, result: "PASS" }));
