/** Real HTTP journeys against the disposable H2 fixture; never uses configured MySQL. */
import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";
const run = Date.now();
const owner = "semo-journey-owner";
const member = `more-member-${run}`;
const stranger = `more-stranger-${run}`;
let requests = 0;
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(
  (await fixture.json()).fixture,
  "semo-disposable-h2",
  "Refusing to write outside disposable H2",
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

const get = async (path, user = owner) => (await request("GET", path, user)).data;

const change = async (method, path, body, user = owner) =>
  (await request(method, path, user, body)).data;

const future = (hours) => {
  const date = new Date(Date.now() + hours * 3600000);

  const pad = (number) => String(number).padStart(2, "0");

  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}T${pad(date.getHours())}:${pad(date.getMinutes())}:00`;
};

const features = [
  "EQUIPMENT_RENTAL",
  "SPACE_RESERVATION",
  "DOCUMENT_LIBRARY",
  "GROUP_BUY",
  "LOST_FOUND",
];
const slugs = ["equipment", "reservations", "documents", "group-buy", "lost-found"];

for (const user of [owner, member, stranger]) {
  await request("POST", "/profile/initialize", user);
}

const club = await change("POST", "/clubs", {
  name: `더보기 운영 검증 ${run}`,
  membershipPolicy: "OPEN",
});
const clubId = club.clubId;
const prefix = `/clubs/${clubId}`;

await change("POST", `${prefix}/join-requests`, {}, member);

const initial = await get(`${prefix}/features`);

assert.equal(initial.length, 29);
assert.ok(
  initial.filter((item) => features.includes(item.featureKey)).every((item) => !item.enabled),
);

await change("PUT", `${prefix}/features`, { enabledFeatureKeys: features });

for (const [index, slug] of slugs.entries()) {
  const enabled = (await get(`${prefix}/features`)).find(
    (item) => item.featureKey === features[index],
  );

  assert.equal(enabled.userPath, `/clubs/${clubId}/more/${slug}`);
  assert.equal(enabled.adminPath, `/clubs/${clubId}/admin/more/${slug}`);

  await get(`${prefix}/more/${slug}`, member);
  await request("GET", `${prefix}/admin/more/${slug}`, member, undefined, 403);
  await request("GET", `${prefix}/more/${slug}`, stranger, undefined, 404);
  await request("GET", `${prefix}/more/${slug}`, null, undefined, 401);
}

// A physical item is approved once, handed out, and returned; other members cannot cancel it.
const equipment = await change("POST", `${prefix}/admin/more/equipment/items`, {
  name: "공용 라켓 01",
  description: "사용 후 그립 상태를 확인해주세요.",
  location: "동아리방",
  active: true,
});
const loanBody = { equipmentItemId: equipment.id, dueAt: future(48), purpose: "주말 연습" };
const loan = await change("POST", `${prefix}/more/equipment/requests`, loanBody, member);

await request("POST", `${prefix}/more/equipment/requests`, member, loanBody, 409);

const competingLoan = await change("POST", `${prefix}/more/equipment/requests`, loanBody);

await request("PUT", `${prefix}/more/equipment/requests/${loan.id}/cancel`, owner, {}, 403);

const approved = await change("PUT", `${prefix}/admin/more/equipment/requests/${loan.id}/status`, {
  statusCode: "APPROVED",
});

assert.equal(approved.statusCode, "APPROVED");

await request(
  "PUT",
  `${prefix}/admin/more/equipment/requests/${competingLoan.id}/status`,
  owner,
  { statusCode: "APPROVED" },
  409,
);
await change("PUT", `${prefix}/more/equipment/requests/${competingLoan.id}/cancel`, {});
await change("PUT", `${prefix}/admin/more/equipment/requests/${loan.id}/status`, {
  statusCode: "BORROWED",
});

assert.equal((await get(`${prefix}/more/equipment`, member)).requests[0].statusCode, "BORROWED");

await change("PUT", `${prefix}/admin/more/equipment/requests/${loan.id}/status`, {
  statusCode: "RETURNED",
});

assert.ok(
  (await get(`${prefix}/more/equipment?activeOnly=false`, member)).requests.some(
    (item) => item.id === loan.id && item.statusCode === "RETURNED",
  ),
);

// Overlapping approval is rejected; touching end/start boundaries remain reservable.
const space = await change("POST", `${prefix}/admin/more/reservations/spaces`, {
  name: "연습실 A",
  description: "최대 6명",
  location: "2층",
  active: true,
});
const reservationBody = {
  reservationSpaceId: space.id,
  startAt: future(24),
  endAt: future(26),
  purpose: "팀 연습",
};
const reservation = await change(
  "POST",
  `${prefix}/more/reservations/requests`,
  reservationBody,
  member,
);
const overlap = await change("POST", `${prefix}/more/reservations/requests`, {
  ...reservationBody,
  startAt: future(25),
  endAt: future(27),
});

await change("PUT", `${prefix}/admin/more/reservations/requests/${reservation.id}/status`, {
  statusCode: "APPROVED",
});
await request(
  "PUT",
  `${prefix}/admin/more/reservations/requests/${overlap.id}/status`,
  owner,
  { statusCode: "APPROVED" },
  409,
);
await change("PUT", `${prefix}/more/reservations/requests/${overlap.id}/cancel`, {});

const adjacent = await change("POST", `${prefix}/more/reservations/requests`, {
  ...reservationBody,
  startAt: reservationBody.endAt,
  endAt: future(28),
});

await change("PUT", `${prefix}/admin/more/reservations/requests/${adjacent.id}/status`, {
  statusCode: "APPROVED",
});

const slots = (
  await get(`${prefix}/more/reservations?date=${reservationBody.startAt.slice(0, 10)}`, member)
).slots;

assert.equal(slots.length, 2);
assert.ok(
  slots.every((slot) => !Object.hasOwn(slot, "requesterName") && !Object.hasOwn(slot, "purpose")),
);

await change("PUT", `${prefix}/more/reservations/requests/${reservation.id}/cancel`, {}, member);

// Editing a published document keeps the current version visible until publication.
let document = await change("POST", `${prefix}/admin/more/documents`, {
  title: "모임 운영 규정",
  content: "첫 번째 발행 내용",
  referenceUrl: "https://example.com/rules",
});

assert.equal((await get(`${prefix}/more/documents`, member)).items.length, 0);

await request("GET", `${prefix}/more/documents/${document.documentId}`, member, undefined, 404);
document = await change("POST", `${prefix}/admin/more/documents/${document.documentId}/publish`, {
  revision: document.revision,
});

const publishedRevision = document.revision;

document = await change("PUT", `${prefix}/admin/more/documents/${document.documentId}`, {
  title: "개정 운영 규정",
  content: "두 번째 발행 내용",
  revision: document.revision,
});

assert.equal(
  (await get(`${prefix}/more/documents/${document.documentId}`, member)).content,
  "첫 번째 발행 내용",
);

await request(
  "POST",
  `${prefix}/admin/more/documents/${document.documentId}/publish`,
  owner,
  { revision: publishedRevision },
  409,
);
document = await change("POST", `${prefix}/admin/more/documents/${document.documentId}/publish`, {
  revision: document.revision,
});

assert.equal(
  (await get(`${prefix}/more/documents/${document.documentId}`, member)).content,
  "두 번째 발행 내용",
);
assert.equal(
  (await get(`${prefix}/more/documents/${document.documentId}/versions/1`, member)).content,
  "첫 번째 발행 내용",
);

// Group purchases retain exact prices, enforce quantity limits and track distribution without a payment call.
let purchase = await change("POST", `${prefix}/admin/more/group-buy`, {
  title: "단체 연습 셔츠",
  description: "희망자만 신청합니다.",
  paymentInstructions: "운영자에게 납부 방법을 확인해주세요.",
  pickupInstructions: "정기 모임에서 수령",
  closesAt: future(72),
  options: [{ name: "기본 사이즈", unitPrice: "12345.67", quantityLimit: 2 }],
});
const purchaseId = purchase.campaign.campaignId;

await request("GET", `${prefix}/more/group-buy/${purchaseId}`, member, undefined, 404);
purchase = await change("PUT", `${prefix}/admin/more/group-buy/${purchaseId}/status`, {
  statusCode: "OPEN",
});

const order = await change(
  "POST",
  `${prefix}/more/group-buy/${purchaseId}/orders`,
  { optionId: purchase.options[0].optionId, quantity: 2 },
  member,
);

assert.equal(order.totalAmount, "24691.34");

await request(
  "POST",
  `${prefix}/more/group-buy/${purchaseId}/orders`,
  owner,
  { optionId: purchase.options[0].optionId, quantity: 1 },
  409,
);

assert.deepEqual((await get(`${prefix}/more/group-buy/${purchaseId}`, member)).orders, []);

await change("PUT", `${prefix}/admin/more/group-buy/${purchaseId}/status`, {
  statusCode: "CLOSED",
});

assert.equal(
  (await get(`${prefix}/more/summary`, member)).featureStatuses.find(
    (item) => item.featureKey === "GROUP_BUY",
  ).userPendingCount,
  1,
);

await change("PUT", `${prefix}/admin/more/group-buy/${purchaseId}/status`, {
  statusCode: "DISTRIBUTING",
});
await change(
  "PUT",
  `${prefix}/admin/more/group-buy/${purchaseId}/orders/${order.orderId}/distribution`,
  {},
);
await change("PUT", `${prefix}/admin/more/group-buy/${purchaseId}/status`, {
  statusCode: "COMPLETED",
});

assert.equal(
  (await get(`${prefix}/more/group-buy/${purchaseId}`, member)).myOrder.statusCode,
  "DISTRIBUTED",
);

// A partially distributed purchase can finish with an honest, reasoned non-collection record.
let partial = await change("POST", `${prefix}/admin/more/group-buy`, {
  title: "공동구매 미수령 검증",
  description: "배부 후 남은 신청을 종결합니다.",
  paymentInstructions: "운영자 확인",
  pickupInstructions: "정기 모임",
  closesAt: future(72),
  options: [{ name: "기본", unitPrice: "100.00", quantityLimit: 2 }],
});
const partialId = partial.campaign.campaignId;

partial = await change("PUT", `${prefix}/admin/more/group-buy/${partialId}/status`, {
  statusCode: "OPEN",
});

const received = await change("POST", `${prefix}/more/group-buy/${partialId}/orders`, {
  optionId: partial.options[0].optionId,
  quantity: 1,
});
const uncollected = await change(
  "POST",
  `${prefix}/more/group-buy/${partialId}/orders`,
  { optionId: partial.options[0].optionId, quantity: 1 },
  member,
);

await change("PUT", `${prefix}/admin/more/group-buy/${partialId}/status`, { statusCode: "CLOSED" });
await change("PUT", `${prefix}/admin/more/group-buy/${partialId}/status`, {
  statusCode: "DISTRIBUTING",
});
await change(
  "PUT",
  `${prefix}/admin/more/group-buy/${partialId}/orders/${received.orderId}/distribution`,
  {},
);
await request(
  "PUT",
  `${prefix}/admin/more/group-buy/${partialId}/orders/${received.orderId}/close`,
  owner,
  { reason: "이미 수령한 주문" },
  409,
);
await request(
  "PUT",
  `${prefix}/admin/more/group-buy/${partialId}/orders/${uncollected.orderId}/close`,
  member,
  { reason: "운영 권한 없음" },
  403,
);
await request(
  "PUT",
  `${prefix}/admin/more/group-buy/${partialId}/orders/${uncollected.orderId}/close`,
  owner,
  { reason: " " },
  400,
);
await change(
  "PUT",
  `${prefix}/admin/more/group-buy/${partialId}/orders/${uncollected.orderId}/close`,
  { reason: "수령 기한 경과 후 신청자와 종료 합의" },
);
await change("PUT", `${prefix}/admin/more/group-buy/${partialId}/status`, {
  statusCode: "COMPLETED",
});

const closedOrder = (await get(`${prefix}/more/group-buy/${partialId}`, member)).myOrder;

assert.equal(closedOrder.statusCode, "UNCOLLECTED");
assert.equal(closedOrder.distributedAt, null);
assert.equal(closedOrder.closureReason, "수령 기한 경과 후 신청자와 종료 합의");

// Found-item claims stay private; review and hand-over are distinct actions.
let lostItem = await change("POST", `${prefix}/more/lost-found`, {
  title: "검은색 물병",
  description: "연습 후 벤치에서 발견했습니다.",
  foundPlace: "코트 옆 벤치",
  foundDate: future(0).slice(0, 10),
});
const claim = await change(
  "POST",
  `${prefix}/more/lost-found/${lostItem.itemId}/claims`,
  { evidence: "바닥에 별 모양 표시", contactHint: "모임 후 안내 데스크" },
  member,
);

assert.equal((await get(`${prefix}/more/lost-found/${lostItem.itemId}`)).myClaim, null);

await request(
  "GET",
  `${prefix}/admin/more/lost-found/${lostItem.itemId}/claims`,
  member,
  undefined,
  403,
);

assert.equal(
  (await get(`${prefix}/admin/more/lost-found/${lostItem.itemId}/claims`)).items[0].evidence,
  claim.evidence,
);

await change(
  "PUT",
  `${prefix}/admin/more/lost-found/${lostItem.itemId}/claims/${claim.claimId}/review`,
  { decision: "APPROVED", note: "특징을 확인했습니다." },
);

assert.equal(
  (await get(`${prefix}/more/summary`, member)).featureStatuses.find(
    (item) => item.featureKey === "LOST_FOUND",
  ).userPendingCount,
  1,
);

lostItem = await get(`${prefix}/admin/more/lost-found/${lostItem.itemId}`);
lostItem = await change("POST", `${prefix}/admin/more/lost-found/${lostItem.itemId}/hand-over`, {
  revision: lostItem.revision,
});

assert.equal(lostItem.statusCode, "HANDED_OVER");
assert.equal(
  (await get(`${prefix}/more/lost-found/my-claims`, member)).items[0].statusCode,
  "HANDED_OVER",
);

// All five are independently gated and data survives disable/re-enable.
await change("PUT", `${prefix}/features`, { enabledFeatureKeys: [] });

for (const slug of slugs) {
  await request("GET", `${prefix}/more/${slug}`, member, undefined, 403);
}

assert.ok(
  (await get(`${prefix}/more/summary`, member)).featureStatuses
    .filter((item) => features.includes(item.featureKey))
    .every((item) => !item.userAccessible),
);

await change("PUT", `${prefix}/features`, { enabledFeatureKeys: features });

assert.equal(
  (await get(`${prefix}/more/documents/${document.documentId}`, member)).publishedVersion,
  2,
);
assert.equal(
  (await get(`${prefix}/more/group-buy/${purchaseId}`, member)).myOrder.totalAmount,
  "24691.34",
);
assert.equal(
  (await get(`${prefix}/more/lost-found/${lostItem.itemId}`, member)).myClaim.statusCode,
  "HANDED_OVER",
);

const adminSummary = await get(`${prefix}/more/summary`);

assert.ok(features.every((feature) => adminSummary.adminToolFeatureKeys.includes(feature)));
assert.deepEqual((await get(`${prefix}/more/summary`, member)).adminToolFeatureKeys, []);

// Leave visible sample records for the local browser check.
await change(
  "POST",
  `${prefix}/more/equipment/requests`,
  { ...loanBody, purpose: "다음 모임 대여 신청" },
  member,
);
await change(
  "POST",
  `${prefix}/more/lost-found`,
  {
    title: "파란색 수건",
    description: "깨끗하게 접힌 상태로 발견했습니다.",
    foundPlace: "라운지",
    foundDate: future(0).slice(0, 10),
  },
  member,
);
console.log(
  JSON.stringify({
    result: "PASS",
    requests,
    clubId,
    member,
    documentId: document.documentId,
    fixture: "disposable H2",
    features: 5,
  }),
);
