/** Real discovery HTTP/DB checks against the disposable journey server only. */
import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";
const marker = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(5000) });
assert.equal((await marker.json()).fixture, "semo-disposable-h2", "Disposable H2 server required");
let requests = 0;
async function request(method, path, body, status = 200, authenticated = true) {
  const response = await fetch(`${base}${path}`, { method,
    headers: { "Content-Type": "application/json", ...(authenticated ? { "X-User-Key": "discovery-qa", "X-User-Name": "discovery-qa", "X-User-Role": "USER" } : {}) },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }), signal: AbortSignal.timeout(15000) });
  const result = await response.json(); requests++;
  assert.equal(response.status, status, `${method} ${path}: ${result.message}`);
  assert.equal(result.success, status < 400);
  return result.data;
}
await request("POST", "/profile/initialize");
const suffix = Date.now();
const ids = [];
for (let i = 1; i <= 13; i++) {
  const club = await request("POST", "/clubs", { name: `검색검증 아침 ${String(i).padStart(2, "0")} ${suffix}`, summary: "입문자와 함께하는 주말 운동",
    description: "처음 오신 분도 편하게 참여할 수 있어요.", activityCategory: "SPORTS", activityTags: ["TENNIS", "RUNNING"], affiliationType: "INDEPENDENT",
    visibilityStatus: "PUBLIC", membershipPolicy: "OPEN", regionScope: "OFFLINE", regionDepth1Code: "11", regionDepth2Code: "11110" });
  ids.push(club.clubId);
}
await request("POST", "/clubs", { name: `검색검증 온라인 책방 ${suffix}`, activityCategory: "CULTURE", activityTags: ["READING"],
  visibilityStatus: "PUBLIC", membershipPolicy: "APPROVAL", regionScope: "ONLINE" });
const privateClub = await request("POST", "/clubs", { name: `검색검증 비공개 ${suffix}`, activityCategory: "SPORTS", activityTags: ["TENNIS"],
  visibilityStatus: "PRIVATE", membershipPolicy: "APPROVAL", regionScope: "NATIONWIDE" });
const filters = `query=${encodeURIComponent(`검색검증 ${suffix} 서울 테니스 입문자`)}&category=SPORTS&tag=TENNIS&regionScope=OFFLINE&province=11&district=11110&membership=OPEN&affiliation=INDEPENDENT&sort=NAME`;
const first = await request("GET", `/discovery/clubs?${filters}`);
const second = await request("GET", `/discovery/clubs?${filters}&page=1`);
assert.equal(first.totalCount, 13); assert.equal(first.hasNext, true); assert.equal(second.hasNext, false);
assert.deepEqual([...first.clubs, ...second.clubs].map(club => club.clubId), ids);
const online = await request("GET", `/discovery/clubs?query=${encodeURIComponent(`검색검증 ${suffix} 독서`)}&regionScope=ONLINE`);
assert.equal(online.totalCount, 1);
await request("GET", `/discovery/clubs/${privateClub.clubId}`, undefined, 404);
for (const invalid of ["category=UNKNOWN", "category=CULTURE&tag=TENNIS", "district=11110", "province=26&district=11110", "regionScope=ONLINE&province=11", "sort=POPULAR", "membership=PRIVATE"]) {
  await request("GET", `/discovery/clubs?${invalid}`, undefined, 400);
}
await request("GET", "/discovery/clubs", undefined, 401, false);
console.log(`PASS ${requests} HTTP requests: combined filters, Korean tags, stable pagination, online, private detail, validation, authentication. H2/test identities only.`);
