/** Writes only to the marked disposable H2 journey server. */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { writeFile } from "node:fs/promises";

const base = "http://127.0.0.1:30280/api/semo/v1";

assert.equal(
  (await (await fetch(`${base}/__journey-fixture`)).json()).fixture,
  "semo-disposable-h2",
);

const owner = "semo-journey-owner",
  suffix = Date.now(),
  member = `guest-member-${suffix}`,
  alice = `guest-alice-${suffix}`,
  bob = `guest-bob-${suffix}`;
let calls = 0;

async function api(method, path, body, user = owner, status = 200) {
  const r = await fetch(base + path, {
    method,
    headers: {
      "Content-Type": "application/json",
      "X-User-Key": user,
      "X-User-Name": encodeURIComponent(
        user === owner
          ? "운영자"
          : user === member
            ? "초대 회원"
            : user === alice
              ? "체험 신청자"
              : `게스트-${suffix}`,
      ),
      "X-User-Role": "USER",
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(15000),
  });
  const data = await r.json();

  calls++;

  assert.equal(r.status, status, `${method} ${path}: ${JSON.stringify(data)}`);

  return data.data;
}

for (const user of [owner, member, alice, bob]) {
  await api("POST", "/profile/initialize", undefined, user);
}

const club = (
  await api("POST", "/clubs", {
    name: "주말 테니스 체험",
    membershipPolicy: "OPEN",
    activityCategory: "SPORTS",
    visibilityStatus: "PUBLIC",
  })
).clubId;
const root = `/clubs/${club}`,
  admin = `${root}/admin/more/guests`,
  userPath = `${root}/more/guests`;

await api("PUT", `${root}/features`, {
  enabledFeatureKeys: ["GUEST_VISIT", "NOTICE", "SCHEDULE_MANAGE"],
});
await api("POST", `${root}/join-requests`, {}, member);

const date = (days, hour) =>
  new Date(Date.now() + days * 86400000).toISOString().slice(0, 10) + `T${hour}:00:00`;

const input = () => ({
  requestKey: randomUUID(),
  startsAt: date(3, "10"),
  endsAt: date(3, "12"),
  message: "처음 참여합니다",
});

assert.equal((await api("GET", `/guest/clubs?clubId=${club}`, undefined, alice)).items.length, 1);

const req = input();
const a = await api("POST", `/guest/clubs/${club}/applications`, req, alice);

assert.equal(a.status, "PENDING");
assert.equal(
  (await api("POST", `/guest/clubs/${club}/applications`, req, alice)).applicationId,
  a.applicationId,
);

await api("POST", `/guest/clubs/${club}/applications`, input(), alice, 409);
await api("GET", `/guest/clubs/${club}/applications/${a.applicationId}`, undefined, bob, 403);
await api("GET", `${root}/board`, undefined, alice, 404);

const candidates = await api(
  "GET",
  `${userPath}/candidates?query=${encodeURIComponent(`게스트-${suffix}`)}`,
  undefined,
  member,
);

assert.ok(candidates.items.length > 0);

const target = candidates.items[0];

assert.equal("userKey" in target, false);

const proxy = await api(
  "POST",
  `${userPath}/applications`,
  { ...input(), profileId: target.profileId },
  member,
);

assert.equal(proxy.memberSubmitted, true);
assert.ok(
  (await api("GET", "/guest/applications", undefined, bob)).items.some(
    (x) => x.applicationId === proxy.applicationId,
  ),
);

await api(
  "POST",
  `${admin}/applications/${a.applicationId}/approve`,
  { revision: a.revision },
  member,
  403,
);

const approved = await api("POST", `${admin}/applications/${a.applicationId}/approve`, {
  revision: a.revision,
  meetingGuide: "승인자 전용 집결 장소",
  reason: "환영합니다",
});

assert.equal(approved.status, "APPROVED");
assert.match(
  (await api("GET", `/guest/clubs/${club}/applications/${a.applicationId}`, undefined, alice))
    .meetingGuide,
  /승인자/,
);

const proxyApproved = await api("POST", `${admin}/applications/${proxy.applicationId}/approve`, {
  revision: proxy.revision,
  meetingGuide: "개인 안내",
});

assert.equal(
  (await api("GET", `${userPath}/${proxy.applicationId}`, undefined, member)).meetingGuide,
  null,
);

await api(
  "POST",
  `${userPath}/applications/${proxy.applicationId}/withdraw`,
  { revision: proxyApproved.revision },
  member,
  409,
);
await api(
  "POST",
  `/guest/clubs/${club}/applications/${proxy.applicationId}/cancel`,
  { revision: proxyApproved.revision },
  bob,
);
await api(
  "POST",
  `${userPath}/applications`,
  { ...input(), profileId: target.profileId },
  member,
  409,
);

const eventInput = {
  title: "주말 테니스 일정",
  startDate: date(5, "10").slice(0, 10),
  startTime: "10:00",
  endTime: "12:00",
  postToBoard: true,
  postToCalendar: true,
  participationEnabled: true,
  attendeeLimit: 2,
  guestApplicationsEnabled: true,
};
const event = await api("POST", `${root}/schedule/events`, eventInput);
const hidden = await api("POST", `${root}/schedule/events`, {
  ...eventInput,
  title: "회원 전용 일정",
  guestApplicationsEnabled: false,
});
const options = await api("GET", `/guest/clubs/${club}/schedules`, undefined, alice);

assert.deepEqual(
  options.items.map((x) => x.eventId),
  [event.eventId],
);
assert.equal("locationLabel" in options.items[0], false);

await api(
  "POST",
  `/guest/clubs/${club}/applications`,
  { requestKey: randomUUID(), eventId: hidden.eventId },
  alice,
  409,
);

const schedule = await api(
  "POST",
  `/guest/clubs/${club}/applications`,
  { requestKey: randomUUID(), eventId: event.eventId },
  alice,
);

assert.equal(schedule.startsAt, eventInput.startDate + "T10:00:00");

await api("PUT", `${root}/schedule/events/${event.eventId}`, { ...eventInput, startTime: "11:00" });

const changed = await api(
  "GET",
  `/guest/clubs/${club}/applications/${schedule.applicationId}`,
  undefined,
  alice,
);

assert.equal(changed.scheduleChanged, true);
assert.ok(changed.revision > schedule.revision);

await api(
  "POST",
  `${admin}/applications/${schedule.applicationId}/approve`,
  { revision: changed.revision },
  owner,
  409,
);
await api(
  "POST",
  `/guest/clubs/${club}/applications/${schedule.applicationId}/cancel`,
  { revision: changed.revision },
  alice,
);
await api("GET", `${root}/board/public-content?kind=GUEST_VISIT`, undefined, member, 400);

// App-free guests: no account, private contact, sponsor handles approval results and cancellation.
const externalInput = { ...input(), guestName: "앱 미사용 지인", guestContact: "테스트 연락처" };
const external = await api("POST", `${userPath}/applications`, externalInput, member);

assert.equal(external.externalGuest, true);
assert.equal(external.status, "PENDING");
assert.equal(
  (await api("POST", `${userPath}/applications`, externalInput, member)).applicationId,
  external.applicationId,
);

await api(
  "POST",
  `${userPath}/applications`,
  { ...externalInput, requestKey: randomUUID() },
  member,
  409,
);
await api("POST", `${userPath}/applications`, { ...input(), guestName: " " }, member, 400);
await api(
  "POST",
  `/guest/clubs/${club}/applications`,
  { ...externalInput, requestKey: randomUUID() },
  alice,
  400,
);
await api("GET", `${userPath}/${external.applicationId}`, undefined, owner, 403);
await api(
  "GET",
  `/guest/clubs/${club}/applications/${external.applicationId}`,
  undefined,
  bob,
  403,
);

assert.ok(
  (await api("GET", "/guest/applications", undefined, member)).items.some(
    (x) => x.applicationId === external.applicationId,
  ),
);

const externalApproved = await api(
  "POST",
  `${admin}/applications/${external.applicationId}/approve`,
  { revision: external.revision, meetingGuide: "게스트에게 직접 전달할 안내" },
);

assert.equal(
  (await api("GET", `${userPath}/${external.applicationId}`, undefined, member)).meetingGuide,
  "게스트에게 직접 전달할 안내",
);

await api(
  "POST",
  `${admin}/applications/${external.applicationId}/attended`,
  { revision: externalApproved.revision },
  owner,
  400,
);
await api(
  "POST",
  `${admin}/applications/${external.applicationId}/no-show`,
  { revision: externalApproved.revision },
  owner,
  400,
);
await api(
  "POST",
  `${admin}/applications/${external.applicationId}/reject`,
  { revision: externalApproved.revision, reason: "승인 후 거절 시도" },
  owner,
  409,
);

assert.equal(
  (
    await api(
      "POST",
      `${userPath}/applications/${external.applicationId}/withdraw`,
      { revision: externalApproved.revision },
      member,
    )
  ).status,
  "CANCELLED",
);

// No legacy operator session creation path remains.
await api("POST", admin, { title: "회차 생성" }, owner, 405);

// Another club is available for the browser's default owner to apply as an outsider.
const other = (
  await api(
    "POST",
    "/clubs",
    {
      name: "사진 산책 모임",
      membershipPolicy: "APPROVAL",
      activityCategory: "OTHER",
      visibilityStatus: "PUBLIC",
    },
    alice,
  )
).clubId;

await api(
  "PUT",
  `/clubs/${other}/features`,
  { enabledFeatureKeys: ["GUEST_VISIT", "SCHEDULE_MANAGE"] },
  alice,
);

const sample = await api(
  "POST",
  `/clubs/${other}/schedule/events`,
  { ...eventInput, title: "서울숲 사진 산책" },
  alice,
);

await writeFile(
  "/tmp/semo-guest-ui-fixture.json",
  JSON.stringify({
    club,
    other,
    event: event.eventId,
    sample: sample.eventId,
    owner,
    member,
    alice,
    bob,
    a: a.applicationId,
    proxy: proxy.applicationId,
  }),
);
console.log(
  `PASS guest HTTP: ${calls} requests; app and app-free guests, direct/schedule requests, private contact, sponsor notifications, final approval and cancellation`,
);
