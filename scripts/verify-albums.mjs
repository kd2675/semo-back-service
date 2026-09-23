import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { writeFile } from "node:fs/promises";

const base = "http://127.0.0.1:30280/api/semo/v1";

assert.equal(
  (await (await fetch(`${base}/__journey-fixture`)).json()).fixture,
  "semo-disposable-h2",
);
assert.equal(
  (await (await fetch("http://127.0.0.1:38081/__fixture")).json()).fixture,
  "semo-album-image-mock",
);

const owner = "semo-journey-owner",
  alice = `album-member-${Date.now()}`,
  bob = `album-other-${Date.now()}`;
let requests = 0;

const headers = (user) => ({
  "Content-Type": "application/json",
  "X-User-Key": user,
  "X-User-Name": encodeURIComponent(user === owner ? "앨범 운영자" : "활동 회원"),
  "X-User-Role": "USER",
});

async function api(method, path, body, user = owner, status = 200) {
  const res = await fetch(base + path, {
    method,
    headers: headers(user),
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(15000),
  });
  const data = await res.json();

  requests++;

  assert.equal(res.status, status, `${method} ${path}: ${JSON.stringify(data)}`);

  return data.data;
}

await api("POST", "/profile/initialize");

const club = await api("POST", "/clubs", {
  name: "활동 앨범 검증",
  membershipPolicy: "OPEN",
  activityCategory: "OTHER",
  visibilityStatus: "PUBLIC",
});
const root = `/clubs/${club.clubId}`;

for (const key of [alice, bob]) {
  await api("POST", "/profile/initialize", undefined, key);
  await api("POST", `${root}/join-requests`, {}, key);
}

await api("PUT", `${root}/features`, {
  enabledFeatureKeys: ["ACTIVITY_ALBUM", "NOTICE", "SCHEDULE_MANAGE"],
});

const admin = `${root}/admin/more/albums`,
  member = `${root}/more/albums`;
const input = {
  requestKey: randomUUID(),
  title: "가을 정기 모임",
  description: "함께 걷고 찍은 사진을 모으는 공동 앨범입니다.",
  activityDate: "2026-09-17",
  sourceNoticeId: null,
};
const id = (await api("POST", admin, input)).albumId;

assert.equal((await api("POST", admin, input)).albumId, id);

await api("GET", `${member}/${id}`, undefined, alice, 404);
await api("GET", admin, undefined, alice, 403);

const detail = () => api("GET", `${admin}/${id}`);

const albumAction = async (action) =>
  api("POST", `${admin}/${id}/actions/${action}`, {
    revision: (await detail()).revision,
    reason: "",
  });

await albumAction("publish");

assert.equal(
  (await api("GET", `${root}/board/public-content?kind=ACTIVITY_ALBUM`, undefined, alice)).items
    .length,
  1,
);

const photo = (
  await api(
    "POST",
    `${member}/${id}/photos`,
    { requestKey: randomUUID(), caption: "가을 산책 사진", sourceNoticeId: null },
    alice,
  )
).photoId;
const attachment = await api(
  "POST",
  `${root}/attachments`,
  {
    resourceType: "ALBUM_PHOTO",
    resourceId: photo,
    tempFileName: `temp/files/${randomUUID()}.png`,
    uploadToken: "journey-file",
    originalFileName: "walk.png",
  },
  alice,
);

assert.equal((await api("GET", `${member}/${id}`, undefined, bob)).photos.items.length, 0);
assert.equal((await detail()).photos.items.length, 0);

await api("GET", `${root}/attachments/${attachment.attachmentId}/download`, undefined, owner, 404);

async function binary(user, status) {
  const r = await fetch(`${base}${root}/attachments/${attachment.attachmentId}/download`, {
    headers: headers(user),
  });

  requests++;

  assert.equal(r.status, status);

  if (status === 200) {
    assert.equal(r.headers.get("content-type"), "image/png");
    assert.match(r.headers.get("cache-control"), /no-store/);
    assert.ok((await r.arrayBuffer()).byteLength > 0);
  }
}

await binary(alice, 200);
await api("GET", `${root}/attachments/${attachment.attachmentId}/preview`, undefined, bob, 404);

const preview = await fetch(`${base}${root}/attachments/${attachment.attachmentId}/preview`, {
  headers: headers(alice),
});

requests++;

assert.equal(preview.status, 200);
assert.equal(preview.headers.get("content-type"), "image/jpeg");
assert.ok((await preview.arrayBuffer()).byteLength > 0);

async function photoAction(action, user = alice, adminMode = false) {
  const p = await api("GET", `${member}/${id}/photos/${photo}`, undefined, alice);

  return api(
    "POST",
    `${adminMode ? admin : member}/${id}/photos/${photo}/actions/${action}`,
    { revision: p.revision, reason: "사진 검토 처리 사유" },
    user,
  );
}

await photoAction("submit");

assert.equal((await api("GET", `${admin}/${id}?scope=REVIEW`)).photos.items.length, 1);

await binary(bob, 404);
await photoAction("approve", owner, true);
await binary(bob, 200);
await photoAction("cover", owner, true);

assert.equal((await api("GET", `${member}/${id}`, undefined, bob)).cover.photoId, photo);

await photoAction("private");
await binary(bob, 404);

assert.equal((await api("GET", `${member}/${id}`, undefined, bob)).cover, null);

await photoAction("submit");
await photoAction("reject", owner, true);

assert.equal(
  (await api("GET", `${member}/${id}/photos/${photo}`, undefined, alice)).status,
  "REJECTED",
);

await photoAction("submit");
await photoAction("approve", owner, true);
await photoAction("request-delete", bob);
await binary(bob, 404);

assert.equal((await api("GET", `${admin}/${id}?scope=REQUESTS`)).photos.items.length, 1);

await photoAction("delete-reject", owner, true);
await binary(bob, 200);
await photoAction("request-delete", bob);
await photoAction("delete-accept", owner, true);
await binary(alice, 404);

assert.ok(
  (await api("GET", `${admin}/${id}/history`)).items.some((x) => x.action === "DELETE-ACCEPT"),
);

await api("DELETE", `${root}/attachments/${attachment.attachmentId}`, undefined, alice, 403);
await api("POST", `${admin}/${id}/actions/hide`, { revision: 0, reason: "" }, owner, 409);
await albumAction("hide");
await api("GET", `${member}/${id}`, undefined, alice, 404);

assert.equal(
  (await api("GET", `${root}/board/public-content?kind=ACTIVITY_ALBUM`, undefined, alice)).items
    .length,
  0,
);

await albumAction("publish");

// Representative photo fixture for mobile review.
const uiPhoto = (
  await api(
    "POST",
    `${member}/${id}/photos`,
    { requestKey: randomUUID(), caption: "함께 남기는 우리 모임의 첫 활동 사진" },
    owner,
  )
).photoId;

await api("POST", `${root}/attachments`, {
  resourceType: "ALBUM_PHOTO",
  resourceId: uiPhoto,
  tempFileName: `temp/files/${randomUUID()}.png`,
  uploadToken: "journey-file",
  originalFileName: "group.png",
});
await api("POST", `${member}/${id}/photos/${uiPhoto}/actions/submit`, { revision: 0, reason: "" });
await api("POST", `${admin}/${id}/photos/${uiPhoto}/actions/approve`, { revision: 1, reason: "" });
await api("POST", `${admin}/${id}/photos/${uiPhoto}/actions/cover`, { revision: 2, reason: "" });

const notice = await api("POST", `${root}/board/notices`, {
  title: "가을 정기 모임 안내",
  content: "산책 후 사진은 연결된 활동 앨범에 모아주세요.",
  postToBoard: true,
  postToCalendar: false,
});

await api("PUT", `${admin}/${id}`, {
  ...input,
  requestKey: randomUUID(),
  revision: (await detail()).revision,
  sourceNoticeId: notice.noticeId,
});

assert.equal(
  (await api("GET", `${member}?sourceNoticeId=${notice.noticeId}`, undefined, bob)).albums.items
    .length,
  1,
);
assert.match((await api("GET", `${member}/${id}`, undefined, bob)).sourceHref, /board/);
assert.equal(
  (await api("GET", `${member}/sources?includeWithoutPhoto=true`, undefined, bob)).items.length,
  1,
);
assert.equal(
  (await api("GET", `${member}/sources?includeWithoutPhoto=true`, undefined, bob)).items[0].canLink,
  false,
);

await writeFile(
  "/tmp/semo-album-ui-fixture.json",
  JSON.stringify(
    { clubId: club.clubId, albumId: id, noticeId: notice.noticeId, owner, alice, bob },
    null,
    2,
  ),
);
console.log(
  `PASS album HTTP: ${requests} requests; private/download/review/cover/removal/history/feed; club ${club.clubId}, album ${id}`,
);
