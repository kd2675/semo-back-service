/** Exercises only journeyServer's disposable H2. No alternate API/database host is accepted. */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

const base = "http://127.0.0.1:30280/api/semo/v1";
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(fixture.status, 200);
assert.equal((await fixture.json()).fixture, "semo-disposable-h2");

const run = Date.now();
const owner = "semo-journey-owner";
const mentor = `mentoring-mentor-${run}`;
const secondMentor = `mentoring-second-${run}`;
const alice = `mentoring-alice-${run}`;
const bob = `mentoring-bob-${run}`;
const carol = `mentoring-carol-${run}`;
const viewer = `mentoring-viewer-${run}`;
const manager = `mentoring-manager-${run}`;
const stranger = `mentoring-stranger-${run}`;
const mentorPrivate = `멘토 개인 등록 소개 ${run}`;
const alicePrivate = `멘티 개인 학습 목표 ${run}`;
const sharedGoal = `매칭 당사자 공유 목표 ${run}`;
let requests = 0;

async function api(method, path, body, user = owner, expected = 200) {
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
  assert.equal(typeof envelope.code, "number");
  assert.equal(typeof envelope.message, "string");

  if (response.status >= 400) {
    assert.ok(envelope.message.length > 0);

    noPrivate(envelope);
  }
  if (
    method === "GET" &&
    response.status < 400 &&
    /\/mentoring\/programs\/\d+(?:\/candidates)?(?:\?|$)/.test(path)
  ) {
    assert.match(
      response.headers.get("cache-control") ?? "",
      /(?:^|,)\s*no-store\b/i,
      "개인 등록·매칭 응답은 HTTP 캐시에 보관하지 않아야 합니다.",
    );
  }

  return { status: response.status, data: envelope.data };
}

const get = async (path, user = owner) => (await api("GET", path, undefined, user)).data;

const post = async (path, body, user = owner) => (await api("POST", path, body, user)).data;

const put = async (path, body, user = owner) => (await api("PUT", path, body, user)).data;

const replay = (actual, original) =>
  assert.deepEqual(
    actual,
    original,
    "동일 행위자와 본문의 재시도는 최초 이벤트를 반환해야 합니다.",
  );

function noPrivate(value) {
  const json = JSON.stringify(value);

  for (const note of [mentorPrivate, alicePrivate, sharedGoal]) {
    assert.ok(!json.includes(note), "공개 응답과 오류에 개인 소개·학습 목표를 공개하면 안 됩니다.");
  }
}

function dateAfter(date, days) {
  const time = new Date(`${date}T12:00:00Z`);

  time.setUTCDate(time.getUTCDate() + days);

  return time.toISOString().slice(0, 10);
}

const users = [mentor, secondMentor, alice, bob, carol, viewer, manager];

for (const user of [owner, ...users, stranger]) {
  await api("POST", "/profile/initialize", undefined, user);
}

const club = await post("/clubs", { name: `멘토링 운영 검증 ${run}`, membershipPolicy: "OPEN" });
const clubId = club.clubId;
const path = `/clubs/${clubId}`;
const memberPath = `${path}/more/mentoring`;
const adminPath = `${path}/admin/more/mentoring`;

for (const user of users) {
  await post(`${path}/join-requests`, {}, user);
}

await api("GET", memberPath, undefined, owner, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["MENTORING"] });

const roles = {};

for (const accessLevel of ["VIEWER", "MANAGER"]) {
  roles[accessLevel] = (
    await post(`${path}/admin/more/roles`, {
      displayName: `멘토링 ${accessLevel}`,
      positionCode: `MENTORING_${accessLevel}`,
      iconName: "diversity_3",
      colorHex: "#0053dd",
      featureGrants: [
        { featureKey: "MENTORING", accessLevel, policyVersion: 1, sensitivePermissionKeys: [] },
      ],
    })
  ).position;
}

const profiles = new Map();

for (const user of users) {
  profiles.set(user, (await get(`${path}/profile`, user)).clubProfile);
}

const roster = (await get(`${path}/admin/members`)).members;

const member = (user) =>
  roster.find((row) => row.clubProfileId === profiles.get(user).clubProfileId);

await put(`${path}/admin/members/${member(viewer).clubMemberId}/positions`, {
  clubPositionIds: [roles.VIEWER.clubPositionId],
});
await put(`${path}/admin/members/${member(manager).clubMemberId}/positions`, {
  clubPositionIds: [roles.MANAGER.clubPositionId],
});

const features = await get(`${path}/features`);

assert.deepEqual(
  features.filter((row) => row.enabled && !row.mandatory).map((row) => row.featureKey),
  ["MENTORING"],
);

const feature = features.find((row) => row.featureKey === "MENTORING");

assert.deepEqual(
  [feature.userPath, feature.adminPath],
  [`/clubs/${clubId}/more/mentoring`, `/clubs/${clubId}/admin/more/mentoring`],
);

await api("GET", memberPath, undefined, null, 401);
await api("GET", memberPath, undefined, stranger, 404);
await api("GET", adminPath, undefined, alice, 403);

const viewerHome = await get(adminPath, viewer);

assert.deepEqual([viewerHome.canViewAdmin, viewerHome.canManage], [true, false]);

const memberHome = await get(memberPath, alice);

assert.deepEqual(
  [memberHome.canViewAdmin, memberHome.canManage, memberHome.pendingCount],
  [false, false, 0],
);

for (const query of ["page=-1", "page=10001", "status=INVALID", `query=${"x".repeat(101)}`]) {
  await api("GET", `${memberPath}?${query}`, undefined, alice, 400);
}

const programPath = (id, admin = false) => `${admin ? adminPath : memberPath}/programs/${id}`;

const eventPath = (id, admin = false) => `${programPath(id, admin)}/events`;

const detail = (id, user = owner, admin = false) => get(programPath(id, admin), user);

const candidates = (id, user = owner, query = "") =>
  get(`${programPath(id, true)}/candidates${query}`, user);

const programBody = (title, pairs = 2, mentorCapacity = 1) => ({
  title,
  description: "서로 동의한 멘토와 멘티의 관계를 운영합니다.",
  pairCapacity: pairs,
  mentorCapacity,
  expectedVersion: null,
});

const create = (title, pairs = 2, mentorCapacity = 1) =>
  post(`${adminPath}/programs`, programBody(title, pairs, mentorCapacity));

const eventBody = (actionCode, expectedVersion, note, target = {}) => ({
  operationKey: randomUUID(),
  actionCode,
  expectedVersion,
  enrollmentId: null,
  mentorEnrollmentId: null,
  menteeEnrollmentId: null,
  matchId: null,
  note,
  ...target,
});

async function perform(
  id,
  action,
  user = owner,
  target = {},
  note = `${action} 운영 검증`,
  admin = false,
) {
  const current = await detail(id, user);
  const body = eventBody(action, current.program.version, note, target);

  return { event: await post(eventPath(id, admin), body, user), body };
}

const enroll = (id, user, role, note) => perform(id, `ENROLL_${role}`, user, {}, note);

const propose = (id, mentorId, menteeId, user = owner, note = "양쪽이 직접 수락할 매칭 제안") =>
  perform(
    id,
    "PROPOSE_MATCH",
    user,
    { mentorEnrollmentId: mentorId, menteeEnrollmentId: menteeId },
    note,
  );

async function reject(
  id,
  action,
  user = owner,
  target = {},
  expected = 409,
  note = "거부 경계 검증",
) {
  const current = await detail(id);

  return api(
    "POST",
    eventPath(id),
    eventBody(action, current.program.version, note, target),
    user,
    expected,
  );
}

const matchTarget = (proposal) => ({ matchId: proposal.event.matchId });

const assertCapacity = (program, occupied) =>
  assert.deepEqual(
    [program.occupiedPairs, program.availablePairs],
    [occupied, program.pairCapacity - occupied],
  );

const body = programBody("첫 멘토링 운영");

await api("POST", `${adminPath}/programs`, body, viewer, 403);
await api("POST", `${adminPath}/programs`, body, alice, 403);

for (const pairCapacity of [null, 0, 101, 1.5, "1", 2147483648]) {
  await api("POST", `${adminPath}/programs`, { ...body, pairCapacity }, owner, 400);
}

for (const mentorCapacity of [null, 0, 11, 1.5, "1", 2147483648]) {
  await api("POST", `${adminPath}/programs`, { ...body, mentorCapacity }, owner, 400);
}

for (const changes of [
  { title: " " },
  { title: "x".repeat(121) },
  { description: " " },
  { description: "x".repeat(2001) },
  { pairCapacity: 1, mentorCapacity: 2 },
  { expectedVersion: 0 },
]) {
  await api("POST", `${adminPath}/programs`, { ...body, ...changes }, owner, 400);
}

const main = await post(`${adminPath}/programs`, body);

assert.deepEqual([main.statusCode, main.version, main.mine], ["OPEN", 0, false]);

assertCapacity(main, 0);

const edited = await put(programPath(main.id, true), {
  ...body,
  title: "양자 동의 멘토링",
  expectedVersion: 0,
});

assert.equal(edited.version, 1);

await api("PUT", programPath(main.id, true), { ...body, expectedVersion: 0 }, owner, 409);

for (const expectedVersion of [null, -1, 0.5, "1"]) {
  await api("PUT", programPath(main.id, true), { ...body, expectedVersion }, owner, 400);
}

for (const expectedVersion of [null, undefined, -1, 0.5, "1"]) {
  await api(
    "POST",
    eventPath(main.id),
    eventBody("ENROLL_MENTOR", expectedVersion, "버전 검증"),
    mentor,
    400,
  );
}

for (const note of ["", " ", "x".repeat(1001)]) {
  await api("POST", eventPath(main.id), eventBody("ENROLL_MENTOR", 1, note), mentor, 400);
}

await api(
  "POST",
  eventPath(main.id),
  { ...eventBody("ENROLL_MENTOR", 1, "잘못된 UUID"), operationKey: "invalid" },
  mentor,
  400,
);
await api(
  "POST",
  eventPath(main.id),
  eventBody("ENROLL_MENTOR", 1, "타인을 대신 등록 금지", { enrollmentId: 1 }),
  owner,
  400,
);
await api(
  "POST",
  eventPath(main.id, true),
  eventBody("ENROLL_MENTOR", 1, "운영 경로 접근 제한"),
  mentor,
  403,
);

const mentorEnrollment = await enroll(main.id, mentor, "MENTOR", mentorPrivate);

assert.deepEqual(
  [
    mentorEnrollment.event.actionCode,
    mentorEnrollment.event.toStatusCode,
    mentorEnrollment.event.version,
  ],
  ["ENROLL_MENTOR", "ENROLLED", 2],
);
assert.deepEqual(
  [(await get(memberPath, mentor)).waitingCount, (await get(memberPath, mentor)).pendingCount],
  [1, 1],
);

replay(await post(eventPath(main.id), mentorEnrollment.body, mentor), mentorEnrollment.event);
await api("POST", eventPath(main.id), mentorEnrollment.body, secondMentor, 409);
await api(
  "POST",
  eventPath(main.id),
  { ...mentorEnrollment.body, note: "같은 UUID 다른 소개" },
  mentor,
  409,
);
await reject(main.id, "ENROLL_MENTOR", mentor);
await reject(main.id, "ENROLL_MENTEE", mentor);
await api("PUT", programPath(main.id, true), { ...body, expectedVersion: 2 }, owner, 409);

const secondEnrollment = await enroll(main.id, secondMentor, "MENTOR");
const aliceEnrollment = await enroll(main.id, alice, "MENTEE", alicePrivate);
const bobEnrollment = await enroll(main.id, bob, "MENTEE");

await reject(
  main.id,
  "PROPOSE_MATCH",
  owner,
  {
    mentorEnrollmentId: mentorEnrollment.event.enrollmentId,
    menteeEnrollmentId: mentorEnrollment.event.enrollmentId,
  },
  400,
);
await reject(
  main.id,
  "PROPOSE_MATCH",
  owner,
  {
    mentorEnrollmentId: aliceEnrollment.event.enrollmentId,
    menteeEnrollmentId: mentorEnrollment.event.enrollmentId,
  },
  400,
);

const initialCandidates = await candidates(main.id, viewer);

assert.equal(initialCandidates.mentors.length, 2);
assert.equal(initialCandidates.mentees.length, 2);

await api("GET", `${programPath(main.id, true)}/candidates`, undefined, mentor, 403);

const unrelatedBefore = await detail(main.id, carol);

assert.equal(unrelatedBefore.enrollments.length, 0);

noPrivate(unrelatedBefore);
await reject(main.id, "WITHDRAW", carol, { enrollmentId: aliceEnrollment.event.enrollmentId }, 404);

const proposal = await propose(
  main.id,
  mentorEnrollment.event.enrollmentId,
  aliceEnrollment.event.enrollmentId,
  owner,
  sharedGoal,
);
const proposed = await detail(main.id, alice);

assertCapacity(proposed.program, 1);

const aliceMatch = proposed.matches.find((row) => row.id === proposal.event.matchId);

assert.deepEqual(
  [
    aliceMatch.statusCode,
    aliceMatch.mentorAccepted,
    aliceMatch.menteeAccepted,
    aliceMatch.myRoleCode,
  ],
  ["PROPOSED", false, false, "MENTEE"],
);
assert.equal(aliceMatch.responseDueDate, dateAfter(proposed.serverToday, 7));
assert.deepEqual(
  [(await get(memberPath, alice)).waitingCount, (await get(memberPath, alice)).pendingCount],
  [0, 1],
);
assert.ok(proposed.enrollments.every((row) => row.mine));
assert.ok(
  !JSON.stringify(proposed).includes(mentorPrivate),
  "매칭 상대라도 개인 등록 소개까지 자동 공개하면 안 됩니다.",
);
assert.ok(!JSON.stringify(await detail(main.id, mentor)).includes(alicePrivate));

const unrelated = await detail(main.id, carol);

assert.deepEqual([unrelated.enrollments.length, unrelated.matches.length], [0, 0]);

noPrivate(unrelated);

assert.ok(unrelated.events.every((row) => ["CREATE", "UPDATE"].includes(row.actionCode)));
assert.ok(
  unrelated.events.every((row) =>
    [row.note, row.actorName, row.mentorName, row.menteeName].every((value) => value === ""),
  ),
);

noPrivate(await get(memberPath, carol));

assert.equal(
  (await get(`${memberPath}?query=${encodeURIComponent(alicePrivate)}`, carol)).programs.length,
  0,
);
assert.equal(
  (await get(`${memberPath}?myOnly=true&status=ALL`, owner)).programs.length,
  0,
  "운영자로 제안만 한 프로그램은 본인 참여가 아닙니다.",
);
assert.equal(
  (await candidates(main.id)).mentors.some((row) => row.id === mentorEnrollment.event.enrollmentId),
  false,
);
assert.equal(
  (await candidates(main.id)).mentees.some((row) => row.id === aliceEnrollment.event.enrollmentId),
  false,
);

await reject(main.id, "WITHDRAW", mentor, { enrollmentId: mentorEnrollment.event.enrollmentId });
await reject(main.id, "WITHDRAW", owner, { enrollmentId: aliceEnrollment.event.enrollmentId });
await reject(main.id, "CLOSE_PROGRAM");

for (const action of [
  "ACCEPT_MATCH",
  "DECLINE_MATCH",
  "END_MATCH",
  "CANCEL_MATCH",
  "EXPIRE_MATCH",
]) {
  await reject(main.id, action, carol, matchTarget(proposal), 404);
}

await reject(main.id, "ACCEPT_MATCH", owner, matchTarget(proposal), 403);
await reject(main.id, "CANCEL_MATCH", viewer, matchTarget(proposal), 403);
await reject(
  main.id,
  "PROPOSE_MATCH",
  viewer,
  {
    mentorEnrollmentId: secondEnrollment.event.enrollmentId,
    menteeEnrollmentId: bobEnrollment.event.enrollmentId,
  },
  403,
);
await reject(main.id, "PROPOSE_MATCH", owner, {
  mentorEnrollmentId: mentorEnrollment.event.enrollmentId,
  menteeEnrollmentId: bobEnrollment.event.enrollmentId,
});
await reject(main.id, "PROPOSE_MATCH", owner, {
  mentorEnrollmentId: secondEnrollment.event.enrollmentId,
  menteeEnrollmentId: aliceEnrollment.event.enrollmentId,
});
await reject(main.id, "EXPIRE_MATCH", owner, matchTarget(proposal));

const aliceAccept = await perform(main.id, "ACCEPT_MATCH", alice, matchTarget(proposal));

assert.equal(aliceAccept.event.toStatusCode, "PROPOSED");
assert.equal(
  (await get(memberPath, alice)).pendingCount,
  0,
  "자신이 수락한 뒤 상대 응답만 기다릴 때는 내 응답 대기에서 제외합니다.",
);

await reject(main.id, "ACCEPT_MATCH", alice, matchTarget(proposal));
replay(await post(eventPath(main.id), aliceAccept.body, alice), aliceAccept.event);

const mentorAccept = await perform(main.id, "ACCEPT_MATCH", mentor, matchTarget(proposal));

assert.equal(mentorAccept.event.toStatusCode, "ACTIVE");

const active = (await detail(main.id, mentor)).matches.find(
  (row) => row.id === proposal.event.matchId,
);

assert.deepEqual(
  [active.statusCode, active.mentorAccepted, active.menteeAccepted],
  ["ACTIVE", true, true],
);
assert.equal((await get(memberPath, alice)).pendingCount, 1);

await reject(main.id, "DECLINE_MATCH", alice, matchTarget(proposal));
await reject(main.id, "CANCEL_MATCH", owner, matchTarget(proposal));
await reject(main.id, "EXPIRE_MATCH", owner, matchTarget(proposal));

const end = await perform(
  main.id,
  "END_MATCH",
  alice,
  matchTarget(proposal),
  "학습 목표를 정리해 관계를 종료합니다.",
);

assert.equal(end.event.toStatusCode, "ENDED");

assertCapacity((await detail(main.id)).program, 0);
replay(await post(eventPath(main.id), mentorAccept.body, mentor), mentorAccept.event);
await reject(main.id, "ACCEPT_MATCH", mentor, matchTarget(proposal));

const rematch = await propose(
  main.id,
  mentorEnrollment.event.enrollmentId,
  aliceEnrollment.event.enrollmentId,
);

assert.notEqual(rematch.event.matchId, proposal.event.matchId);

const rematchRow = (await detail(main.id, alice)).matches.find(
  (row) => row.id === rematch.event.matchId,
);

assert.deepEqual([rematchRow.mentorAccepted, rematchRow.menteeAccepted], [false, false]);

await perform(main.id, "ACCEPT_MATCH", mentor, matchTarget(rematch));
await perform(
  main.id,
  "DECLINE_MATCH",
  mentor,
  matchTarget(rematch),
  "먼저 수락했어도 상대 응답 전에는 철회합니다.",
);
assertCapacity((await detail(main.id)).program, 0);

const withdrawal = await perform(main.id, "WITHDRAW", alice, {
  enrollmentId: aliceEnrollment.event.enrollmentId,
});
const changedRole = await enroll(main.id, alice, "MENTOR", "새 등록에서 역할을 변경합니다.");

assert.notEqual(changedRole.event.enrollmentId, aliceEnrollment.event.enrollmentId);

const aliceHistory = await detail(main.id, alice);

assert.ok(
  aliceHistory.matches.some(
    (row) => row.id === proposal.event.matchId && row.myRoleCode === "MENTEE",
  ),
);

replay(await post(eventPath(main.id), aliceAccept.body, alice), aliceAccept.event);
replay(await post(eventPath(main.id), withdrawal.body, alice), withdrawal.event);

const focusedMatch = await get(
  `${programPath(main.id)}?matchId=${proposal.event.matchId}&matchPage=10000`,
  alice,
);

assert.deepEqual(
  focusedMatch.matches.map((row) => row.id),
  [proposal.event.matchId],
);

await api(
  "GET",
  `${programPath(main.id)}?matchId=${proposal.event.matchId}`,
  undefined,
  carol,
  404,
);

// Program capacity and mentor capacity are independent, and pending consent reserves both.
const capProgram = await create("프로그램 마지막 매칭 자리", 1, 1);
const capMentor = await enroll(capProgram.id, mentor, "MENTOR");
const capOtherMentor = await enroll(capProgram.id, secondMentor, "MENTOR");
const capAlice = await enroll(capProgram.id, alice, "MENTEE");
const capBob = await enroll(capProgram.id, bob, "MENTEE");
const capVersion = (await detail(capProgram.id)).program.version;
const capBodies = [
  [capMentor, capAlice],
  [capOtherMentor, capBob],
].map(([m, t]) =>
  eventBody("PROPOSE_MATCH", capVersion, "마지막 자리 동시 제안", {
    mentorEnrollmentId: m.event.enrollmentId,
    menteeEnrollmentId: t.event.enrollmentId,
  }),
);
const capAttempts = await Promise.all(
  capBodies.map((entry) => api("POST", eventPath(capProgram.id), entry, owner, null)),
);

assert.deepEqual(capAttempts.map((row) => row.status).sort(), [200, 409]);

const capAfter = await detail(capProgram.id);

assertCapacity(capAfter.program, 1);

assert.deepEqual([capAfter.program.version, capAfter.matches.length], [capVersion + 1, 1]);

const capLoser = capAttempts.findIndex((row) => row.status === 409);

await api(
  "POST",
  eventPath(capProgram.id),
  { ...capBodies[capLoser], operationKey: randomUUID(), expectedVersion: capAfter.program.version },
  owner,
  409,
);

assert.deepEqual(await detail(capProgram.id), capAfter);

// Mentor capacity must also hold when the program still has spare pair capacity.
const mentorCapProgram = await create("멘토 개인 정원 동시 제안", 3, 1);
const limitedMentor = await enroll(mentorCapProgram.id, mentor, "MENTOR");
const limitedMentees = [
  await enroll(mentorCapProgram.id, alice, "MENTEE"),
  await enroll(mentorCapProgram.id, bob, "MENTEE"),
];
const mentorCapVersion = (await detail(mentorCapProgram.id)).program.version;
const mentorCapBodies = limitedMentees.map((row) =>
  eventBody("PROPOSE_MATCH", mentorCapVersion, "멘토 한 자리 동시 예약", {
    mentorEnrollmentId: limitedMentor.event.enrollmentId,
    menteeEnrollmentId: row.event.enrollmentId,
  }),
);
const mentorCapAttempts = await Promise.all(
  mentorCapBodies.map((entry) => api("POST", eventPath(mentorCapProgram.id), entry, owner, null)),
);

assert.deepEqual(mentorCapAttempts.map((row) => row.status).sort(), [200, 409]);

const mentorCapAfter = await detail(mentorCapProgram.id);

assertCapacity(mentorCapAfter.program, 1);
await api(
  "POST",
  eventPath(mentorCapProgram.id),
  {
    ...mentorCapBodies[mentorCapAttempts.findIndex((row) => row.status === 409)],
    expectedVersion: mentorCapAfter.program.version,
    operationKey: randomUUID(),
  },
  owner,
  409,
);

assert.deepEqual(await detail(mentorCapProgram.id), mentorCapAfter);

// One mentee cannot be proposed to two mentors, even while both still await consent.
const singleProgram = await create("멘티 단일 진행 관계", 3, 2);
const singleMentor = await enroll(singleProgram.id, mentor, "MENTOR");
const singleOther = await enroll(singleProgram.id, secondMentor, "MENTOR");
const singleAlice = await enroll(singleProgram.id, alice, "MENTEE");
const singleVersion = (await detail(singleProgram.id)).program.version;
const singleBodies = [singleMentor, singleOther].map((row) =>
  eventBody("PROPOSE_MATCH", singleVersion, "같은 멘티 동시 제안", {
    mentorEnrollmentId: row.event.enrollmentId,
    menteeEnrollmentId: singleAlice.event.enrollmentId,
  }),
);
const singleAttempts = await Promise.all(
  singleBodies.map((entry) => api("POST", eventPath(singleProgram.id), entry, owner, null)),
);

assert.deepEqual(singleAttempts.map((row) => row.status).sort(), [200, 409]);

const singleAfter = await detail(singleProgram.id);

assertCapacity(singleAfter.program, 1);
await api(
  "POST",
  eventPath(singleProgram.id),
  {
    ...singleBodies[singleAttempts.findIndex((row) => row.status === 409)],
    expectedVersion: singleAfter.program.version,
    operationKey: randomUUID(),
  },
  owner,
  409,
);

// Two simultaneous acceptances must preserve the first consent and activate exactly once after refresh.
const consentProgram = await create("양쪽 동시 수락", 1, 1);
const consentMentor = await enroll(consentProgram.id, mentor, "MENTOR");
const consentAlice = await enroll(consentProgram.id, alice, "MENTEE");
const consentProposal = await propose(
  consentProgram.id,
  consentMentor.event.enrollmentId,
  consentAlice.event.enrollmentId,
);
const consentVersion = (await detail(consentProgram.id)).program.version;
const consentBodies = [mentor, alice].map(() =>
  eventBody("ACCEPT_MATCH", consentVersion, "각 당사자의 동의", matchTarget(consentProposal)),
);
const consentAttempts = await Promise.all(
  consentBodies.map((entry, index) =>
    api("POST", eventPath(consentProgram.id), entry, [mentor, alice][index], null),
  ),
);

assert.deepEqual(consentAttempts.map((row) => row.status).sort(), [200, 409]);

const consentPartial = await detail(consentProgram.id);

assert.equal(consentPartial.matches[0].statusCode, "PROPOSED");
assert.equal(
  Number(consentPartial.matches[0].mentorAccepted) +
    Number(consentPartial.matches[0].menteeAccepted),
  1,
);

const consentLoser = consentAttempts.findIndex((row) => row.status === 409);

await perform(
  consentProgram.id,
  "ACCEPT_MATCH",
  [mentor, alice][consentLoser],
  matchTarget(consentProposal),
);

const consentActive = await detail(consentProgram.id);

assert.deepEqual(
  [consentActive.matches[0].statusCode, consentActive.program.version],
  ["ACTIVE", consentVersion + 2],
);
assert.equal(
  consentActive.events.filter(
    (row) => row.actionCode === "ACCEPT_MATCH" && row.toStatusCode === "ACTIVE",
  ).length,
  1,
);

await perform(consentProgram.id, "END_MATCH", alice, matchTarget(consentProposal));

const decisionProposal = await propose(
  consentProgram.id,
  consentMentor.event.enrollmentId,
  consentAlice.event.enrollmentId,
);
const decisionVersion = (await detail(consentProgram.id)).program.version;
const decisionBodies = [
  eventBody(
    "ACCEPT_MATCH",
    decisionVersion,
    "멘토 수락과 멘티 거절 경합",
    matchTarget(decisionProposal),
  ),
  eventBody(
    "DECLINE_MATCH",
    decisionVersion,
    "원치 않는 관계를 거절",
    matchTarget(decisionProposal),
  ),
];
const decisionAttempts = await Promise.all(
  decisionBodies.map((entry, index) =>
    api("POST", eventPath(consentProgram.id), entry, [mentor, alice][index], null),
  ),
);

assert.deepEqual(decisionAttempts.map((row) => row.status).sort(), [200, 409]);

if (decisionAttempts[0].status === 200) {
  await perform(consentProgram.id, "DECLINE_MATCH", alice, matchTarget(decisionProposal));
}

const declinedDecision = (await detail(consentProgram.id)).matches.find(
  (row) => row.id === decisionProposal.event.matchId,
);

assert.equal(declinedDecision.statusCode, "DECLINED");

assertCapacity((await detail(consentProgram.id)).program, 0);
await reject(consentProgram.id, "ACCEPT_MATCH", mentor, matchTarget(decisionProposal));

// One member cannot race into two active enrollment roles in the same program.
const roleProgram = await create("동일 회원 역할 동시 등록");
const roleBodies = ["ENROLL_MENTOR", "ENROLL_MENTEE"].map((action) =>
  eventBody(action, 0, "한 프로그램 한 역할"),
);
const roleAttempts = await Promise.all(
  roleBodies.map((entry) => api("POST", eventPath(roleProgram.id), entry, carol, null)),
);

assert.deepEqual(roleAttempts.map((row) => row.status).sort(), [200, 409]);

const roleAfter = await detail(roleProgram.id);

assert.deepEqual(
  [roleAfter.program.version, roleAfter.enrollments.length, roleAfter.events.length],
  [1, 1, 2],
);

await api(
  "POST",
  eventPath(roleProgram.id),
  {
    ...roleBodies[roleAttempts.findIndex((row) => row.status === 409)],
    expectedVersion: 1,
    operationKey: randomUUID(),
  },
  carol,
  409,
);

assert.deepEqual(await detail(roleProgram.id), roleAfter);

// UUID scope is the whole club: cross-program conflict must not create a losing enrollment.
const keyPrograms = [await create("작업 번호 범위 A"), await create("작업 번호 범위 B")];
const collisionBody = eventBody("ENROLL_MENTOR", 0, "같은 UUID의 다른 프로그램 등록");
const collisionAttempts = await Promise.all(
  keyPrograms.map((row) => api("POST", eventPath(row.id), collisionBody, mentor, null)),
);

assert.deepEqual(collisionAttempts.map((row) => row.status).sort(), [200, 409]);

for (const [index, row] of keyPrograms.entries()) {
  const current = await detail(row.id);

  assert.deepEqual(
    [current.program.version, current.enrollments.length, current.events.length],
    collisionAttempts[index].status === 200 ? [1, 1, 2] : [0, 0, 1],
  );
}

const exactProgram = await create("동일 등록 응답 유실 재시도");
const exactBody = eventBody("ENROLL_MENTEE", 0, "같은 등록 요청 재시도");
const exactResults = await Promise.all(
  [0, 1].map(() => post(eventPath(exactProgram.id), exactBody, bob)),
);

replay(exactResults[0], exactResults[1]);

const exactAfter = await detail(exactProgram.id);

assert.deepEqual(
  [exactAfter.program.version, exactAfter.enrollments.length, exactAfter.events.length],
  [1, 1, 2],
);

for (const enrollmentId of [null, -1, 1.5, "1", 9223372036854776000]) {
  await api(
    "POST",
    eventPath(exactProgram.id),
    eventBody("WITHDRAW", 1, "등록 식별자 검증", { enrollmentId }),
    bob,
    400,
  );
}

await reject(
  exactProgram.id,
  "WITHDRAW",
  owner,
  { enrollmentId: mentorEnrollment.event.enrollmentId },
  404,
);
await api(
  "GET",
  `${programPath(exactProgram.id)}?matchId=${proposal.event.matchId}`,
  undefined,
  owner,
  404,
);
await reject(
  exactProgram.id,
  "PROPOSE_MATCH",
  owner,
  {
    mentorEnrollmentId: mentorEnrollment.event.enrollmentId,
    menteeEnrollmentId: exactResults[0].enrollmentId,
  },
  404,
);

async function deadline(id, phase) {
  const response = await fetch(
    `${base}/__journey-fixture/mentoring/${id}/expired?clubId=${clubId}&phase=${phase}`,
    {
      method: "POST",
      headers: { "X-Journey-Fixture": "semo-disposable-h2" },
      signal: AbortSignal.timeout(5000),
    },
  );

  requests++;

  assert.equal(response.status, 200);

  const value = await response.json();

  assert.equal(value.fixture, "semo-disposable-h2");
  assert.equal(value.updated, 1);
}

const deadlineProgram = await create("한국 날짜 응답 기한", 1, 1);
const deadlineMentor = await enroll(deadlineProgram.id, mentor, "MENTOR");
const deadlineAlice = await enroll(deadlineProgram.id, alice, "MENTEE");
const deadlineBob = await enroll(deadlineProgram.id, bob, "MENTEE");
const dueProposal = await propose(
  deadlineProgram.id,
  deadlineMentor.event.enrollmentId,
  deadlineAlice.event.enrollmentId,
);

await deadline(dueProposal.event.matchId, "DUE");

assert.equal(
  (await detail(deadlineProgram.id)).matches[0].responseDueDate,
  (await detail(deadlineProgram.id)).serverToday,
);

await reject(deadlineProgram.id, "EXPIRE_MATCH", owner, matchTarget(dueProposal));
await perform(deadlineProgram.id, "ACCEPT_MATCH", mentor, matchTarget(dueProposal));
await perform(deadlineProgram.id, "ACCEPT_MATCH", alice, matchTarget(dueProposal));
await perform(deadlineProgram.id, "END_MATCH", owner, matchTarget(dueProposal));

const expiredProposal = await propose(
  deadlineProgram.id,
  deadlineMentor.event.enrollmentId,
  deadlineAlice.event.enrollmentId,
);

await deadline(expiredProposal.event.matchId, "EXPIRED");
await reject(deadlineProgram.id, "ACCEPT_MATCH", alice, matchTarget(expiredProposal));
assertCapacity((await detail(deadlineProgram.id)).program, 1);
await reject(deadlineProgram.id, "PROPOSE_MATCH", owner, {
  mentorEnrollmentId: deadlineMentor.event.enrollmentId,
  menteeEnrollmentId: deadlineBob.event.enrollmentId,
});

assert.ok((await get(adminPath)).overdueCount >= 1);
assert.equal((await get(memberPath, alice)).overdueCount, 0);

const expired = await perform(
  deadlineProgram.id,
  "EXPIRE_MATCH",
  owner,
  matchTarget(expiredProposal),
);

assert.equal(expired.event.toStatusCode, "EXPIRED");

assertCapacity((await detail(deadlineProgram.id)).program, 0);

const declineOverdue = await propose(
  deadlineProgram.id,
  deadlineMentor.event.enrollmentId,
  deadlineBob.event.enrollmentId,
);

await deadline(declineOverdue.event.matchId, "EXPIRED");
await perform(deadlineProgram.id, "DECLINE_MATCH", bob, matchTarget(declineOverdue));
assertCapacity((await detail(deadlineProgram.id)).program, 0);

// A dormant counterpart must not trap the other participant or operator in a live relationship.
const dormantProgram = await create("상대 비활성 후 안전한 관계 종료", 1, 1);
const dormantMentor = await enroll(dormantProgram.id, mentor, "MENTOR");
const dormantAlice = await enroll(dormantProgram.id, alice, "MENTEE");
const dormantProposal = await propose(
  dormantProgram.id,
  dormantMentor.event.enrollmentId,
  dormantAlice.event.enrollmentId,
);

await perform(dormantProgram.id, "ACCEPT_MATCH", alice, matchTarget(dormantProposal));
await put(`${path}/admin/members/${member(mentor).clubMemberId}/status`, {
  membershipStatus: "DORMANT",
});
await api("POST", eventPath(dormantProgram.id), dormantMentor.body, mentor, 404);

assert.equal((await candidates(dormantProgram.id)).mentors.length, 0);

await perform(dormantProgram.id, "DECLINE_MATCH", alice, matchTarget(dormantProposal));
await reject(dormantProgram.id, "PROPOSE_MATCH", owner, {
  mentorEnrollmentId: dormantMentor.event.enrollmentId,
  menteeEnrollmentId: dormantAlice.event.enrollmentId,
});
await put(`${path}/admin/members/${member(mentor).clubMemberId}/status`, {
  membershipStatus: "ACTIVE",
});

const activeDormant = await propose(
  dormantProgram.id,
  dormantMentor.event.enrollmentId,
  dormantAlice.event.enrollmentId,
);

await perform(dormantProgram.id, "ACCEPT_MATCH", mentor, matchTarget(activeDormant));
await perform(dormantProgram.id, "ACCEPT_MATCH", alice, matchTarget(activeDormant));
await put(`${path}/admin/members/${member(mentor).clubMemberId}/status`, {
  membershipStatus: "DORMANT",
});
await perform(dormantProgram.id, "END_MATCH", alice, matchTarget(activeDormant));
await perform(dormantProgram.id, "WITHDRAW", owner, {
  enrollmentId: dormantMentor.event.enrollmentId,
});
await put(`${path}/admin/members/${member(mentor).clubMemberId}/status`, {
  membershipStatus: "ACTIVE",
});

// Removing operational access must revoke admin replay; participant history remains owner-scoped.
const revokeProgram = await create("운영 권한 회수 경계");
const revokeMentor = await enroll(revokeProgram.id, mentor, "MENTOR");
const revokeAlice = await enroll(revokeProgram.id, alice, "MENTEE");
const operatorProposal = await perform(
  revokeProgram.id,
  "PROPOSE_MATCH",
  manager,
  {
    mentorEnrollmentId: revokeMentor.event.enrollmentId,
    menteeEnrollmentId: revokeAlice.event.enrollmentId,
  },
  "위임 운영자의 제안",
  true,
);

await put(`${path}/admin/members/${member(manager).clubMemberId}/positions`, {
  clubPositionIds: [],
});
await api("POST", eventPath(revokeProgram.id, true), operatorProposal.body, manager, 403);
await api("GET", programPath(revokeProgram.id, true), undefined, manager, 403);

const revokedManager = await detail(revokeProgram.id, manager);

assert.deepEqual([revokedManager.enrollments.length, revokedManager.matches.length], [0, 0]);
assert.ok(
  !revokedManager.events.some((row) => row.id === operatorProposal.event.id),
  "과거 운영 행위자라는 이유로 당사자 개인정보를 계속 조회하면 안 됩니다.",
);

await perform(revokeProgram.id, "CANCEL_MATCH", owner, matchTarget(operatorProposal));

const selfViewer = await perform(
  revokeProgram.id,
  "ENROLL_MENTOR",
  viewer,
  {},
  "조회 담당자의 본인 등록",
  true,
);

await put(`${path}/admin/members/${member(viewer).clubMemberId}/positions`, {
  clubPositionIds: [],
});
await api("POST", eventPath(revokeProgram.id, true), selfViewer.body, viewer, 403);
replay(await post(eventPath(revokeProgram.id), selfViewer.body, viewer), selfViewer.event);

// More than 30 enrolled members must all withdraw when the program closes.
const bulkProgram = await create("31명 참여 등록 일괄 종료", 100, 10);

for (let index = 0; index < 31; index++) {
  const user = `mentoring-bulk-${run}-${index}`;

  await api("POST", "/profile/initialize", undefined, user);
  await post(`${path}/join-requests`, {}, user);
  await post(
    eventPath(bulkProgram.id),
    eventBody("ENROLL_MENTEE", index, "매칭을 기다리는 등록"),
    user,
  );
}

const bulkBefore = await detail(bulkProgram.id);

assert.deepEqual([bulkBefore.enrollments.length, bulkBefore.hasMoreEnrollments], [30, true]);

const candidateFirst = await candidates(bulkProgram.id);
const candidateSecond = await candidates(bulkProgram.id, owner, "?menteePage=1");

assert.deepEqual(
  [
    candidateFirst.mentees.length,
    candidateFirst.hasMoreMentees,
    candidateSecond.mentees.length,
    candidateSecond.hasMoreMentees,
  ],
  [30, true, 1, false],
);
assert.equal(
  new Set([...candidateFirst.mentees, ...candidateSecond.mentees].map((row) => row.id)).size,
  31,
);

const bulkClose = await perform(bulkProgram.id, "CLOSE_PROGRAM");
const bulkFirst = await detail(bulkProgram.id);
const bulkSecond = await get(`${programPath(bulkProgram.id)}?enrollmentPage=1`);
const bulkEnrollments = [...bulkFirst.enrollments, ...bulkSecond.enrollments];

assert.equal(bulkFirst.program.statusCode, "CLOSED");
assert.equal(bulkEnrollments.length, 31);
assert.ok(
  bulkEnrollments.every((row) => row.statusCode === "WITHDRAWN" && row.availableSlots === 0),
);
assert.equal(new Set(bulkEnrollments.map((row) => row.id)).size, 31);

let allBulkEvents = [...bulkFirst.events],
  page = 0,
  hasMore = bulkFirst.hasMoreEvents;

while (hasMore) {
  assert.ok(page < 10, "이벤트 페이지가 종료되지 않습니다.");

  const next = await get(`${programPath(bulkProgram.id)}?eventPage=${++page}`);

  allBulkEvents.push(...next.events);
  hasMore = next.hasMoreEvents;
}

assert.equal(allBulkEvents.filter((row) => row.actionCode === "WITHDRAW").length, 31);
assert.equal(new Set(allBulkEvents.map((row) => row.id)).size, allBulkEvents.length);
assert.ok(
  allBulkEvents
    .filter((row) => row.actionCode === "WITHDRAW")
    .every((row) => row.version === bulkClose.event.version),
);

replay(await post(eventPath(bulkProgram.id), bulkClose.body), bulkClose.event);
await reject(bulkProgram.id, "ENROLL_MENTEE", carol);
await api(
  "PUT",
  programPath(bulkProgram.id, true),
  { ...programBody("종결 후 변경"), expectedVersion: bulkFirst.program.version },
  owner,
  409,
);

const selectedClosed = await get(
  `${memberPath}?programId=${bulkProgram.id}&status=OPEN&query=없는검색`,
  carol,
);

assert.deepEqual(
  selectedClosed.programs.map((row) => row.id),
  [bulkProgram.id],
);

for (const query of ["enrollmentPage=-1", "matchPage=10001", "eventPage=-1"]) {
  await api("GET", `${programPath(main.id)}?${query}`, undefined, owner, 400);
}

for (const query of ["mentorPage=-1", "menteePage=10001"]) {
  await api("GET", `${programPath(main.id, true)}/candidates?${query}`, undefined, owner, 400);
}

// Public program pages do not expose individual enrollments or relationship notes.
const feedPrefix = `멘토링 페이지 ${run}`;
const feedPrograms = [];

for (let index = 0; index < 31; index++) {
  feedPrograms.push(await create(`${feedPrefix} ${index}`));
}

const feedQuery = `query=${encodeURIComponent(feedPrefix)}`;
const feedFirst = await get(`${memberPath}?${feedQuery}&page=0`, carol);
const feedSecond = await get(`${memberPath}?${feedQuery}&page=1`, carol);

assert.deepEqual(
  [feedFirst.programs.length, feedFirst.hasMore, feedSecond.programs.length, feedSecond.hasMore],
  [30, true, 1, false],
);
assert.deepEqual(
  [...feedFirst.programs, ...feedSecond.programs].map((row) => row.id).sort((a, b) => a - b),
  feedPrograms.map((row) => row.id).sort((a, b) => a - b),
);
assert.equal((await get(`${memberPath}?${feedQuery}&myOnly=true`, carol)).programs.length, 0);

noPrivate(feedFirst);
noPrivate(feedSecond);

const otherClub = await post("/clubs", { name: `멘토링 타 모임 ${run}`, membershipPolicy: "OPEN" });
const otherPath = `/clubs/${otherClub.clubId}`;

await put(`${otherPath}/features`, { enabledFeatureKeys: ["MENTORING"] });
await api("GET", `${otherPath}/more/mentoring/programs/${main.id}`, undefined, owner, 404);
await api(
  "POST",
  `${otherPath}/more/mentoring/programs/${main.id}/events`,
  eventBody("CLOSE_PROGRAM", 0, "다른 모임 프로그램"),
  owner,
  404,
);

const otherProgram = await post(
  `${otherPath}/admin/more/mentoring/programs`,
  programBody("다른 모임 독립 작업 번호"),
);
const otherEnrollment = await post(
  `${otherPath}/more/mentoring/programs/${otherProgram.id}/events`,
  collisionBody,
);

assert.equal(otherEnrollment.toStatusCode, "ENROLLED");

const beforeOff = await detail(main.id, alice);

await put(`${path}/features`, { enabledFeatureKeys: [] });

for (const target of [
  memberPath,
  adminPath,
  programPath(main.id),
  `${programPath(main.id, true)}/candidates`,
]) {
  await api("GET", target, undefined, owner, 403);
}

await api("POST", eventPath(main.id), aliceAccept.body, alice, 403);
await api("POST", eventPath(bulkProgram.id), bulkClose.body, owner, 403);
await api("POST", `${adminPath}/programs`, programBody("기능 중지 후 생성"), owner, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["MENTORING"] });

assert.deepEqual(await detail(main.id, alice), beforeOff);
assert.deepEqual(await detail(bulkProgram.id), bulkFirst);

replay(await post(eventPath(main.id), aliceAccept.body, alice), aliceAccept.event);

assert.ok(
  (await get(`${path}/more/summary`)).features.some((row) => row.featureKey === "MENTORING"),
);

console.log(
  JSON.stringify(
    {
      result: "PASS",
      requests,
      clubId,
      programId: main.id,
      matchId: proposal.event.matchId,
      bulkProgramId: bulkProgram.id,
      owner,
      mentor,
      secondMentor,
      alice,
      bob,
      carol,
      viewer,
      manager,
      capacityStatuses: capAttempts.map((row) => row.status),
      menteeStatuses: singleAttempts.map((row) => row.status),
      consentStatuses: consentAttempts.map((row) => row.status),
      operationStatuses: collisionAttempts.map((row) => row.status),
    },
    null,
    2,
  ),
);
