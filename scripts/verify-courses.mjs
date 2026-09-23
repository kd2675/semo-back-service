/** Course enrollment acceptance against the marked disposable H2 journey server only. */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { writeFile } from "node:fs/promises";

const base = "http://127.0.0.1:30280/api/semo/v1";

assert.equal(
  (await (await fetch(`${base}/__journey-fixture`)).json()).fixture,
  "semo-disposable-h2",
);

const owner = "semo-journey-owner",
  run = Date.now();
let requests = 0;

async function api(method, path, body, user = owner, expected = 200, name = user) {
  const response = await fetch(`${base}${path}`, {
    method,
    headers: {
      "Content-Type": "application/json",
      "X-User-Key": user,
      "X-User-Name": encodeURIComponent(name),
      "X-User-Role": "USER",
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(15000),
  });
  const result = await response.json();

  requests++;

  assert.equal(response.status, expected, `${method} ${path}: ${JSON.stringify(result)}`);

  return result.data;
}

await api("POST", "/profile/initialize", undefined, owner, 200, "검증 강사");

const club = await api("POST", "/clubs", {
  name: `강의 소개 검증 ${run}`,
  membershipPolicy: "OPEN",
  activityCategory: "OTHER",
  visibilityStatus: "PUBLIC",
});
const path = `/clubs/${club.clubId}`;

await api("PUT", `${path}/features`, { enabledFeatureKeys: ["TRAINING_COURSE"] });

const users = [];

for (let i = 1; i <= 45; i++) {
  const key = `course-member-${run}-${String(i).padStart(2, "0")}`;

  users.push(key);
  await api(
    "POST",
    "/profile/initialize",
    undefined,
    key,
    200,
    `수강회원 ${String(i).padStart(2, "0")}`,
  );
  await api("POST", `${path}/join-requests`, {}, key);
}

const admin = `${path}/admin/more/courses`,
  teaching = `${path}/more/courses/teaching`,
  userPath = `${path}/more/courses`;
const candidates = await api("GET", `${admin}/instructor-candidates?page=0`);

assert.equal(candidates.items.length, 20);
assert.equal(candidates.hasNext, true);
assert.equal((await api("GET", `${admin}/instructor-candidates?page=2`)).items.length, 6);
assert.equal(
  (await api("GET", `${admin}/instructor-candidates?query=${encodeURIComponent("수강회원 45")}`))
    .items.length,
  1,
);

const self = (await api("GET", `${path}/profile`)).clubProfile;
const body = {
  requestKey: randomUUID(),
  title: "테니스 기초 레슨",
  description:
    "초보자를 위한 테니스 소개. 운동화와 라켓을 준비해주세요. 일정은 강사에게 문의하세요.",
  paymentGuide: "",
};
const source = (await api("POST", admin, body)).cohortId;

const detail = (id) => api("GET", `${teaching}/${id}`);

const command = async (id) => ({
  requestKey: randomUUID(),
  revision: (await api("GET", `${admin}/${id}`)).revision,
});

await api("GET", `${userPath}/${source}`, undefined, users[0], 404);

const assignment = {
  ...(await command(source)),
  clubProfileId: self.clubProfileId,
  displayName: "김 테니스",
  introduction: "생활체육 테니스 강사입니다.",
  contactText: "lesson@example.com\n메신저: 테니스안내",
  reason: "소개 담당 강사 배정",
};

await api("POST", `${admin}/${source}/instructors`, assignment);
await api("POST", `${teaching}/${source}/actions/publish`, await command(source));

const publicCourse = await api("GET", `${userPath}/${source}`, undefined, users[0]);

assert.equal(publicCourse.instructor.contactText, assignment.contactText);
assert.equal(publicCourse.paymentGuide, "");

for (const field of [
  "mine",
  "canApply",
  "capacity",
  "enrolled",
  "myPayments",
  "billingMonth",
  "recruitmentOpen",
  "tuitionAmount",
  "cohortLabel",
  "sessions",
]) {
  assert.equal(field in publicCourse, false, field);
}

for (const field of ["bankName", "accountNumber", "accountHolder"]) {
  assert.equal(field in publicCourse.instructor, false, field);
}

await api("GET", `${teaching}/${source}`, undefined, users[0], 403);

assert.equal(
  (await api("GET", `${userPath}?query=${encodeURIComponent("김 테니스")}`, undefined, users[0]))
    .cohorts.items.length,
  1,
);
assert.equal(
  (await api("GET", `${userPath}?query=${encodeURIComponent("초보자")}`, undefined, users[0]))
    .cohorts.items.length,
  1,
);

const feed = () =>
  api("GET", `${path}/board/public-content?kind=TRAINING_COURSE`, undefined, users[0]);

assert.equal((await feed()).items.length, 1);

await api("POST", `${teaching}/${source}/actions/hide`, await command(source));

assert.equal((await feed()).items.length, 0);

await api("GET", `${userPath}/${source}`, undefined, users[0], 404);

assert.equal((await api("GET", userPath, undefined, users[0])).cohorts.items.length, 0);
assert.equal((await detail(source)).status, "HIDDEN");

await api("PUT", `${teaching}/${source}`, {
  ...(await command(source)),
  title: body.title,
  description: body.description,
  paymentGuide: "예시은행 123-456 · 예금주 김테니스\n비용은 강사에게 문의해주세요.",
});
await api("PUT", `${admin}/${source}/instructor-profile`, {
  ...(await command(source)),
  displayName: "김 테니스",
  introduction: assignment.introduction,
  contactText: assignment.contactText,
});
await api("POST", `${teaching}/${source}/actions/publish`, await command(source));

assert.match(
  (await api("GET", `${userPath}/${source}`, undefined, users[0])).paymentGuide,
  /123-456/,
);

for (const action of ["open", "close", "start", "complete", "cancel"]) {
  await api("POST", `${teaching}/${source}/actions/${action}`, await command(source), owner, 400);
}

for (const prefix of [userPath, teaching, admin]) {
  for (const suffix of [
    "enrollments",
    "enrollments/apply",
    "enrollments/1/approve",
    "tuition-payments",
    "payments",
    "sessions",
    "history",
  ]) {
    await api("GET", `${prefix}/${source}/${suffix}`, undefined, owner, 404);
    await api("POST", `${prefix}/${source}/${suffix}`, {}, owner, 404);
  }
}

const draft = (
  await api("POST", admin, { ...body, requestKey: randomUUID(), title: "사진 기초 강의" })
).cohortId;

await api("POST", `${admin}/${draft}/instructors`, {
  ...assignment,
  ...(await command(draft)),
  contactText: "",
});
await api("POST", `${teaching}/${draft}/actions/publish`, await command(draft), owner, 400);
await writeFile(
  "/tmp/semo-course-ui-fixture.json",
  JSON.stringify({ clubId: club.clubId, source, draft, uiCourse: source, owner, users }, null, 2),
);
console.log(
  `PASS lesson introduction HTTP: ${requests} requests; hidden content blocked; no enrollment or payment routes; club ${club.clubId}`,
);
