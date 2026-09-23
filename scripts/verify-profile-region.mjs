/** HTTP persistence/identity checks; accepts only the disposable H2 journey server. */
import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";
const marker = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(5000) });

assert.equal((await marker.json()).fixture, "semo-disposable-h2");

const key = `profile-region-${Date.now()}`;
let requests = 0;

async function request(method, path, body, status = 200, userKey = key) {
  const response = await fetch(`${base}${path}`, {
    method,
    headers: {
      "Content-Type": "application/json",
      ...(userKey
        ? { "X-User-Key": userKey, "X-User-Name": "region-qa", "X-User-Role": "USER" }
        : {}),
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(15000),
  });
  const result = await response.json();

  requests++;

  assert.equal(response.status, status, `${method} ${path}: ${result.message}`);

  return result.data;
}

const local = { regionScope: "OFFLINE", regionDepth1Code: "11", regionDepth2Code: "11110" };

assert.equal((await request("POST", "/profile/initialize")).activityRegion, null);
assert.equal(
  (await request("PUT", "/profile/activity-region", local)).activityRegionLabel,
  "서울특별시 종로구",
);
assert.deepEqual((await request("GET", "/profile/summary")).activityRegion, local);
assert.deepEqual((await request("POST", "/profile/initialize")).activityRegion, local);
assert.deepEqual(
  (await request("PUT", "/profile", { displayName: "새 이름", tagline: "주말 활동" }))
    .activityRegion,
  local,
);
assert.deepEqual((await request("GET", "/profile/space")).profile.activityRegion, local);

await request("POST", "/profile/initialize", undefined, 200, `${key}-other`);
await request("PUT", "/profile/activity-region", { ...local, userKey: key }, 200, `${key}-other`);
await request("PUT", "/profile/activity-region", { regionScope: "ONLINE" }, 200, `${key}-other`);

assert.deepEqual((await request("GET", "/profile/summary")).activityRegion, local);

for (const invalid of [
  { ...local, regionDepth1Code: "26" },
  { regionScope: "OFFLINE" },
  { ...local, regionScope: "ONLINE" },
  { ...local, regionScope: null },
  { regionScope: "INVALID" },
  { regionScope: "x".repeat(21) },
]) {
  await request("PUT", "/profile/activity-region", invalid, 400);
}

assert.deepEqual((await request("GET", "/profile/summary")).activityRegion, local);

await request("PUT", "/profile/activity-region", local, 401, null);

assert.equal(
  (await request("PUT", "/profile/activity-region", { regionScope: "NATIONWIDE" }))
    .activityRegionLabel,
  "전국",
);
assert.equal(
  (await request("PUT", "/profile/activity-region", { regionScope: null })).activityRegion,
  null,
);
assert.equal((await request("GET", "/profile/summary")).activityRegion, null);

console.log(
  `PASS ${requests} HTTP checks: initialization, persistence, re-login, name update, overview, account isolation, validation, authentication, clear.`,
);
