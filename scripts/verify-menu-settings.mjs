/** Menu HTTP checks and browser fixtures for journeyServer's disposable H2 only. */
import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";
const marker = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(marker.status, 200);
assert.equal(
  (await marker.json()).fixture,
  "semo-disposable-h2",
  "Refusing to write outside the disposable journey server",
);

const run = Date.now(),
  owner = "semo-journey-owner",
  admin = `menu-admin-${run}`;
let requests = 0;

async function api(method, path, body, user = owner, status = 200) {
  const response = await fetch(`${base}${path}`, {
    method,
    headers: {
      "Content-Type": "application/json",
      ...(user ? { "X-User-Key": user, "X-User-Name": user, "X-User-Role": "USER" } : {}),
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
    signal: AbortSignal.timeout(15000),
  });
  const result = await response.json();

  requests++;

  assert.equal(response.status, status, `${method} ${path}: ${JSON.stringify(result)}`);
  assert.equal(result.success, status < 400);
  assert.equal(typeof result.code, "number");
  assert.equal(typeof result.message, "string");

  return result.data;
}

const get = (path, user = owner) => api("GET", path, undefined, user);

const post = (path, body, user = owner) => api("POST", path, body, user);

const put = (path, body, user = owner) => api("PUT", path, body, user);

const enabled = (features) =>
  features.filter((feature) => feature.enabled).map((feature) => feature.featureKey);

const assertCatalog = (catalog, features) => {
  const available = new Set(
    features.filter((feature) => feature.available).map((feature) => feature.featureKey),
  );

  for (const preset of catalog.presets) {
    assert.ok(
      preset.featureKeys.every((key) => available.has(key)),
      "추천 구성은 현재 모임에서 사용 가능한 기능만 설명해야 합니다.",
    );
    assert.equal(preset.featureKeys.length, preset.featureDisplayNames.length);
    assert.equal(
      preset.includedInCurrentConfiguration,
      preset.featureKeys.every((key) => enabled(features).includes(key)),
    );
  }

  for (const template of catalog.templates) {
    assert.equal(template.targetPath, `/clubs/${catalog.clubId}/admin/more/todos`);
  }
};

for (const user of [owner, admin]) {
  await post("/profile/initialize", undefined, user);
}

const fixtures = [];

for (const membershipPolicy of ["OPEN", "APPROVAL"]) {
  const club = await post("/clubs", {
    name: `메뉴 ${membershipPolicy} 검증 ${run}`,
    categoryKey: "OTHER",
    visibilityStatus: "PUBLIC",
    membershipPolicy,
  });
  const clubId = club.clubId,
    path = `/clubs/${clubId}`,
    catalogPath = `${path}/admin/operations-catalog`;
  // JOIN_REQUEST is mandatory in approval clubs; OPEN requests are normalized away, not rejected.
  const initialized = await put(`${path}/features`, {
    enabledFeatureKeys: ["VOLUNTEER_HOURS", "JOIN_REQUEST"],
  });
  const joinFeature = initialized.find((feature) => feature.featureKey === "JOIN_REQUEST");

  assert.ok(joinFeature);

  if (membershipPolicy === "APPROVAL") {
    assert.deepEqual(
      [
        joinFeature.enabled,
        joinFeature.available,
        joinFeature.mandatory,
        joinFeature.sortOrder,
        enabled(initialized)[0],
      ],
      [true, true, true, 5, "JOIN_REQUEST"],
    );
  } else {
    assert.deepEqual(
      [joinFeature.enabled, joinFeature.available, joinFeature.mandatory],
      [false, false, false],
    );
  }

  const joined = await post(
    `${path}/join-requests`,
    { requestMessage: "메뉴 설정 브라우저 확인 계정" },
    admin,
  );
  let clubMemberId = joined.clubMemberId;

  if (membershipPolicy === "APPROVAL") {
    assert.deepEqual([joined.actionType, joined.joinStatus], ["REQUESTED", "PENDING"]);

    const approved = await put(
      `${path}/admin/more/join-requests/${joined.clubJoinRequestId}/review`,
      { requestStatus: "APPROVED" },
    );

    assert.equal(approved.joinStatus, "ACTIVE");

    clubMemberId = approved.clubMemberId;
  } else {
    assert.equal(joined.joinStatus, "ACTIVE");
  }

  assert.ok(clubMemberId > 0);

  const profile = (await get(`${path}/profile`, admin)).clubProfile;
  const rolePath = `${path}/admin/members/${clubMemberId}/role`;

  await put(rolePath, { roleCode: "ADMIN" });

  assert.equal((await get(path, admin)).admin, true);

  const beforeCatalog = await get(catalogPath, admin);

  assertCatalog(beforeCatalog, initialized);

  assert.ok(beforeCatalog.presets.some((preset) => preset.presetKey === "STUDY"));
  assert.ok(beforeCatalog.templates.some((template) => template.templateKey === "REGULAR_MEETING"));

  const merged = await post(`${catalogPath}/presets/STUDY/apply`, { applyMode: "MERGE" }, admin);

  assert.deepEqual(merged.appliedFeatureKeys, enabled(merged.features));
  assert.ok(
    merged.appliedFeatureKeys.includes("VOLUNTEER_HOURS"),
    "추천 구성 병합은 기존 독립 기능을 유지해야 합니다.",
  );
  assert.deepEqual(enabled(await get(`${path}/features`)), merged.appliedFeatureKeys);

  const afterCatalog = await get(catalogPath, admin);

  assertCatalog(afterCatalog, merged.features);

  assert.equal(
    afterCatalog.presets.find((preset) => preset.presetKey === "STUDY")
      .includedInCurrentConfiguration,
    true,
  );
  assert.equal(merged.appliedFeatureKeys.includes("JOIN_REQUEST"), membershipPolicy === "APPROVAL");

  // Place the mandatory item last in the request: returned/read order must still keep it first.
  const requested = merged.appliedFeatureKeys.filter((key) => key !== "JOIN_REQUEST").reverse();
  const reordered = await put(
    `${path}/features`,
    { enabledFeatureKeys: [...requested, "JOIN_REQUEST"] },
    admin,
  );

  assert.deepEqual(
    enabled(reordered),
    membershipPolicy === "APPROVAL" ? ["JOIN_REQUEST", ...requested] : requested,
  );

  if (membershipPolicy === "APPROVAL") {
    const withoutJoin = await put(`${path}/features`, { enabledFeatureKeys: requested }, admin);

    assert.deepEqual(enabled(withoutJoin), ["JOIN_REQUEST", ...requested]);
    assert.equal(withoutJoin.find((feature) => feature.featureKey === "JOIN_REQUEST").sortOrder, 5);
  } else {
    assert.equal(reordered.find((feature) => feature.featureKey === "JOIN_REQUEST").enabled, false);

    await api("GET", `${path}/admin/more/join-requests`, undefined, admin, 403);
  }

  // Role revocation blocks club administration, while the same active account keeps its own presets.
  await put(rolePath, { roleCode: "MEMBER" });

  assert.equal((await get(path, admin)).admin, false);

  const beforeDenied = enabled(await get(`${path}/features`, admin));

  await api("PUT", `${path}/features`, { enabledFeatureKeys: ["NOTICE"] }, admin, 403);
  await api("GET", catalogPath, undefined, admin, 403);
  await api("POST", `${catalogPath}/presets/STUDY/apply`, { applyMode: "MERGE" }, admin, 403);
  await api("POST", `${catalogPath}/templates/REGULAR_MEETING/apply`, {}, admin, 403);

  assert.deepEqual(enabled(await get(`${path}/features`)), beforeDenied);
  assert.ok(
    Array.isArray(await get("/menu-presets", admin)),
    "개인 프리셋 조회는 모임 관리자 권한과 별개입니다.",
  );

  await put(rolePath, { roleCode: "ADMIN" });

  assert.equal((await get(path, admin)).admin, true);

  const finalFeatures = await get(`${path}/features`, admin),
    finalCatalog = await get(catalogPath, admin);

  assertCatalog(finalCatalog, finalFeatures);
  fixtures.push({
    clubId,
    clubName: club.name ?? club.clubName,
    membershipPolicy,
    ownerUserKey: owner,
    adminUserKey: admin,
    adminClubMemberId: clubMemberId,
    adminClubProfileId: profile.clubProfileId,
    menuPath: `/clubs/${clubId}/admin/menu`,
    rolePath: `${base}${rolePath}`,
    revokeBody: { roleCode: "MEMBER" },
    restoreBody: { roleCode: "ADMIN" },
    enabledFeatureKeys: enabled(finalFeatures),
    catalog: finalCatalog.presets,
    templates: finalCatalog.templates,
  });
}

const personal = await post(
  "/menu-presets",
  { name: `메뉴 검증 ${run}`, featureKeys: ["TODO", "VOLUNTEER_HOURS", "JOIN_REQUEST"] },
  admin,
);

assert.ok(
  (await get("/menu-presets", admin)).some(
    (preset) => preset.menuPresetId === personal.menuPresetId,
  ),
);
assert.ok(
  !(await get("/menu-presets")).some((preset) => preset.menuPresetId === personal.menuPresetId),
);

await api("GET", "/menu-presets", undefined, null, 401);
console.log(
  JSON.stringify(
    {
      result: "PASS",
      requests,
      owner,
      admin,
      personalPresetId: personal.menuPresetId,
      personalPresetName: personal.name,
      fixtures,
    },
    null,
    2,
  ),
);
