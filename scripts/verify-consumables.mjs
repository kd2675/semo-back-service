/** Exercises only journeyServer's disposable H2. Never accepts an alternate database/API host. */
import assert from "node:assert/strict";
import { randomUUID } from "node:crypto";

const base = "http://127.0.0.1:30280/api/semo/v1";

assert.equal(
  (await (await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) })).json())
    .fixture,
  "semo-disposable-h2",
);

const run = Date.now();
const owner = "semo-journey-owner";
const member = `stock-member-${run}`;
const other = `stock-other-${run}`;
const stranger = `stock-stranger-${run}`;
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
  assert.equal(typeof envelope.code, "number", `${method} ${path}: 공통 응답 code가 필요합니다.`);
  assert.equal(
    typeof envelope.message,
    "string",
    `${method} ${path}: 공통 응답 message가 필요합니다.`,
  );

  if (response.status >= 400) {
    assert.ok(envelope.message.length > 0, `${method} ${path}: 오류 설명이 필요합니다.`);
  }

  return { status: response.status, data: envelope.data };
}

const get = async (path, user = owner) => (await api("GET", path, undefined, user)).data;

const post = async (path, body, user = owner) => (await api("POST", path, body, user)).data;

const put = async (path, body, user = owner) => (await api("PUT", path, body, user)).data;

for (const user of [owner, member, other, stranger]) {
  await api("POST", "/profile/initialize", undefined, user);
}

const club = await post("/clubs", { name: `소모품 운영 검증 ${run}`, membershipPolicy: "OPEN" });
const clubId = club.clubId;
const path = `/clubs/${clubId}`;
const userPath = `${path}/more/consumables`;
const adminPath = `${path}/admin/more/consumables`;

for (const user of [member, other]) {
  await post(`${path}/join-requests`, {}, user);
}

await api("GET", userPath, undefined, owner, 403);
await put(`${path}/features`, { enabledFeatureKeys: ["CONSUMABLE_STOCK"] });

const feature = (await get(`${path}/features`)).find(
  (item) => item.featureKey === "CONSUMABLE_STOCK",
);

assert.deepEqual(
  [feature.enabled, feature.userPath, feature.adminPath],
  [true, `/clubs/${clubId}/more/consumables`, `/clubs/${clubId}/admin/more/consumables`],
);

await api("GET", userPath, undefined, null, 401);
await api("GET", userPath, undefined, stranger, 404);
await api("GET", adminPath, undefined, member, 403);

const catalog = {
  name: "행사용 테이프",
  description: "한 통을 지급 단위로 사용",
  location: "운영실 보관함",
  unit: "통",
  lowStockThreshold: 3,
  active: true,
};

await api("POST", `${adminPath}/items`, catalog, member, 403);
await api("POST", `${adminPath}/items`, { ...catalog, lowStockThreshold: 1.5 }, owner, 400);

const item = await post(`${adminPath}/items`, catalog);

assert.deepEqual(
  [item.quantity, item.location, item.unit, item.active, item.lowStock],
  [0, catalog.location, "통", true, true],
);

const ownerHome = await get(adminPath);

assert.deepEqual([ownerHome.canViewAdmin, ownerHome.canManage], [true, true]);

const memberHome = await get(userPath, member);

assert.deepEqual([memberHome.canViewAdmin, memberHome.canManage], [false, false]);

const movePath = `${adminPath}/items/${item.id}/movements`;

for (const quantity of [1.5, -1, 0, 1000001, "2", 2147483648]) {
  await api(
    "POST",
    movePath,
    { operationKey: randomUUID(), typeCode: "RECEIPT", quantity, reason: "잘못된 입고" },
    owner,
    400,
  );
}

const receiptBody = {
  operationKey: randomUUID(),
  typeCode: "RECEIPT",
  quantity: 10,
  reason: "행사 준비 입고",
};
const receipt = await post(movePath, receiptBody);

assert.deepEqual(
  [
    receipt.itemId,
    receipt.itemName,
    receipt.unit,
    receipt.typeCode,
    receipt.delta,
    receipt.balanceAfter,
    receipt.requestId,
  ],
  [item.id, catalog.name, "통", "RECEIPT", 10, 10, null],
);
assert.ok(receipt.actorName && receipt.createdAt);
assert.equal((await post(movePath, receiptBody)).id, receipt.id);

await api("POST", movePath, { ...receiptBody, quantity: 11 }, owner, 409);

const correction = {
  operationKey: randomUUID(),
  typeCode: "ADJUSTMENT",
  quantity: 7,
  expectedQuantity: 10,
  reason: "보관함 실사 수량 확인",
};

assert.equal((await post(movePath, correction)).delta, -3);
assert.equal((await post(movePath, correction)).balanceAfter, 7);

await api("POST", movePath, { ...correction, operationKey: randomUUID(), quantity: 6 }, owner, 409);
await api(
  "POST",
  movePath,
  { ...correction, operationKey: randomUUID(), quantity: 6, expectedQuantity: 7.5 },
  owner,
  400,
);
await api(
  "POST",
  movePath,
  { ...correction, operationKey: randomUUID(), expectedQuantity: 7 },
  owner,
  400,
);
await api("GET", movePath, undefined, member, 403);
await api(
  "POST",
  `${userPath}/requests`,
  { itemId: item.id, quantity: 1.5, purpose: "소수 신청 거부" },
  member,
  400,
);

const first = await post(
  `${userPath}/requests`,
  { itemId: item.id, quantity: 5, purpose: "오전 행사 사용" },
  member,
);
const second = await post(
  `${userPath}/requests`,
  { itemId: item.id, quantity: 5, purpose: "오후 행사 사용" },
  other,
);

assert.deepEqual(
  [first.itemId, first.quantity, first.statusCode, first.mine, first.processedAt],
  [item.id, 5, "REQUESTED", true, null],
);

await api(
  "POST",
  `${userPath}/requests`,
  { itemId: item.id, quantity: 1, purpose: "중복 신청" },
  member,
  409,
);

assert.deepEqual(
  (await get(userPath, member)).requests.map((request) => request.id),
  [first.id],
);

await api("GET", `${userPath}?requestId=${second.id}`, undefined, member, 404);
await api("PUT", `${userPath}/requests/${first.id}/cancel`, undefined, other, 403);
await api("PUT", `${adminPath}/items/${item.id}`, { ...catalog, active: false }, owner, 409);

const fulfilledBody = { statusCode: "FULFILLED", note: "물품 직접 지급" };
const attempts = await Promise.all(
  [first, second].map((request) =>
    api("PUT", `${adminPath}/requests/${request.id}/status`, fulfilledBody, owner, null),
  ),
);

assert.deepEqual(attempts.map((result) => result.status).sort(), [200, 409]);

const winner = [first, second][attempts.findIndex((result) => result.status === 200)];
const loser = [first, second][attempts.findIndex((result) => result.status === 409)];
const winnerUser = winner.id === first.id ? member : other;
const fulfilled = await put(`${adminPath}/requests/${winner.id}/status`, fulfilledBody);

assert.deepEqual([fulfilled.statusCode, fulfilled.reviewNote], ["FULFILLED", fulfilledBody.note]);
assert.ok(fulfilled.processedAt);

await api("PUT", `${userPath}/requests/${winner.id}/cancel`, undefined, winnerUser, 409);
await api(
  "PUT",
  `${adminPath}/requests/${winner.id}/status`,
  { ...fulfilledBody, note: "완료 후 메모 변경" },
  owner,
  409,
);

const loserBeforeReview = await get(
  `${adminPath}?requestId=${loser.id}&status=CANCELLED&requestQuery=존재하지않는검색어`,
);

assert.deepEqual(
  loserBeforeReview.requests.map((request) => [request.id, request.statusCode]),
  [[loser.id, "REQUESTED"]],
);
assert.equal(loserBeforeReview.hasMoreRequests, false);
assert.equal((await get(adminPath)).items[0].quantity, 2);
assert.equal((await get(adminPath)).lowStockCount, 1);

await api(
  "PUT",
  `${adminPath}/requests/${loser.id}/status`,
  { statusCode: "REJECTED", note: "" },
  owner,
  400,
);
await put(`${adminPath}/requests/${loser.id}/status`, {
  statusCode: "REJECTED",
  note: "현재 수량 부족으로 반려",
});

const history = await get(movePath);

assert.equal(history.movements.filter((row) => row.typeCode === "FULFILLMENT").length, 1);
assert.equal(
  history.movements.reduce((sum, row) => sum + row.delta, 0),
  history.item.quantity,
);

await api("PUT", `${adminPath}/items/${item.id}`, { ...catalog, unit: "개" }, owner, 409);

const third = await post(
  `${userPath}/requests`,
  { itemId: item.id, quantity: 1, purpose: "취소 동선 검증" },
  member,
);

await put(`${userPath}/requests/${third.id}/cancel`, undefined, member);

assert.equal(
  (await put(`${userPath}/requests/${third.id}/cancel`, undefined, member)).statusCode,
  "CANCELLED",
);

await put(`${adminPath}/items/${item.id}`, { ...catalog, active: false });

assert.equal((await get(userPath, member)).items.length, 0);
assert.equal((await get(`${adminPath}?includeInactive=true`)).items[0].quantity, 2);

await api("POST", movePath, { ...receiptBody, operationKey: randomUUID() }, owner, 409);
await api(
  "POST",
  `${userPath}/requests`,
  { itemId: item.id, quantity: 1, purpose: "중지 품목 신규 신청" },
  member,
  409,
);

assert.deepEqual((await get(movePath)).movements, history.movements);

await put(`${adminPath}/items/${item.id}`, catalog);

const anotherClub = await post("/clubs", {
  name: `소모품 경계 검증 ${run}`,
  membershipPolicy: "OPEN",
});

await put(`/clubs/${anotherClub.clubId}/features`, { enabledFeatureKeys: ["CONSUMABLE_STOCK"] });
await api(
  "POST",
  `/clubs/${anotherClub.clubId}/more/consumables/requests`,
  { itemId: item.id, quantity: 1, purpose: "타 모임 ID" },
  owner,
  404,
);
await api(
  "GET",
  `/clubs/${anotherClub.clubId}/admin/more/consumables/items/${item.id}/movements`,
  undefined,
  owner,
  404,
);
await api(
  "PUT",
  `/clubs/${anotherClub.clubId}/admin/more/consumables/requests/${winner.id}/status`,
  fulfilledBody,
  owner,
  404,
);

// Separate item locks must still honor the club-wide operation key. The rejected
// transaction must roll back its balance change as well as its ledger insertion.
const collisionAdminPath = `/clubs/${anotherClub.clubId}/admin/more/consumables`;
const collisionItems = [];

for (const name of ["동시 입고 품목 A", "동시 입고 품목 B"]) {
  collisionItems.push(await post(`${collisionAdminPath}/items`, { ...catalog, name }));
}

// Reuse a key from the first club to also verify that uniqueness is club-scoped.
const collisionBody = {
  ...receiptBody,
  quantity: 4,
  reason: "서로 다른 품목에 동일 작업 번호 동시 입고",
};
const collisionPaths = collisionItems.map(
  (row) => `${collisionAdminPath}/items/${row.id}/movements`,
);
const collisionAttempts = await Promise.all(
  collisionPaths.map((target) => api("POST", target, collisionBody, owner, null)),
);

assert.deepEqual(collisionAttempts.map((result) => result.status).sort(), [200, 409]);

const collisionWinnerIndex = collisionAttempts.findIndex((result) => result.status === 200);
const collisionLoserIndex = collisionAttempts.findIndex((result) => result.status === 409);
const collisionHistories = await Promise.all(collisionPaths.map((target) => get(target)));

for (const [index, ledger] of collisionHistories.entries()) {
  const won = index === collisionWinnerIndex;

  assert.equal(
    ledger.item.quantity,
    won ? 4 : 0,
    "작업 번호 충돌로 실패한 품목의 재고는 롤백되어야 합니다.",
  );
  assert.equal(
    ledger.movements.length,
    won ? 1 : 0,
    "동일 작업 번호는 한 품목 원장에만 남아야 합니다.",
  );
  assert.equal(
    ledger.movements.reduce((sum, row) => sum + row.delta, 0),
    ledger.item.quantity,
  );
}

assert.equal(
  (await post(collisionPaths[collisionWinnerIndex], collisionBody)).id,
  collisionAttempts[collisionWinnerIndex].data.id,
);

await api("POST", collisionPaths[collisionLoserIndex], collisionBody, owner, 409);

for (const [index, target] of collisionPaths.entries()) {
  const ledger = await get(target);

  assert.deepEqual(
    [ledger.item.quantity, ledger.movements],
    [collisionHistories[index].item.quantity, collisionHistories[index].movements],
  );
}

assert.equal(
  (await get(movePath)).item.quantity,
  2,
  "다른 모임에서 같은 작업 번호를 써도 기존 재고는 바뀌면 안 됩니다.",
);

await put(`${path}/features`, { enabledFeatureKeys: [] });
await api("GET", userPath, undefined, member, 403);
await api("GET", adminPath, undefined, owner, 403);
await api("GET", movePath, undefined, owner, 403);
await api("POST", movePath, receiptBody, owner, 403);
await api(
  "POST",
  `${userPath}/requests`,
  { itemId: item.id, quantity: 1, purpose: "기능 OFF 신청" },
  member,
  403,
);
await put(`${path}/features`, { enabledFeatureKeys: ["CONSUMABLE_STOCK"] });

assert.equal((await get(adminPath)).items[0].quantity, 2);
assert.deepEqual((await get(movePath)).movements, history.movements);

const summary = await get(`${path}/more/summary`);

assert.ok(summary.features.some((entry) => entry.featureKey === "CONSUMABLE_STOCK"));

console.log(
  JSON.stringify(
    {
      requests,
      clubId,
      itemId: item.id,
      owner,
      member,
      other,
      finalQuantity: 2,
      immutableMovements: history.movements.length,
      operationKeyCollision: {
        clubId: anotherClub.clubId,
        winnerItemId: collisionItems[collisionWinnerIndex].id,
        loserItemId: collisionItems[collisionLoserIndex].id,
        statuses: collisionAttempts.map((result) => result.status),
      },
    },
    null,
    2,
  ),
);
