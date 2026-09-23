/** Requires disposable journeyServer with integration.image.base-url=http://127.0.0.1:38381. */
import assert from "node:assert/strict";
import { createServer } from "node:http";

const base = "http://127.0.0.1:30280/api/semo/v1";
const fixture = await fetch(`${base}/__journey-fixture`, { signal: AbortSignal.timeout(3000) });

assert.equal(
  (await fixture.json()).fixture,
  "semo-disposable-h2",
  "Refusing to write outside disposable H2",
);

const run = Date.now();
const owner = `club-settings-owner-${run}`;
const member = `club-settings-member-${run}`;
const viewer = `club-settings-viewer-${run}`;
let requests = 0;
const finalizations = [];
// Only the external image service is substituted. HTTP binding, authorization, transactions and DB are real.
const imageServer = createServer(async (request, response) => {
  const chunks = [];

  for await (const chunk of request) {
    chunks.push(chunk);
  }

  const body = JSON.parse(Buffer.concat(chunks).toString() || "{}");

  response.setHeader("Content-Type", "application/json");

  if (
    request.method !== "POST" ||
    request.url !== "/files/finalize" ||
    body.targetDir !== "semo/clubs"
  ) {
    response.writeHead(400).end(JSON.stringify({ message: "Unexpected image request" }));

    return;
  }

  finalizations.push(body);

  if (body.fileName === "temp/broken.png") {
    response.writeHead(503).end(JSON.stringify({ message: "Image service unavailable" }));

    return;
  }

  response.end(
    JSON.stringify({ fileName: body.fileName.replace(/^temp\//, "semo/clubs/"), temporary: false }),
  );
});

await new Promise((resolve, reject) => {
  imageServer.once("error", reject);
  imageServer.listen(38381, "127.0.0.1", resolve);
});

async function request(method, path, user, body, status = 200) {
  const response = await fetch(`${base}${path}`, {
    method,
    signal: AbortSignal.timeout(15000),
    headers: {
      "Content-Type": "application/json",
      ...(user
        ? { "X-User-Key": user, "X-User-Name": "Settings test", "X-User-Role": "USER" }
        : {}),
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  });

  requests++;

  const result = await response.json();

  assert.equal(response.status, status, `${method} ${path}: ${JSON.stringify(result)}`);
  assert.equal(result.success, status < 400);

  return result.data;
}

try {
  await request("POST", "/profile/initialize", owner);
  await request("POST", "/profile/initialize", member);
  await request("POST", "/profile/initialize", viewer);

  const club = await request("POST", "/clubs", owner, {
    name: "사진 없는 모임",
    description: "기존 소개",
    visibilityStatus: "PUBLIC",
    membershipPolicy: "OPEN",
  });
  const path = `/clubs/${club.clubId}`;
  const settings = `${path}/admin/settings`;

  await request("POST", `${path}/join-requests`, member, {});
  await request("PATCH", settings, member, { fileName: "temp/not-allowed.png" }, 403);
  await request("PATCH", settings, null, { removeImage: true }, 401);

  assert.equal(finalizations.length, 0);

  const saved = await request("PATCH", settings, owner, {
    name: "새 이름",
    description: "새 소개",
    fileName: "temp/first.png",
  });

  assert.equal(saved.fileName, "semo/clubs/first.png");
  assert.equal(saved.imageUrl, "http://127.0.0.1:38381/images/semo/clubs/first.png");
  assert.equal(saved.thumbnailUrl, "http://127.0.0.1:38381/images/semo/clubs/first_thumb.png");
  assert.equal(
    (await request("GET", "/clubs/my", owner)).find((item) => item.clubId === club.clubId).fileName,
    saved.fileName,
  );
  assert.equal(
    (
      await request("GET", "/clubs/discover?query=" + encodeURIComponent("새 이름"), viewer)
    ).clubs.find((item) => item.clubId === club.clubId).fileName,
    saved.fileName,
  );
  assert.equal(
    (await request("GET", `${path}/join-preview`, member)).club.fileName,
    saved.fileName,
  );
  assert.equal(
    (await request("GET", `/discovery/clubs/${club.clubId}`, viewer)).imageUrl,
    saved.imageUrl,
  );
  assert.equal(
    (
      await request("GET", "/discovery/clubs?query=" + encodeURIComponent("새 이름"), viewer)
    ).clubs.find((item) => item.clubId === club.clubId).thumbnailUrl,
    saved.thumbnailUrl,
  );
  assert.equal(
    (await request("PATCH", settings, owner, { description: "소개만 변경" })).fileName,
    saved.fileName,
  );
  assert.equal(
    (await request("PATCH", settings, owner, { fileName: "temp/second.png" })).fileName,
    "semo/clubs/second.png",
  );

  for (const invalid of [
    { fileName: "" },
    { fileName: " ".repeat(3) },
    { fileName: "a".repeat(256) },
    { fileName: "temp/new.png", removeImage: true },
  ]) {
    await request("PATCH", settings, owner, invalid, 400);
  }

  await request(
    "PATCH",
    settings,
    owner,
    { name: "저장되면 안 되는 이름", fileName: "temp/broken.png" },
    400,
  );

  const afterFailure = await request("GET", path, owner);

  assert.deepEqual(
    [afterFailure.name, afterFailure.description, afterFailure.fileName],
    ["새 이름", "소개만 변경", "semo/clubs/second.png"],
  );

  const removed = await request("PATCH", settings, owner, { removeImage: true });

  assert.deepEqual([removed.fileName, removed.imageUrl, removed.thumbnailUrl], [null, null, null]);
  assert.equal((await request("GET", path, member)).fileName, null);
  assert.equal((await request("PATCH", settings, owner, { removeImage: true })).fileName, null);

  console.log(
    JSON.stringify(
      {
        passed: true,
        requests,
        imageFinalizations: finalizations.length,
        externalImageService: "stub",
        database: "disposable H2",
      },
      null,
      2,
    ),
  );
} finally {
  await new Promise((resolve, reject) =>
    imageServer.close((error) => (error ? reject(error) : resolve())),
  );
}
