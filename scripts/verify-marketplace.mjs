/** Every write is restricted to the marked, disposable H2 journey server. */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";
import { writeFile } from "node:fs/promises";

const base = "http://127.0.0.1:30280/api/semo/v1";

assert.equal(
  (await (await fetch(`${base}/__journey-fixture`)).json()).fixture,
  "semo-disposable-h2",
);

const stamp = Date.now(),
  seller = "semo-journey-owner",
  buyer = `market-buyer-${stamp}`,
  other = `market-other-${stamp}`,
  stranger = `market-stranger-${stamp}`;
let calls = 0;

async function api(method, path, body, user = seller, expected = 200) {
  const response = await fetch(base + path, {
    method,
    headers: {
      "Content-Type": "application/json",
      "X-User-Key": user,
      "X-User-Name": encodeURIComponent(user === seller ? "장터 운영자" : "장터 회원"),
      "X-User-Role": "USER",
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(15000),
  });
  const result = await response.json();

  calls++;

  assert.equal(response.status, expected, `${method} ${path}: ${JSON.stringify(result)}`);

  return result.data;
}

for (const key of [seller, buyer, other, stranger]) {
  await api("POST", "/profile/initialize", undefined, key);
}

const club = (
  await api("POST", "/clubs", {
    name: "우리 모임 나눔 장터",
    activityCategory: "SPORTS",
    visibilityStatus: "PUBLIC",
    membershipPolicy: "OPEN",
  })
).clubId;

await api("PUT", `/clubs/${club}/features`, { enabledFeatureKeys: ["MEMBER_MARKET"] });

for (const user of [buyer, other]) {
  await api("POST", `/clubs/${club}/join-requests`, {}, user);
}

const path = `/clubs/${club}/more/marketplace`,
  admin = `/clubs/${club}/admin/more/marketplace`;

const input = () => ({
  requestKey: randomUUID(),
  title: "입문용 테니스 라켓",
  description: "개인 사용 라켓입니다. 주말 모임에서 직접 전달합니다.",
  category: "SPORTS",
  tradeType: "SALE",
  price: 25000,
  conditionLabel: "손잡이 생활 흠집, 줄 상태 양호",
  area: "모임 테니스장 입구",
});

let body = input(),
  detail = await api("POST", path, body),
  id = detail.item.itemId;

assert.equal((await api("POST", path, body)).item.itemId, id);

await api("GET", `${path}/${id}`, undefined, stranger, 404);
await api("GET", admin, undefined, buyer, 403);

let apply = {
  requestKey: randomUUID(),
  message: "주말 모임에 참여합니다.",
  contactHint: "private-buyer-contact",
  itemRevision: detail.item.revision,
};
let app = (await api("POST", `${path}/${id}/applications`, apply, buyer)).myApplication;

assert.equal(
  (await api("POST", `${path}/${id}/applications`, apply, buyer)).myApplication.applicationId,
  app.applicationId,
);

await api(
  "POST",
  `${path}/${id}/applications`,
  { ...apply, requestKey: randomUUID(), contactHint: "private-other-contact" },
  other,
);
await api("GET", `${path}/${id}/applications`, undefined, buyer, 403);

assert.ok(
  !JSON.stringify(await api("GET", `${path}/${id}`, undefined, other)).includes(
    "private-buyer-contact",
  ),
);

body = {
  ...body,
  price: 20000,
  revision: detail.item.revision,
  reason: "그립 교체 필요로 가격 조정",
};
detail = await api("PUT", `${path}/${id}`, body);
app = (await api("GET", `${path}/${id}`, undefined, buyer)).myApplication;

assert.equal(app.status, "NEEDS_CONFIRMATION");

await api(
  "POST",
  `${path}/${id}/applications/${app.applicationId}/reserve`,
  { revision: app.revision, itemRevision: detail.item.revision, reason: "예약" },
  seller,
  409,
);
app = (
  await api(
    "POST",
    `${path}/${id}/applications/${app.applicationId}/reconfirm`,
    { revision: app.revision, itemRevision: detail.item.revision },
    buyer,
  )
).myApplication;
detail = await api("POST", `${path}/${id}/applications/${app.applicationId}/reserve`, {
  revision: app.revision,
  itemRevision: detail.item.revision,
  reason: "토요일 오전 테니스장 입구, private-seller-contact",
});

assert.equal(detail.item.status, "RESERVED");

app = (await api("GET", `${path}/${id}`, undefined, buyer)).myApplication;

assert.ok(app.reservationNote.includes("private-seller-contact"));
assert.ok(
  !JSON.stringify(await api("GET", `${path}/${id}/history`, undefined, other)).includes(
    "private-seller-contact",
  ),
);

await api("POST", `${path}/${id}/applications/${app.applicationId}/handover`, {
  revision: app.revision,
});
app = (await api("GET", `${path}/${id}`, undefined, buyer)).myApplication;
await api(
  "POST",
  `${path}/${id}/applications/${app.applicationId}/receive`,
  { revision: app.revision },
  seller,
  403,
);

assert.equal(
  (
    await api(
      "POST",
      `${path}/${id}/applications/${app.applicationId}/receive`,
      { revision: app.revision },
      buyer,
    )
  ).item.status,
  "COMPLETED",
);
assert.equal((await api("GET", `${path}/${id}/versions`)).items.length, 2);

const feed = await api("GET", `/clubs/${club}/board/feed?kind=MEMBER_MARKET`, undefined, buyer);

assert.ok(feed.items.some((x) => x.featureItem?.contentId === id));
assert.ok(!JSON.stringify(feed).includes("private-"));

const report = await api(
  "POST",
  `${path}/${id}/reports`,
  { requestKey: randomUUID(), category: "OTHER", reason: "검토 요청" },
  other,
);

assert.equal((await api("GET", `${path}/reports`, undefined, buyer)).items.length, 0);

await api("POST", `${admin}/reports/${report.reportId}/review`, {
  revision: report.revision,
  decision: "HIDE",
  reason: "게시 기준 위반 확인",
});

assert.equal((await api("GET", `${path}/reports`, undefined, other)).items[0].status, "RESOLVED");
assert.equal(
  (await api("GET", `/clubs/${club}/board/feed?kind=MEMBER_MARKET`, undefined, buyer)).items.length,
  0,
);
assert.equal((await api("GET", `${path}/${id}`, undefined, buyer)).item.status, "COMPLETED");

const next = await api("POST", path, {
  ...input(),
  title: "사진 입문 교재 나눔",
  tradeType: "FREE",
  price: 0,
  category: "BOOKS",
});

await api(
  "POST",
  `${path}/${next.item.itemId}/applications`,
  { ...apply, requestKey: randomUUID(), itemRevision: next.item.revision },
  buyer,
);

const report2 = await api(
  "POST",
  `${path}/${next.item.itemId}/reports`,
  { requestKey: randomUUID(), category: "INACCURATE", reason: "사진 설명 확인 부탁드립니다." },
  other,
);
const book = await api("POST", path, {
  ...input(),
  title: "캠핑용 의자",
  price: 15000,
  category: "OUTDOOR",
});

if (process.env.SEMO_MARKET_IMAGE_FIXTURE === "1") {
  assert.equal(
    (await (await fetch("http://127.0.0.1:38081/__fixture")).json()).fixture,
    "semo-album-image-mock",
  );

  const attachmentPath = `/clubs/${club}/attachments`;

  const attachmentBody = () => ({
    resourceType: "MARKET_ITEM",
    resourceId: book.item.itemId,
    tempFileName: `temp/files/${randomUUID()}.png`,
    uploadToken: "journey-file",
    originalFileName: "market-photo.png",
  });

  const first = await api("POST", attachmentPath, attachmentBody());

  await api("DELETE", `${attachmentPath}/${first.attachmentId}`);

  const photo = await api("POST", attachmentPath, attachmentBody());
  const image = await fetch(`${base}${attachmentPath}/${photo.attachmentId}/preview`, {
    headers: { "X-User-Key": buyer, "X-User-Name": "fixture", "X-User-Role": "USER" },
  });

  calls++;

  assert.equal(image.status, 200);
  assert.ok((await image.arrayBuffer()).byteLength > 0);

  await api(
    "POST",
    `${path}/${book.item.itemId}/applications`,
    { ...apply, requestKey: randomUUID(), itemRevision: book.item.revision },
    buyer,
  );
  await api("DELETE", `${attachmentPath}/${photo.attachmentId}`, undefined, seller, 403);
  await api("POST", attachmentPath, attachmentBody(), seller, 403);
  await api("POST", `${admin}/${book.item.itemId}/hide`, {
    revision: book.item.revision,
    reason: "이미지 권한 검증",
  });

  const forbiddenImage = await fetch(`${base}${attachmentPath}/${photo.attachmentId}/preview`, {
    headers: { "X-User-Key": other, "X-User-Name": "fixture", "X-User-Role": "USER" },
  });

  calls++;

  assert.equal(forbiddenImage.status, 404);
}

await writeFile(
  "/tmp/semo-market-ui-fixture.json",
  JSON.stringify({
    club,
    seller,
    buyer,
    other,
    item: next.item.itemId,
    photoItem: book.item.itemId,
    report: report2.reportId,
  }),
);
console.log(
  `PASS marketplace HTTP: ${calls} requests; revisions, reservations, receipt, privacy, moderation and board feed`,
);
