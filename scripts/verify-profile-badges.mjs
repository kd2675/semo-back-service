/** Real HTTP journey against journeyServer's disposable H2. Never writes to a deployed SEMO DB. */
import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";
const run = Date.now();
const owner = `profile-badges-owner-${run}`;
const viewer = `profile-badges-viewer-${run}`;
const owned = ["first-club", "first-meeting", "five-volunteer-hours", "first-duty"];
let requests = 0;

async function request(method, path, user, body, status = 200, headers = {}) {
  const response = await fetch(`${base}${path}`, {
    method,
    signal: AbortSignal.timeout(15000),
    headers: {
      "Content-Type": "application/json",
      ...(user
        ? {
            "X-User-Key": user,
            "X-User-Name": "same-display-name",
            "X-User-Role": "USER",
          }
        : {}),
      ...headers,
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  });

  requests++;

  const result = await response.json();

  assert.equal(response.status, status, `${method} ${path}: ${JSON.stringify(result)}`);
  assert.equal(result.success, status < 400);

  if (path.startsWith("/profile/badges/") && status === 200) {
    assert.equal(response.headers.get("cache-control"), "no-store");
  }

  return result.data;
}

const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(
  (await fixture.json()).fixture,
  "semo-disposable-h2",
  "Refusing to write outside disposable H2",
);

await request("POST", "/profile/initialize", owner);
await request("POST", "/profile/initialize", viewer);

const seed = await request("POST", "/__journey-fixture/profile-badges", owner, {}, 200, {
  "X-Journey-Fixture": "semo-disposable-h2",
});
const badgesPath = "/profile/badges/featured";

const lookup = (targets) => request("POST", "/profile/badges/lookup", viewer, { targets });

const identity = { type: "PROFILE", id: seed.profileId };

const getPublic = async () => (await lookup([identity]))[0].badges;

const ids = (result) => result.badges.map((badge) => badge.id);

const select = (badgeIds) => request("PUT", badgesPath, owner, { badgeIds });

assert.deepEqual(await getPublic(), [], "Owning trophies does not automatically publish badges");

await request("PUT", "/profile/showcase", owner, { featuredIds: owned.slice(0, 3), goalId: null });

assert.deepEqual(await getPublic(), [], "Private trophy shelf remains private");

const selected = [owned[2], owned[0], owned[1]];

assert.deepEqual(ids(await select(selected)), selected);
assert.deepEqual(
  ids(await request("GET", badgesPath, owner)),
  selected,
  "Selection persists across HTTP requests",
);
assert.deepEqual(
  (await getPublic()).map((badge) => badge.id),
  selected,
  "Another account sees the ordered public badges",
);
assert.deepEqual(
  Object.keys((await getPublic())[0]).sort(),
  ["category", "id", "tier", "title"],
  "No private trophy/activity evidence is exposed",
);
assert.deepEqual(
  ids(await request("GET", badgesPath, viewer)),
  [],
  "Matching display names do not share selections",
);

for (const invalid of [owned, [owned[0], owned[0]], ["not-owned"], [null], null]) {
  await request("PUT", badgesPath, owner, { badgeIds: invalid }, 400);
}

await request("PUT", badgesPath, viewer, { badgeIds: [owned[0]] }, 400);
await request("GET", badgesPath, null, undefined, 401);
await request("PUT", badgesPath, null, { badgeIds: [] }, 401);
await request("POST", "/profile/badges/lookup", null, { targets: [identity] }, 401);

assert.deepEqual(
  ids(await request("GET", badgesPath, owner)),
  selected,
  "Rejected writes preserve the previous selection",
);

for (const id of [0, -1, 1.5, "1", null]) {
  await request(
    "POST",
    "/profile/badges/lookup",
    viewer,
    { targets: [{ type: "PROFILE", id }] },
    400,
  );
}

await request(
  "POST",
  "/profile/badges/lookup",
  viewer,
  { targets: Array.from({ length: 101 }, (_, index) => ({ type: "PROFILE", id: index + 1 })) },
  400,
);

assert.deepEqual((await lookup([{ type: "PROFILE", id: 999999999 }]))[0].badges, []);

const alternatives = [owned.slice(0, 3), owned.slice(1, 4), [owned[3], owned[0]]];

await Promise.all(alternatives.map(select));

const finalIds = ids(await request("GET", badgesPath, owner));

assert.ok(
  alternatives.some((candidate) => JSON.stringify(candidate) === JSON.stringify(finalIds)),
  "Concurrent updates retain one complete ordered selection",
);

await select(selected);

const club = await request("POST", "/clubs", owner, {
  name: `뱃지 여정 ${run}`,
  activityCategory: "OTHER",
  visibilityStatus: "PUBLIC",
  membershipPolicy: "OPEN",
});
const path = `/clubs/${club.clubId}`;

await request("PUT", `${path}/admin/setup`, owner, { starterKey: "BASIC" });

const profile = await request("GET", `${path}/profile`, owner);

await request("POST", `${path}/join-requests`, viewer, {});

const clubIdentity = { type: "CLUB_PROFILE", id: profile.clubProfile.clubProfileId };
const mapped = await lookup([identity, clubIdentity]);

assert.deepEqual(
  mapped.map((row) => row.badges.map((badge) => badge.id)),
  [selected, selected],
  "Account and club profiles display the same selection",
);

const notice = await request("POST", `${path}/board/notices`, owner, {
  title: "대표 뱃지 작성자 확인",
  content: "작성자 식별자 검증",
  postToBoard: true,
  postToCalendar: false,
});
const detail = await request("GET", `${path}/board/notices/${notice.noticeId}`, viewer);

assert.equal(
  detail.authorClubProfileId,
  clubIdentity.id,
  "Public content carries the actual author identity",
);

await select([]);

assert.deepEqual(
  (await lookup([identity, clubIdentity])).map((row) => row.badges),
  [[], []],
  "Clearing removes badges from every identity mapping",
);

const privateShelf = await request("GET", "/profile/showcase", owner);

assert.deepEqual(
  privateShelf.featuredIds,
  owned.slice(0, 3),
  "Removing public badges preserves private trophy choices",
);
assert.deepEqual(
  ids(await select(selected)),
  selected,
  "Permanent ownership remains after removing public badges",
);

console.log(
  JSON.stringify(
    {
      passed: true,
      requests,
      coverage: [
        "explicit-publication",
        "private-shelf-isolation",
        "ordered-persistence",
        "different-viewer",
        "same-name-isolation",
        "ownership",
        "max-three",
        "authentication",
        "strict-identifiers",
        "atomic-concurrent-selection",
        "club-profile-mapping",
        "author-identity",
        "revoke-without-revoking-awards",
        "no-store",
      ],
    },
    null,
    2,
  ),
);
