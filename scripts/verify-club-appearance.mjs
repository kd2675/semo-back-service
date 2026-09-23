/** HTTP acceptance checks; refuses to write to any server without the disposable H2 marker. */
import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(
  (await fixture.json()).fixture,
  "semo-disposable-h2",
  "Refusing to write outside the disposable fixture",
);

const owner = "semo-journey-owner";
const member = `theme-member-${Date.now()}`;
const outsider = `theme-outsider-${Date.now()}`;
let requests = 0;

async function request(method, path, user = owner, body, expected = 200) {
  const response = await fetch(`${base}${path}`, {
    method,
    headers: {
      "Content-Type": "application/json",
      ...(user ? { "X-User-Key": user, "X-User-Name": user, "X-User-Role": "USER" } : {}),
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(15000),
  });
  const result = await response.json();

  requests++;

  if (expected !== null) {
    assert.equal(response.status, expected, `${method} ${path}: ${JSON.stringify(result)}`);
  }

  assert.equal(result.success, response.status < 400);

  return { status: response.status, data: result.data };
}

for (const user of [owner, member, outsider]) {
  await request("POST", "/profile/initialize", user);
}

const club = (
  await request("POST", "/clubs", owner, {
    name: "우리의 작은 클럽하우스",
    membershipPolicy: "OPEN",
    activityCategory: "SPORTS",
    activityTags: ["TENNIS"],
  })
).data;
const second = (
  await request("POST", "/clubs", owner, { name: "테마 분리 확인 모임", membershipPolicy: "OPEN" })
).data;

assert.deepEqual(second.appearance, { themeKey: "base-semo", revision: 0 });

const createdTheme = (
  await request("POST", "/clubs", owner, {
    name: "가든 테마로 시작",
    themeKey: "base-garden",
    membershipPolicy: "OPEN",
  })
).data;

assert.deepEqual(createdTheme.appearance, { themeKey: "base-garden", revision: 1 });

const createdPath = `/clubs/${createdTheme.clubId}`;

await request("POST", `${createdPath}/join-requests`, member, {});

assert.deepEqual(
  (await request("GET", `${createdPath}/appearance`, member)).data,
  createdTheme.appearance,
);

await request(
  "PUT",
  `${createdPath}/admin/appearance`,
  owner,
  { themeKey: "base-paper", expectedRevision: 0 },
  409,
);

assert.deepEqual(
  (
    await request("PUT", `${createdPath}/admin/appearance`, owner, {
      themeKey: "base-paper",
      expectedRevision: 1,
    })
  ).data,
  { themeKey: "base-paper", revision: 2 },
);

const beforeRejected = (await request("GET", "/clubs/my")).data;

for (const themeKey of ["", "removed-theme", "a".repeat(61)]) {
  await request("POST", "/clubs", owner, { name: "만들어지면 안 되는 모임", themeKey }, 400);
}

assert.deepEqual(
  (await request("GET", "/clubs/my")).data,
  beforeRejected,
  "Invalid themes must not leave a created club",
);

const path = `/clubs/${club.clubId}`;
const featuresBefore = (await request("GET", `${path}/features`)).data;

await request("POST", `${path}/join-requests`, member, {});

assert.deepEqual((await request("GET", `${path}/appearance`)).data, {
  themeKey: "base-semo",
  revision: 0,
});

await request("GET", `${path}/appearance`, null, undefined, 401);
await request("GET", `${path}/appearance`, outsider, undefined, 404);
await request(
  "PUT",
  `${path}/admin/appearance`,
  member,
  { themeKey: "base-pop", expectedRevision: 0 },
  403,
);
await request(
  "PUT",
  `${path}/admin/appearance`,
  owner,
  { themeKey: "invalid", expectedRevision: 0 },
  400,
);
await request("PUT", `${path}/admin/appearance`, owner, { themeKey: "base-pop" }, 400);
await request(
  "PUT",
  `${path}/admin/appearance`,
  owner,
  { themeKey: "base-pop", expectedRevision: -1 },
  400,
);

const raced = await Promise.all(
  ["sports-center", "base-paper"].map((themeKey) =>
    request("PUT", `${path}/admin/appearance`, owner, { themeKey, expectedRevision: 0 }, null),
  ),
);

assert.deepEqual(
  raced.map((result) => result.status).sort(),
  [200, 409],
  "Exactly one concurrent first save may win",
);

const saved = (await request("GET", `${path}/appearance`, member)).data;

assert.equal(saved.revision, 1);

await request(
  "PUT",
  `${path}/admin/appearance`,
  owner,
  { themeKey: "base-night", expectedRevision: 0 },
  409,
);

assert.deepEqual((await request("GET", `${path}/appearance`)).data, saved);
assert.deepEqual((await request("GET", `/clubs/${second.clubId}/appearance`)).data, {
  themeKey: "base-semo",
  revision: 0,
});
assert.deepEqual((await request("GET", `${path}/features`)).data, featuresBefore);
assert.deepEqual(
  (
    await request("PUT", `${path}/admin/appearance`, owner, {
      themeKey: "base-semo",
      expectedRevision: 1,
    })
  ).data,
  { themeKey: "base-semo", revision: 2 },
);

// Discovery publishes only themeKey. A non-member still cannot read full appearance settings.
const discover = (await request("GET", "/clubs/discover", outsider)).data.clubs;

assert.equal(discover.find((item) => item.clubId === second.clubId).themeKey, "base-semo");
assert.equal(discover.find((item) => item.clubId === createdTheme.clubId).themeKey, "base-paper");
assert.equal("appearance" in discover[0], false);

await request("PUT", `${createdPath}/admin/appearance`, owner, {
  themeKey: "sports-center",
  expectedRevision: 2,
});

const refreshed = (
  await request("GET", `/clubs/discover?query=${encodeURIComponent("가든 테마로 시작")}`, outsider)
).data.clubs;

assert.equal(
  refreshed.find((item) => item.clubId === createdTheme.clubId).themeKey,
  "sports-center",
);

await request("GET", `${createdPath}/appearance`, outsider, undefined, 404);

// Visible browser examples, owned by a different fixture user. Never touches a real DB.
for (const [name, themeKey] of [
  ["검색 테마 · 랠리", "sports-center"],
  ["검색 테마 · 책콩", "reading-poetry"],
  ["검색 테마 · 스윙", "music-festival"],
  ["검색 테마 · 모카", "taste-tea"],
  ["검색 테마 · 몽실", "base-night"],
]) {
  await request("POST", "/clubs", outsider, {
    name,
    description: "서로 다른 모임 테마의 검색 화면을 확인하는 폐기 가능한 테스트 모임입니다.",
    themeKey,
    membershipPolicy: "APPROVAL",
    visibilityStatus: "PUBLIC",
  });
}

console.log(
  JSON.stringify({
    result: "PASS",
    requests,
    clubId: club.clubId,
    otherClubId: second.clubId,
    fixture: "disposable H2",
  }),
);
