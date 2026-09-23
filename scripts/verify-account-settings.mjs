import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";

assert.equal(
  (await (await fetch(base + "/__journey-fixture")).json()).fixture,
  "semo-disposable-h2",
);

let count = 0;

async function call(method, path, user, body, status = 200) {
  const r = await fetch(base + path, {
    method,
    headers: {
      "Content-Type": "application/json",
      "X-User-Key": user,
      "X-User-Name": user,
      "X-User-Role": "USER",
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  });
  const result = await r.json();

  count++;

  assert.equal(r.status, status, `${method} ${path}: ${JSON.stringify(result)}`);

  return result.data;
}

const owner = `settings-owner-${Date.now()}`,
  member = `settings-member-${Date.now()}`;

for (const user of [owner, member]) {
  await call("POST", "/profile/initialize", user);
}

const c = await call("POST", "/clubs", owner, {
  name: "설정 검증 모임",
  activityCategory: "OTHER",
  regionScope: "NATIONWIDE",
  visibilityStatus: "PUBLIC",
  membershipPolicy: "OPEN",
});

await call("POST", `/clubs/${c.clubId}/join-requests`, member, {});

const scope = `/profile/notification-settings?clubId=${c.clubId}`;

assert.deepEqual(await call("PUT", "/profile/notification-settings", member, { enabled: false }), {
  enabled: false,
  accountEnabled: false,
  effectiveEnabled: false,
});
assert.deepEqual(await call("PUT", scope, member, { enabled: true }), {
  enabled: true,
  accountEnabled: false,
  effectiveEnabled: false,
});

await call("PUT", "/profile/notification-settings", member, { enabled: true });

assert.equal((await call("GET", scope, member)).effectiveEnabled, true);

await call("PUT", `/clubs/${c.clubId}/profile`, member, {
  displayName: "모임 별명",
  tagline: "이 모임에서만 쓰는 소개",
});

assert.equal(
  (await call("GET", `/clubs/${c.clubId}/profile`, member)).clubProfile.tagline,
  "이 모임에서만 쓰는 소개",
);

await call(
  "POST",
  `/clubs/${c.clubId}/membership/withdrawal`,
  member,
  { confirmed: false, successorMemberId: null, closeEmptyClub: false },
  400,
);
await call("POST", `/clubs/${c.clubId}/membership/withdrawal`, member, {
  confirmed: true,
  successorMemberId: null,
  closeEmptyClub: false,
});
await call("GET", `/clubs/${c.clubId}/profile`, member, undefined, 404);
await call("POST", `/clubs/${c.clubId}/join-requests`, member, {});

const departure = await call("GET", `/clubs/${c.clubId}/membership/withdrawal`, owner);

assert.equal(departure.successors.length, 1);

await call("POST", `/clubs/${c.clubId}/membership/withdrawal`, owner, {
  confirmed: true,
  successorMemberId: departure.successors[0].clubMemberId,
  closeEmptyClub: false,
});
await call("POST", "/profile/withdrawal", owner, { confirmed: true });
await call("GET", "/profile/summary", owner, undefined, 404);
await call("POST", "/profile/initialize", owner);

assert.equal((await call("GET", "/clubs/my", owner)).length, 0);

console.log(
  `PASS: ${count} isolated HTTP requests; notification scopes, profile separation, withdrawal authorization, rejoin and ownership transfer.`,
);
