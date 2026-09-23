/** HTTP/authorization/JPA checks; refuses to write anywhere except the disposable H2 journey fixture. */
import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal((await fixture.json()).fixture, "semo-disposable-h2");

const run = Date.now();
const owner = `theme-owner-${run}`;
const applicant = `theme-applicant-${run}`;
const name = `Theme projection ${run}`;
let requests = 0;

async function request(method, path, user, body, status = 200) {
  const response = await fetch(`${base}${path}`, {
    method,
    signal: AbortSignal.timeout(15000),
    headers: {
      "Content-Type": "application/json",
      ...(user ? { "X-User-Key": user, "X-User-Name": "Theme test", "X-User-Role": "USER" } : {}),
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  });

  requests++;

  const result = await response.json();

  assert.equal(response.status, status, `${method} ${path}: ${JSON.stringify(result)}`);
  assert.equal(result.success, status < 400);

  return result.data;
}

await request("POST", "/profile/initialize", owner);
await request("POST", "/profile/initialize", applicant);

const clubs = [];

for (const themeKey of ["sports-center", "reading-library", "base-night", "base-semo"]) {
  clubs.push(
    await request("POST", "/clubs", owner, {
      name: `${name} ${themeKey}`,
      visibilityStatus: "PUBLIC",
      membershipPolicy: "APPROVAL",
      themeKey,
    }),
  );
}

const expectedThemes = Object.fromEntries(
  clubs.map((club) => [club.clubId, club.appearance.themeKey]),
);

const themeMap = (list) =>
  Object.fromEntries(
    list
      .filter((club) => club.clubId in expectedThemes)
      .map((club) => [club.clubId, club.themeKey]),
  );

assert.deepEqual(themeMap(await request("GET", "/clubs/my", owner)), expectedThemes);
assert.deepEqual(
  themeMap(
    (await request("GET", `/discovery/clubs?query=${encodeURIComponent(name)}`, applicant)).clubs,
  ),
  expectedThemes,
);
assert.deepEqual(
  themeMap(
    (await request("GET", `/clubs/discover?query=${encodeURIComponent(name)}`, applicant)).clubs,
  ),
  expectedThemes,
);

for (const club of clubs) {
  assert.equal(
    (await request("GET", `/clubs/${club.clubId}`, owner)).themeKey,
    expectedThemes[club.clubId],
  );
  assert.equal(
    (await request("GET", `/discovery/clubs/${club.clubId}`, applicant)).themeKey,
    expectedThemes[club.clubId],
  );
  assert.equal(
    (await request("GET", `/clubs/${club.clubId}/join-preview`, applicant)).club.themeKey,
    expectedThemes[club.clubId],
  );
}

const club = clubs[0];
const path = `/clubs/${club.clubId}`;

await request("POST", `${path}/join-requests`, applicant, {});

assert.equal(
  (await request("GET", "/profile/join-requests", applicant)).items[0].themeKey,
  "sports-center",
);

await request("GET", `${path}/appearance`, applicant, undefined, 404);
await request(
  "PUT",
  `${path}/admin/appearance`,
  applicant,
  { themeKey: "base-paper", expectedRevision: 1 },
  404,
);
await request("GET", "/discovery/clubs", null, undefined, 401);
await request("GET", "/clubs/my", null, undefined, 401);

const saved = await request("PUT", `${path}/admin/appearance`, owner, {
  themeKey: "base-garden",
  expectedRevision: 1,
});

assert.deepEqual(saved, { themeKey: "base-garden", revision: 2 });

expectedThemes[club.clubId] = saved.themeKey;

assert.deepEqual(themeMap(await request("GET", "/clubs/my", owner)), expectedThemes);
assert.deepEqual(
  themeMap(
    (await request("GET", `/discovery/clubs?query=${encodeURIComponent(name)}`, applicant)).clubs,
  ),
  expectedThemes,
);
assert.equal(
  (await request("GET", `/discovery/clubs/${club.clubId}`, applicant)).themeKey,
  saved.themeKey,
);
assert.equal(
  (await request("GET", `${path}/join-preview`, applicant)).club.themeKey,
  saved.themeKey,
);
assert.equal(
  (await request("GET", "/profile/join-requests", applicant)).items[0].themeKey,
  saved.themeKey,
);

await request(
  "PUT",
  `${path}/admin/appearance`,
  owner,
  { themeKey: "base-paper", expectedRevision: 1 },
  409,
);

assert.equal(
  (await request("GET", `/discovery/clubs/${club.clubId}`, applicant)).themeKey,
  saved.themeKey,
);

const privateClub = await request("POST", "/clubs", owner, {
  name: `${name} private`,
  visibilityStatus: "PRIVATE",
  membershipPolicy: "APPROVAL",
  themeKey: "base-night",
});

await request("GET", `/discovery/clubs/${privateClub.clubId}`, applicant, undefined, 404);

assert.equal(
  (
    await request("GET", `/discovery/clubs?query=${encodeURIComponent(name)}`, applicant)
  ).clubs.some((item) => item.clubId === privateClub.clubId),
  false,
);

console.log(
  JSON.stringify(
    {
      passed: true,
      requests,
      database: "disposable H2",
      themes: Object.keys(expectedThemes).length,
    },
    null,
    2,
  ),
);
