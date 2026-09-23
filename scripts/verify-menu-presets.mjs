/** Real HTTP checks against the disposable H2 journey server only. Never writes to the configured MySQL DB. */
import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";
const run = Date.now();
const owner = "semo-journey-owner";
const other = `preset-other-${run}`;
const quotaOwner = `preset-quota-${run}`;
let requests = 0;
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(
  (await fixture.json()).fixture,
  "semo-disposable-h2",
  "Refusing to write outside the disposable fixture",
);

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
  const envelope = await response.json();

  requests++;

  if (expected !== null) {
    assert.equal(response.status, expected, `${method} ${path}: ${JSON.stringify(envelope)}`);
  }

  assert.equal(envelope.success, response.status < 400);

  return { status: response.status, data: envelope.data };
}

for (const user of [owner, other, quotaOwner]) {
  await request("POST", "/profile/initialize", user);
}

const first = (
  await request("POST", "/clubs", owner, { name: `프리셋 원본 ${run}`, membershipPolicy: "OPEN" })
).data;
const second = (
  await request("POST", "/clubs", owner, { name: `프리셋 적용 ${run}`, membershipPolicy: "OPEN" })
).data;
const original = (await request("GET", `/clubs/${first.clubId}/features`)).data;
const selection = {
  name: `회비와 업무 ${run}`,
  featureKeys: ["FINANCE", "TODO", "ROLE_MANAGEMENT"],
};
const preset = (await request("POST", "/menu-presets", owner, selection)).data;

assert.deepEqual(
  (await request("GET", `/clubs/${first.clubId}/features`)).data,
  original,
  "Saving a private preset must not change club settings",
);
assert.deepEqual(
  (await request("GET", "/menu-presets")).data.find(
    (item) => item.menuPresetId === preset.menuPresetId,
  ).featureKeys,
  selection.featureKeys,
);
assert.deepEqual((await request("GET", "/menu-presets", other)).data, []);

await request("GET", "/menu-presets", null, undefined, 401);
await request("DELETE", `/menu-presets/${preset.menuPresetId}`, other, undefined, 404);
await request("POST", "/menu-presets", owner, selection, 409);
await request(
  "POST",
  "/menu-presets",
  owner,
  { name: "잘못된 기능", featureKeys: ["NO_SUCH_FEATURE"] },
  400,
);
await request("POST", `/clubs/${second.clubId}/join-requests`, other, {});
await request(
  "PUT",
  `/clubs/${second.clubId}/features`,
  other,
  { enabledFeatureKeys: selection.featureKeys },
  403,
);

const applied = (
  await request("PUT", `/clubs/${second.clubId}/features`, owner, {
    enabledFeatureKeys: preset.featureKeys,
  })
).data;

assert.deepEqual(
  applied.filter((item) => item.enabled).map((item) => item.featureKey),
  selection.featureKeys,
);

await request("DELETE", `/menu-presets/${preset.menuPresetId}`);

assert.deepEqual(
  (await request("GET", `/clubs/${second.clubId}/features`)).data,
  applied,
  "Deleting a preset must not change its previously applied club",
);
assert.ok(
  !(await request("GET", "/menu-presets")).data.some(
    (item) => item.menuPresetId === preset.menuPresetId,
  ),
);

const duplicate = await Promise.all(
  [1, 2].map(() =>
    request(
      "POST",
      "/menu-presets",
      quotaOwner,
      { name: "동시 저장", featureKeys: ["TODO"] },
      null,
    ),
  ),
);

assert.deepEqual(duplicate.map((result) => result.status).sort(), [200, 409]);

for (let index = 1; index < 19; index++) {
  await request("POST", "/menu-presets", quotaOwner, {
    name: `구성 ${index}`,
    featureKeys: ["TODO"],
  });
}

const atLimit = await Promise.all(
  [1, 2, 3].map((index) =>
    request(
      "POST",
      "/menu-presets",
      quotaOwner,
      { name: `마지막 자리 ${index}`, featureKeys: ["TODO"] },
      null,
    ),
  ),
);

assert.deepEqual(atLimit.map((result) => result.status).sort(), [200, 409, 409]);
assert.equal((await request("GET", "/menu-presets", quotaOwner)).data.length, 20);

console.log(
  JSON.stringify({
    result: "PASS",
    requests,
    sourceClubId: first.clubId,
    targetClubId: second.clubId,
    fixture: "disposable H2",
  }),
);
