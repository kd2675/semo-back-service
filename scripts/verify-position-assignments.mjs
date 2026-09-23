/** Runs only against the disposable journeyServer, never a remote or production database. */
import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";

assert.equal(
  (await (await fetch(`${base}/__journey-fixture`)).json()).fixture,
  "semo-disposable-h2",
);

const owner = "semo-journey-owner";
const run = Date.now();
const firstUser = `member-a-${run}`;
const secondUser = `member-b-${run}`;
let requests = 0;

async function request(method, path, body, user = owner, expected = 200) {
  requests++;

  const response = await fetch(`${base}${path}`, {
    method,
    headers: {
      "Content-Type": "application/json",
      "X-User-Key": user,
      "X-User-Name": user,
      "X-User-Role": "USER",
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(15000),
  });
  const envelope = await response.json();

  assert.equal(response.status, expected, `${method} ${path}: ${JSON.stringify(envelope)}`);
  assert.equal(envelope.success, expected < 400);

  return envelope.data;
}

for (const user of [owner, firstUser, secondUser]) {
  await request("POST", "/profile/initialize", undefined, user);
}

const club = await request("POST", "/clubs", {
  name: `직책 배정 검증 ${run}`,
  activityCategory: "OTHER",
  visibilityStatus: "PUBLIC",
  membershipPolicy: "OPEN",
});
const root = `/clubs/${club.clubId}`;

await request("PUT", `${root}/admin/setup`, { starterKey: "OPERATIONS" });

for (const user of [firstUser, secondUser]) {
  await request("POST", `${root}/join-requests`, {}, user);
}

const roster = () => request("GET", `${root}/admin/members`);

const members = (await roster()).members.filter((member) => member.roleCode === "MEMBER");
const [a, b] = members;

assert.equal(members.length, 2);

const roles = `${root}/admin/more/roles`;

const roleBody = (name, code) => ({
  displayName: name,
  positionCode: code,
  iconName: "badge",
  colorHex: "#0053dd",
  featureGrants: [
    {
      featureKey: "NOTICE",
      accessLevel: "OPERATOR",
      policyVersion: 1,
      sensitivePermissionKeys: [],
    },
  ],
});

const first = (await request("POST", roles, roleBody("공지 담당", "NOTICE_FIRST"))).position;
const second = (await request("POST", roles, roleBody("콘텐츠 지원", "NOTICE_SECOND"))).position;

const change = (clubMemberId, addPositionIds = [], removePositionIds = []) => ({
  clubMemberId,
  addPositionIds,
  removePositionIds,
});

const preview = (changes) => request("POST", `${roles}/assignments/preview`, { changes });

const apply = (changes, revision) => request("PUT", `${roles}/assignments`, { changes, revision });

const initial = [change(a.clubMemberId, [first.clubPositionId, second.clubPositionId])];
const initialPreview = await preview(initial);

assert.equal(
  (await roster()).members.find((member) => member.clubMemberId === a.clubMemberId).positions
    .length,
  0,
);
assert.equal(initialPreview.members[0].addedPermissions.length, 3);

await request("POST", `${roles}/assignments/preview`, { changes: initial }, firstUser, 403);
await request("POST", `${roles}/assignments/preview`, { changes: [] }, owner, 400);
await request(
  "POST",
  `${roles}/assignments/preview`,
  { changes: [change(a.clubMemberId, [Number.MAX_SAFE_INTEGER])] },
  owner,
  400,
);
await apply(initial, initialPreview.revision);
await request(
  "PUT",
  `${roles}/assignments`,
  { changes: initial, revision: initialPreview.revision },
  owner,
  409,
);

const removal = await preview([change(a.clubMemberId, [], [first.clubPositionId])]);

assert.equal(removal.members[0].removedPermissions.length, 0);
assert.equal(removal.members[0].retainedPermissions.length, 3);

const replacement = [
  change(a.clubMemberId, [], [second.clubPositionId]),
  change(b.clubMemberId, [second.clubPositionId]),
];

await apply(replacement, (await preview(replacement)).revision);

const after = (await roster()).members;

assert.deepEqual(
  after
    .find((member) => member.clubMemberId === a.clubMemberId)
    .positions.map((position) => position.clubPositionId),
  [first.clubPositionId],
);
assert.deepEqual(
  after
    .find((member) => member.clubMemberId === b.clubMemberId)
    .positions.map((position) => position.clubPositionId),
  [second.clubPositionId],
);

const concurrent = [change(b.clubMemberId, [first.clubPositionId])];
const concurrentPreview = await preview(concurrent);
const outcomes = await Promise.all(
  [1, 2].map(() =>
    fetch(`${base}${roles}/assignments`, {
      method: "PUT",
      headers: {
        "Content-Type": "application/json",
        "X-User-Key": owner,
        "X-User-Name": owner,
        "X-User-Role": "USER",
      },
      body: JSON.stringify({ changes: concurrent, revision: concurrentPreview.revision }),
      signal: AbortSignal.timeout(15000),
    }).then((response) => response.status),
  ),
);

requests += 2;

assert.deepEqual(outcomes.sort(), [200, 409]);

const history = await request("GET", `${roles}/history`);

assert.ok(
  history.items?.length > 0 || history.histories?.length > 0,
  "Assignment history is retained",
);

console.log(
  JSON.stringify({
    result: "PASS",
    requests,
    clubId: club.clubId,
    memberIds: [a.clubMemberId, b.clubMemberId],
    positionIds: [first.clubPositionId, second.clubPositionId],
    browser: `http://127.0.0.1:31303${root}/admin/members`,
  }),
);
