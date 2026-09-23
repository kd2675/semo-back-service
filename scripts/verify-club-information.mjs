/** Writes only to the verified disposable journeyServer; never to the configured application DB. */
import assert from "node:assert/strict";
import { writeFile } from "node:fs/promises";

const base = "http://127.0.0.1:30280/api/semo/v1";
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(
  (await fixture.json()).fixture,
  "semo-disposable-h2",
  "Refusing to write outside disposable H2",
);

const run = Date.now();
const owner = `club-info-owner-${run}`;
const member = `club-info-member-${run}`;
const viewer = `club-info-viewer-${run}`;
let requests = 0;

async function request(method, path, user, body, statuses = [200]) {
  const response = await fetch(`${base}${path}`, {
    method,
    signal: AbortSignal.timeout(15000),
    headers: {
      "Content-Type": "application/json",
      ...(user
        ? { "X-User-Key": user, "X-User-Name": "Information test", "X-User-Role": "USER" }
        : {}),
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  });

  requests++;

  const result = await response.json();

  assert.ok(
    statuses.includes(response.status),
    `${method} ${path}: ${response.status} ${JSON.stringify(result)}`,
  );
  assert.equal(result.success, response.status < 400);

  return { status: response.status, data: result.data };
}

const get = async (path, user = owner) => (await request("GET", path, user)).data;

for (const user of [owner, member, viewer]) {
  await request("POST", "/profile/initialize", user);
}

const participationInfo = {
  targetAudience: "처음 달리는 분도 환영해요.",
  meetingSchedule: "매주 토요일 오전 8시, 우천 시 온라인 스트레칭",
  feeGuide: "정기 회비 없음 · 식음료 비용은 각자 부담",
};
const created = (
  await request("POST", "/clubs", owner, {
    name: `토요일의 러닝 ${run}`,
    summary: "함께 달리고, 커피 한 잔",
    description: "속도보다 함께하는 시간을 소중히 생각합니다.\n매주 작은 성취를 나눠요.",
    participationInfo,
    activityCategory: "SPORTS",
    activityTags: ["RUNNING"],
    affiliationType: "LOCAL",
    regionScope: "OFFLINE",
    regionDepth1Code: "11",
    regionDepth2Code: "11710",
    membershipPolicy: "APPROVAL",
    visibilityStatus: "PUBLIC",
  })
).data;
const path = `/clubs/${created.clubId}`;
const settings = `${path}/admin/settings`;

assert.deepEqual(created.participationInfo, participationInfo);

for (const projection of [
  await get(path),
  (await get("/clubs/my")).find((item) => item.clubId === created.clubId),
  await get(`/discovery/clubs/${created.clubId}`, viewer),
  (await get("/discovery/clubs?query=" + encodeURIComponent(created.name), viewer)).clubs[0],
  (await get(`${path}/join-preview`, viewer)).club,
]) {
  assert.deepEqual(
    [projection.summary, projection.participationInfo, projection.affiliationType],
    [created.summary, participationInfo, "LOCAL"],
  );
}

assert.ok(
  (await get("/discovery/clubs?query=" + encodeURIComponent(created.summary), viewer)).clubs.some(
    (item) => item.clubId === created.clubId,
  ),
  "Independent summary must be searchable",
);

await request("PATCH", settings, null, { participationInfo: { feeGuide: "무료" } }, [401]);
await request("PATCH", settings, member, { summary: "권한 없는 변경" }, [404]);

for (const invalid of [
  { summary: "가".repeat(256) },
  { participationInfo: { targetAudience: "가".repeat(301) } },
  { participationInfo: { meetingSchedule: "가".repeat(201) } },
  { participationInfo: { feeGuide: "가".repeat(301) } },
  { visibilityStatus: "" },
  { visibilityStatus: "EVERYONE" },
  { membershipPolicy: "" },
  { membershipPolicy: "INVITE" },
  { regionScope: "OFFLINE", regionDepth1Code: "26", regionDepth2Code: "11710" },
  { activityCategory: "CULTURE", activityTags: ["RUNNING"] },
]) {
  await request("PATCH", settings, owner, { name: "저장되면 안 됨", ...invalid }, [400]);
}

assert.equal((await get(path)).name, created.name);

await request("PATCH", settings, owner, { description: "자세한 소개만 변경" });

assert.equal((await get(path)).summary, created.summary);

await request("PATCH", settings, owner, { participationInfo: { feeGuide: " " } });

assert.deepEqual((await get(path)).participationInfo, { ...participationInfo, feeGuide: null });

await request("PATCH", settings, owner, { summary: "" });

assert.equal((await get(path)).summary, null);

await request("PATCH", settings, owner, {
  summary: created.summary,
  description: created.description,
  participationInfo,
});

const joined = (
  await request("POST", `${path}/join-requests`, member, { requestMessage: "함께하고 싶어요." })
).data;

assert.equal(joined.joinStatus, "PENDING");

await request(
  "PATCH",
  settings,
  owner,
  { name: "대기 신청 덮어쓰기", membershipPolicy: "OPEN" },
  [409],
);

assert.deepEqual(
  [(await get(path)).name, (await get(path)).membershipPolicy],
  [created.name, "APPROVAL"],
);

await request("PUT", `${path}/admin/more/join-requests/${joined.clubJoinRequestId}/review`, owner, {
  requestStatus: "APPROVED",
});
await request("PATCH", settings, owner, { membershipPolicy: "OPEN" });

assert.deepEqual(
  [(await get(path, member)).membershipPolicy, (await get(path, member)).participationInfo],
  ["OPEN", participationInfo],
);
assert.equal(
  (await get(`${path}/features`)).find((item) => item.featureKey === "JOIN_REQUEST").available,
  false,
);

await request(
  "PATCH",
  settings,
  member,
  { membershipPolicy: "APPROVAL", participationInfo: { feeGuide: "변경" } },
  [403],
);
await request("PATCH", settings, owner, { visibilityStatus: "PRIVATE" });
await request("GET", `/discovery/clubs/${created.clubId}`, viewer, undefined, [404]);
await request("GET", `${path}/join-preview`, viewer, undefined, [404]);
await request("POST", `${path}/join-requests`, viewer, {}, [403]);

assert.equal(
  (await get("/discovery/clubs?query=" + encodeURIComponent(created.name), viewer)).clubs.length,
  0,
);
assert.deepEqual(
  [(await get(path, member)).visibilityStatus, (await get(path, member)).participationInfo],
  ["PRIVATE", participationInfo],
);

await request("PATCH", settings, owner, {
  visibilityStatus: "PUBLIC",
  membershipPolicy: "APPROVAL",
});

assert.equal(
  (await get(`${path}/features`)).find((item) => item.featureKey === "JOIN_REQUEST").mandatory,
  true,
);

await request("PATCH", settings, owner, {
  regionScope: "OFFLINE",
  regionDepth1Code: "11",
  regionDepth2Code: null,
});

assert.deepEqual(
  [(await get(path)).regionDepth2Code, (await get(path)).regionLabel],
  [null, "서울특별시"],
);

await request("PATCH", settings, owner, {
  regionScope: "ONLINE",
  regionDepth1Code: "11",
  regionDepth2Code: "11710",
});

assert.deepEqual(
  [(await get(path)).regionDepth1Code, (await get(path)).regionLabel],
  [null, "온라인"],
);

await request("PATCH", settings, owner, {
  regionScope: "OFFLINE",
  regionDepth1Code: "11",
  regionDepth2Code: "11710",
});

// A new pending request must never become unreachable under an OPEN policy.
for (let attempt = 0; attempt < 3; attempt++) {
  const race = (
    await request("POST", "/clubs", owner, {
      name: `동시 가입 설정 ${attempt}`,
      membershipPolicy: "APPROVAL",
    })
  ).data;

  await Promise.all([
    request(
      "PATCH",
      `/clubs/${race.clubId}/admin/settings`,
      owner,
      { membershipPolicy: "OPEN" },
      [200, 409],
    ),
    request("POST", `/clubs/${race.clubId}/join-requests`, viewer, {}, [200]),
  ]);

  const preview = await get(`/clubs/${race.clubId}/join-preview`, viewer);

  assert.ok(
    preview.club.membershipPolicy !== "OPEN" || preview.club.joinStatus !== "PENDING",
    "OPEN policy stranded a pending application",
  );
}

// Existing applicants retain the right to withdraw after public admission closes.
const closed = (
  await request("POST", "/clubs", owner, {
    name: "비공개 전환 후 신청 취소",
    membershipPolicy: "APPROVAL",
  })
).data;
const closedPath = `/clubs/${closed.clubId}`;
const pending = (
  await request("POST", `${closedPath}/join-requests`, viewer, {
    showcase: { trophyIds: [], shareActivitySummary: true },
  })
).data;

await request("PATCH", `${closedPath}/admin/settings`, owner, { visibilityStatus: "PRIVATE" });
await request("GET", `${closedPath}/join-preview`, viewer, undefined, [404]);
await request("DELETE", `${closedPath}/join-requests/me`, null, undefined, [401]);
await request("DELETE", `${closedPath}/join-requests/me`, member, undefined, [404]);

assert.equal(
  (await request("DELETE", `${closedPath}/join-requests/me`, viewer)).data.joinStatus,
  "CANCELED",
);
assert.equal((await get(`${closedPath}/admin/more/join-requests`)).requests.length, 0);

await request(
  "GET",
  `${closedPath}/admin/more/join-requests/${pending.clubJoinRequestId}/showcase`,
  owner,
  undefined,
  [404],
);
await request("POST", `${closedPath}/join-requests`, viewer, {}, [403]);

// Approval and withdrawal share the application row lock, so the final states must agree.
for (let attempt = 0; attempt < 3; attempt++) {
  const race = (
    await request("POST", "/clubs", owner, {
      name: `동시 심사 취소 ${attempt}`,
      membershipPolicy: "APPROVAL",
    })
  ).data;
  const racePath = `/clubs/${race.clubId}`;
  const application = (await request("POST", `${racePath}/join-requests`, viewer, {})).data;

  await Promise.all([
    request(
      "PUT",
      `${racePath}/admin/more/join-requests/${application.clubJoinRequestId}/review`,
      owner,
      { requestStatus: "APPROVED" },
      [200, 400],
    ),
    request("DELETE", `${racePath}/join-requests/me`, viewer, undefined, [200, 404]),
  ]);

  const preview = await get(`${racePath}/join-preview`, viewer);

  assert.ok(["APPROVED", "CANCELED"].includes(preview.club.joinStatus));
  assert.equal(preview.membershipStatus === "ACTIVE", preview.club.joinStatus === "APPROVED");
}

if (process.argv[2]) {
  await writeFile(
    process.argv[2],
    JSON.stringify(await get(`/discovery/clubs/${created.clubId}`, viewer), null, 2),
  );
}

console.log(
  JSON.stringify(
    {
      passed: true,
      requests,
      database: "disposable H2",
      checks: [
        "create and every projection",
        "PATCH preserve/clear",
        "nested validation",
        "owner/member permissions",
        "private discovery boundary",
        "pending application policy change",
        "simultaneous policy change and application",
        "province-wide and online region",
        "private application withdrawal and disclosure closure",
        "simultaneous approval and withdrawal",
      ],
    },
    null,
    2,
  ),
);
