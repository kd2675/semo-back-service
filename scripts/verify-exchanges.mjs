/** All writes are restricted to the marked disposable H2 journey server. */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { writeFile } from "node:fs/promises";

const base = "http://127.0.0.1:30280/api/semo/v1";

assert.equal(
  (await (await fetch(`${base}/__journey-fixture`)).json()).fixture,
  "semo-disposable-h2",
);

const suffix = Date.now(),
  owner = "semo-journey-owner",
  bKey = `exchange-b-${suffix}`,
  cKey = `exchange-c-${suffix}`,
  dKey = `exchange-d-${suffix}`,
  member = `exchange-member-${suffix}`;
let calls = 0;

async function api(method, path, body, user = owner, status = 200) {
  const r = await fetch(base + path, {
    method,
    headers: {
      "Content-Type": "application/json",
      "X-User-Key": user,
      "X-User-Name": encodeURIComponent(user === owner ? "교류 운영자" : "교류 테스트 사용자"),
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

for (const user of [owner, bKey, cKey, dKey, member]) {
  await api("POST", "/profile/initialize", undefined, user);
}

async function club(name, user) {
  const c = await api(
    "POST",
    "/clubs",
    { name, membershipPolicy: "OPEN", activityCategory: "SPORTS", visibilityStatus: "PUBLIC" },
    user,
  );

  await api(
    "PUT",
    `/clubs/${c.clubId}/features`,
    { enabledFeatureKeys: ["CLUB_EXCHANGE", "NOTICE", "SCHEDULE_MANAGE"] },
    user,
  );

  return c.clubId;
}

const host = await club("교류 주최 테니스", owner),
  b = await club("함께 테니스", bKey),
  c = await club("주말 라켓 모임", cKey),
  d = await club("새벽 운동 모임", dKey);

await api("POST", `/clubs/${host}/join-requests`, {}, member);

const root = (id) => `/clubs/${id}/admin/more/exchanges`,
  userRoot = (id) => `/clubs/${id}/more/exchanges`;

const date = (days, hour) =>
  new Date(Date.now() + days * 86400000).toISOString().slice(0, 10) + `T${hour}:00:00`;

const input = () => ({
  requestKey: randomUUID(),
  title: "가을 여러 모임 테니스 친선전",
  description: "초급·중급 회원이 함께하는 친선 교류입니다. 라켓과 운동화를 준비해주세요.",
  location: "시민공원 테니스장",
  startsAt: date(7, "10"),
  endsAt: date(7, "16"),
});

const body = input(),
  e = await api("POST", root(host), body),
  id = e.exchangeId;
const cNumber = (await api("GET", `/clubs/${c}/join-preview`, undefined, cKey)).clubNumber;

assert.match(cNumber, /^[0-9]{16}$/);

const numberedCandidates = await api(
  "GET",
  `${root(host)}/clubs?exchangeId=${id}&query=${encodeURIComponent(cNumber.replace(/(.{4})(?=.)/g, "$1 "))}`,
);

assert.deepEqual(
  numberedCandidates.items.map((x) => [x.clubId, x.clubNumber]),
  [[c, cNumber]],
);

assert.equal((await api("POST", root(host), body)).exchangeId, id);

await api("POST", root(host), input(), member, 403);
await api("POST", `${root(b)}/${id}/applications`, { revision: e.revision }, dKey, 404);

assert.ok(
  (await api("GET", `${root(b)}?view=DISCOVER`, undefined, bKey)).events.items.some(
    (x) => x.exchangeId === id,
  ),
);

const bApp = await api(
  "POST",
  `${root(b)}/${id}/applications`,
  { revision: e.revision, message: "B만의 운영 전달사항" },
  bKey,
);

await api(
  "POST",
  `${root(b)}/${id}/participants/${bApp.participation.participationId}/approve`,
  { revision: 1 },
  bKey,
  403,
);
await api(
  "POST",
  `${root(host)}/${id}/invitations`,
  { revision: e.revision, targetClubId: b },
  owner,
  409,
);

assert.equal((await api("GET", `${userRoot(b)}/${id}`, undefined, bKey)).participation, null);
assert.equal(
  (await api("GET", `/clubs/${b}/board/public-content?kind=CLUB_EXCHANGE`, undefined, bKey)).items
    .length,
  0,
);

const bApproved = await api(
  "POST",
  `${root(host)}/${id}/participants/${bApp.participation.participationId}/approve`,
  { revision: 1 },
);

assert.equal(bApproved.confirmedCount, 1);

await api("POST", `${root(host)}/${id}/invitations`, {
  revision: e.revision,
  targetClubId: c,
  message: "함께 참여해주세요",
});

const cDetail = await api("GET", `${root(c)}/${id}`, undefined, cKey);

assert.equal(cDetail.participation.status, "PENDING");

await api(
  "POST",
  `${root(host)}/${id}/participants/${cDetail.participation.participationId}/approve`,
  { revision: 1 },
  owner,
  403,
);

assert.equal(
  (
    await api(
      "POST",
      `${root(c)}/${id}/participants/${cDetail.participation.participationId}/approve`,
      { revision: 1 },
      cKey,
    )
  ).confirmedCount,
  2,
);

const candidates = await api("GET", `${root(host)}/clubs?exchangeId=${id}`);

assert.ok(!candidates.items.some((x) => [host, b, c].includes(x.clubId)));
assert.ok(candidates.items.some((x) => x.clubId === d));

const dApp = await api(
  "POST",
  `${root(d)}/${id}/applications`,
  { revision: e.revision, message: "D만의 신청 메모" },
  dKey,
);

assert.equal(dApp.participation.status, "PENDING");

const publicB = await api("GET", `${userRoot(b)}/${id}`, undefined, bKey);

assert.equal(publicB.participation.message, "");
assert.equal(publicB.confirmedCount, 2);

const confirmed = await api("GET", `${userRoot(b)}/${id}/confirmed-clubs`, undefined, bKey);

assert.deepEqual(
  confirmed.items.map((x) => x.clubId),
  [b, c],
);

await api("GET", `${root(b)}/${id}/participants`, undefined, bKey, 403);

assert.ok(
  !JSON.stringify(await api("GET", `${root(b)}/${id}/history`, undefined, bKey)).includes(
    "D만의 신청 메모",
  ),
);

const timeline = await api("GET", `/clubs/${b}/board/feed?kind=CLUB_EXCHANGE`, undefined, bKey);

assert.ok(timeline.items.some((x) => x.featureItem?.contentId === id));

await api(
  "PUT",
  `${root(host)}/${id}`,
  { ...body, revision: e.revision, title: "조용한 변경" },
  owner,
  409,
);

const queue = await api("GET", `/clubs/${host}/more/summary`);

assert.ok(JSON.stringify(queue).includes("CLUB_EXCHANGE"));

// Concurrency: a single club cannot receive duplicate participation relations.
const e2 = await api("POST", root(host), { ...input(), title: "동시 신청 검증" });
const concurrency = await Promise.all(
  [1, 2].map(() =>
    fetch(`${base}${root(b)}/${e2.exchangeId}/applications`, {
      method: "POST",
      headers: {
        "Content-Type": "application/json",
        "X-User-Key": bKey,
        "X-User-Name": "fixture",
        "X-User-Role": "USER",
      },
      body: JSON.stringify({ revision: e2.revision }),
    }).then((r) => r.status),
  ),
);

assert.deepEqual(concurrency.sort(), [200, 409]);

calls += 2;

const independent = await Promise.all(
  [
    [c, cKey],
    [d, dKey],
  ].map(([club, user]) =>
    api("POST", `${root(club)}/${e2.exchangeId}/applications`, { revision: e2.revision }, user),
  ),
);

assert.ok(independent.every((x) => x.participation.status === "PENDING"));

const cancel = await api("POST", `${root(host)}/${e2.exchangeId}/cancel`, {
  revision: e2.revision,
  reason: "동시 신청 검증 종료",
});

assert.equal(cancel.status, "CANCELLED");

await api(
  "POST",
  `${root(c)}/${e2.exchangeId}/applications`,
  { revision: cancel.revision },
  cKey,
  409,
);

// Owner's club also has an incoming invitation for the browser to exercise.
const other = await api("POST", root(b), { ...input(), title: "합동 테니스 참여 제안" }, bKey);

await api(
  "POST",
  `${root(b)}/${other.exchangeId}/invitations`,
  { revision: other.revision, targetClubId: host, message: "주말 함께 운동해요" },
  bKey,
);
await writeFile(
  "/tmp/semo-exchange-ui-fixture.json",
  JSON.stringify({
    host,
    b,
    c,
    d,
    owner,
    bKey,
    cKey,
    dKey,
    member,
    event: id,
    other: other.exchangeId,
    pending: dApp.participation.participationId,
  }),
);
console.log(
  `PASS exchange HTTP: ${calls} requests; multiple clubs, independent confirmation, direction permissions, private requests, board timeline and concurrent duplicate protection`,
);
