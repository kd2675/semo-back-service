import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";

assert.equal(
  (await (await fetch(`${base}/__journey-fixture`)).json()).fixture,
  "semo-disposable-h2",
);

let requests = 0;
const owner = "semo-journey-owner";

async function api(method, path, body, expected = 200) {
  const response = await fetch(base + path, {
    method,
    headers: {
      "Content-Type": "application/json",
      "X-User-Key": owner,
      "X-User-Name": owner,
      "X-User-Role": "USER",
    },
    ...(body === undefined ? {} : { body: JSON.stringify(body) }),
  });
  const result = await response.json();

  requests++;

  assert.equal(response.status, expected, `${method} ${path}: ${JSON.stringify(result)}`);

  return result.data;
}

await api("POST", "/profile/initialize");

const club = await api("POST", "/clubs", {
  name: `운영 기록 검증 ${Date.now()}`,
  activityCategory: "OTHER",
  visibilityStatus: "PUBLIC",
  membershipPolicy: "OPEN",
});
const root = `/clubs/${club.clubId}`;

await api("PUT", `${root}/features`, {
  enabledFeatureKeys: ["HANDOVER", "ROLE_MANAGEMENT", "DOCUMENT_LIBRARY", "TODO", "DECISION_LOG"],
});

const role = await api("POST", `${root}/admin/more/roles`, {
  displayName: "총무",
  positionCode: "TREASURER",
  iconName: "badge",
  colorHex: "#0053dd",
  featureGrants: [],
});
const term = await api("POST", `${root}/admin/more/handover/terms`, {
  termName: "2026년 운영",
  termType: "YEAR",
  startDate: "2026-01-01",
  endDate: "2026-12-31",
});
const center = await api("GET", `${root}/admin/more/handover`);
const draft = await api("POST", `${root}/admin/more/documents`, {
  title: "회비 마감 규정",
  content: "매월 말일에 수납 내역을 확인합니다.",
});
const document = await api("POST", `${root}/admin/more/documents/${draft.documentId}/publish`, {
  revision: draft.revision,
});
const noteBody = {
  fromTermId: term.clubOperatingTermId,
  toTermId: term.clubOperatingTermId,
  clubPositionId: role.position.clubPositionId,
  assignedClubProfileId: center.viewerClubProfileId,
  title: "총무 월말 마감 인수인계",
  content: "수납 내역을 확인하고 미납 건을 다음 담당자에게 전달합니다.",
  statusCode: "READY",
  references: [{ type: "DOCUMENT", id: document.documentId, version: 1 }],
};
const note = await api("POST", `${root}/admin/more/handover/notes`, noteBody);

assert.equal(
  (await api("GET", `${root}/more/handover?positionId=${role.position.clubPositionId}`)).items[0]
    .clubHandoverNoteId,
  note.clubHandoverNoteId,
);

const ack = await api("PUT", `${root}/more/handover/notes/${note.clubHandoverNoteId}/acknowledge`, {
  revision: note.revision,
});

await api(
  "PUT",
  `${root}/more/handover/notes/${note.clubHandoverNoteId}/acknowledge`,
  { revision: note.revision },
  409,
);

const revised = await api("PUT", `${root}/admin/more/handover/notes/${note.clubHandoverNoteId}`, {
  ...noteBody,
  revision: ack.revision,
  content: "새 절차: 증빙을 먼저 대조하고 미납 건을 전달합니다.",
});
const history = await api("GET", `${root}/more/handover/notes/${note.clubHandoverNoteId}/history`);

assert.ok(
  history.some(
    (event) => event.actionCode === "ACKNOWLEDGED" && event.content === noteBody.content,
  ),
);
assert.equal(
  (await api("GET", `${root}/more/handover/notes/${note.clubHandoverNoteId}/references`))[0]
    .version,
  1,
);

await api("DELETE", `${root}/admin/more/handover/notes/${note.clubHandoverNoteId}`, undefined, 409);
await api("GET", "/profile/next-actions");

assert.equal(
  (await api("GET", "/notifications/push")).available,
  false,
  "fixture must never send real push notifications",
);

console.log(
  JSON.stringify({
    passed: true,
    requests,
    clubId: club.clubId,
    noteId: note.clubHandoverNoteId,
    revision: revised.revision,
  }),
);
