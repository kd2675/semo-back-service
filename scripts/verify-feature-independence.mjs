// Product feature independence: writes ONLY to the marked disposable H2 fixture.
// Start :semo-back-service:journeyServer first. Run this script from any directory.
import assert from "node:assert/strict";

const base = "http://127.0.0.1:30280/api/semo/v1";

assert.equal(
  (await (await fetch(`${base}/__journey-fixture`)).json()).fixture,
  "semo-disposable-h2",
);

const owner = `coupling-owner-${Date.now()}`;
const member = `${owner}-member`;
let calls = 0;

async function request(method, path, data, user = owner) {
  const response = await fetch(base + path, {
    method,
    headers: {
      "Content-Type": "application/json",
      "X-User-Key": user,
      "X-User-Name": user,
      "X-User-Role": "USER",
    },
    ...(data === undefined ? {} : { body: JSON.stringify(data) }),
    signal: AbortSignal.timeout(15000),
  });

  calls++;

  return { status: response.status, body: await response.json() };
}

async function api(method, path, data, user = owner) {
  const result = await request(method, path, data, user);

  assert.equal(result.status, 200, `${method} ${path}: ${JSON.stringify(result.body)}`);

  return result.body.data;
}

await api("POST", "/profile/initialize");
await api("POST", "/profile/initialize", undefined, member);

const club = await api("POST", "/clubs", {
  name: "기능 독립성 감사",
  membershipPolicy: "OPEN",
  visibilityStatus: "PUBLIC",
  activityCategory: "OTHER",
});
const root = `/clubs/${club.clubId}`;

await api("POST", `${root}/join-requests`, {}, member);
await api("PUT", `${root}/features`, {
  enabledFeatureKeys: ["TODO", "SCHEDULE_MANAGE", "BRACKET", "TOURNAMENT_RECORD"],
});

const catalog = await api("GET", `${root}/features`);

const date = (days) => new Date(Date.now() + days * 86400000).toISOString().slice(0, 10);

const event = await api("POST", `${root}/schedule/events`, {
  title: "연결 원본 일정",
  startDate: date(5),
  startTime: "10:00",
  endTime: "12:00",
  postToBoard: true,
  postToCalendar: true,
});
const home = await api("GET", `${root}/admin/more/todos`);
const person = home.availableMembers[0];

assert.ok(person);

const todoInput = {
  title: "연결된 업무",
  description: "원본을 꺼도 설명 수정이 가능해야 함",
  todoType: "OPERATIONS",
  assignmentMode: "DIRECT_ASSIGN",
  assignedClubProfileIds: [person.clubProfileId],
  priorityCode: "NORMAL",
  recurrenceFrequency: "NONE",
  linkedScheduleEventId: event.eventId,
};
const todo = await api("POST", `${root}/admin/more/todos`, todoInput);

await api("PUT", `${root}/features`, {
  enabledFeatureKeys: ["TODO", "BRACKET", "TOURNAMENT_RECORD"],
});

const disabledHome = await api("GET", `${root}/admin/more/todos`);
const preserved = disabledHome.items.find((item) => item.todoItemId === todo.todoItemId);
const update = await request("PUT", `${root}/admin/more/todos/${todo.todoItemId}`, {
  ...todoInput,
  description: "연결 유지하고 설명만 수정",
});

assert.equal(update.status, 200, JSON.stringify(update.body));
assert.equal(update.body.data.linkedScheduleEventId, event.eventId);

const blockedNewLink = await request("POST", `${root}/admin/more/todos`, todoInput);

assert.equal(
  blockedNewLink.status,
  400,
  "New schedule links must still require the source feature",
);

const unlinked = await request("PUT", `${root}/admin/more/todos/${todo.todoItemId}`, {
  ...todoInput,
  description: "연결을 버리고 수정",
  linkedScheduleEventId: null,
});

assert.equal(unlinked.status, 200, JSON.stringify(unlinked.body));

const findings = [
  {
    id: "F01",
    scenario: "TODO edit after SCHEDULE_MANAGE OFF",
    retainedLinkId: preserved?.linkedScheduleEventId,
    unchangedLinkUpdateStatus: update.status,
    unchangedLinkUpdateMessage: update.body.message,
    removedLinkUpdateStatus: unlinked.status,
  },
];

const tournament = await api("POST", `${root}/more/tournaments`, {
  title: "비활성화할 원본 대회",
  applicationStartAt: `${date(-1)}T00:00:00`,
  applicationEndAt: `${date(3)}T23:00:00`,
  startDate: date(5),
  endDate: date(5),
  matchFormat: "SINGLE",
  feeRequired: false,
  postToBoard: true,
  postToCalendar: false,
});
const tournamentId = tournament.tournamentRecordId;

await api("PUT", `${root}/admin/more/tournaments/${tournamentId}/review`, {
  approvalStatus: "APPROVED",
});

for (const user of [owner, member]) {
  const detail = await api(
    "POST",
    `${root}/more/tournaments/${tournamentId}/applications`,
    { applicationNote: "감사 재현용" },
    user,
  );
  const operatorView = await api("GET", `${root}/more/tournaments/${tournamentId}`);
  const applicationId = operatorView.applications.find(
    (item) => item.clubProfileId === detail.viewerClubProfileId,
  )?.tournamentApplicationId;

  assert.ok(applicationId, JSON.stringify(detail));

  await api(
    "PUT",
    `${root}/more/tournaments/${tournamentId}/applications/${applicationId}/review`,
    { applicationStatus: "APPROVED" },
  );
}

const bracketHome = await api("GET", `${root}/more/brackets`);
const source = bracketHome.importableTournaments.find(
  (item) => item.tournamentRecordId === tournamentId,
);

assert.ok(source);

const bracketInput = {
  title: "독립 운영할 대진표",
  bracketType: "SINGLE_ELIMINATION",
  participantType: "MEMBER",
  sourceType: "TOURNAMENT",
  sourceTournamentRecordId: tournamentId,
  participants: source.participants.map((p, index) => ({
    clubProfileId: p.clubProfileId,
    displayName: p.displayName,
    sourceTournamentApplicationId: p.tournamentApplicationId,
    seedNumber: index + 1,
  })),
};
const bracket = await api("POST", `${root}/more/brackets`, bracketInput);

await api("PUT", `${root}/features`, { enabledFeatureKeys: ["TODO", "BRACKET"] });

const detail = await api("GET", `${root}/more/brackets/${bracket.bracketRecordId}`);
const bracketUpdate = await request("PUT", `${root}/more/brackets/${bracket.bracketRecordId}`, {
  ...bracketInput,
  title: "제목만 수정",
});

assert.equal(bracketUpdate.status, 200, JSON.stringify(bracketUpdate.body));
assert.equal(JSON.stringify(detail).includes("비활성화할 원본 대회"), false);

const spoofed = await request("PUT", `${root}/more/brackets/${bracket.bracketRecordId}`, {
  ...bracketInput,
  participants: bracketInput.participants.map((item, index) =>
    index === 0 ? { ...item, clubProfileId: bracketInput.participants[1].clubProfileId } : item,
  ),
});

assert.equal(
  spoofed.status,
  400,
  "Retained snapshots must not permit replacing the participant identity",
);

findings.push({
  id: "F02",
  scenario: "Imported bracket after TOURNAMENT_RECORD OFF",
  sourceTitleStillVisible: JSON.stringify(detail).includes("비활성화할 원본 대회"),
  originalSourceStatus: (await request("GET", `${root}/more/tournaments/${tournamentId}`)).status,
  titleOnlyUpdateStatus: bracketUpdate.status,
  message: bracketUpdate.body.message,
});
await api("PUT", `${root}/features`, { enabledFeatureKeys: ["NOTICE", "TODO", "BRACKET"] });

const notice = await api("POST", `${root}/board/notices`, {
  title: "비활성 공지 노출 점검",
  content: "공지 기능을 끄면 집계에서도 숨겨야 하는 본문",
  postToBoard: true,
  postToCalendar: false,
});

await api("PUT", `${root}/features`, { enabledFeatureKeys: ["TODO", "BRACKET"] });

const legacyBoard = await request("GET", `${root}/board`);
const originalNotice = await request("GET", `${root}/board/notices/${notice.noticeId}`);

assert.equal(legacyBoard.status, 200);
assert.equal(JSON.stringify(legacyBoard.body).includes("비활성 공지 노출 점검"), false);
assert.equal(originalNotice.status, 400);

findings.push({
  id: "F03",
  scenario: "Club board summary after NOTICE OFF",
  boardStatus: legacyBoard.status,
  disabledNoticeStillVisible: JSON.stringify(legacyBoard.body).includes("비활성 공지 노출 점검"),
  originalNoticeStatus: originalNotice.status,
  originalNoticeMessage: originalNotice.body.message,
});
// Existing decision references and financial optional labels must survive source deactivation.
await api("PUT", `${root}/features`, {
  enabledFeatureKeys: ["TODO", "BRACKET", "DECISION_LOG", "FINANCE", "SCHEDULE_MANAGE"],
});

const decisionInput = {
  recordType: "DECISION",
  visibilityScope: "OPERATORS",
  title: "기존 연결 보존",
  decisionContent: "결정 본문",
  deciderClubProfileIds: [person.clubProfileId],
  participantClubProfileIds: [],
  relatedResources: [{ resourceType: "TODO_ITEM", resourceId: todo.todoItemId }],
  followUpTodoItemIds: [],
};
const decision = await api("POST", `${root}/admin/more/decisions/records`, decisionInput);
const expenseInput = {
  title: "일정 연결 지출",
  categoryCode: "OTHER",
  amount: 1000,
  spentAt: `${date(0)}T10:00:00`,
  linkedScheduleEventId: event.eventId,
};
const expense = await api("POST", `${root}/admin/more/finance/expenses`, expenseInput);

await api("PUT", `${root}/features`, {
  enabledFeatureKeys: ["BRACKET", "DECISION_LOG", "FINANCE"],
});

const updatedDecision = await api(
  "PUT",
  `${root}/admin/more/decisions/records/${decision.decisionRecordId}`,
  { ...decisionInput, title: "업무 OFF 이후 편집" },
);

assert.equal(updatedDecision.title, "업무 OFF 이후 편집");
assert.deepEqual(
  updatedDecision.resourceLinks,
  decision.resourceLinks,
  "Editing a decision must preserve the saved references after the source feature is disabled",
);

const rejectedDecisionLink = await request(
  "POST",
  `${root}/admin/more/decisions/records`,
  decisionInput,
);

assert.equal(rejectedDecisionLink.status, 400);

const updatedExpense = await api(
  "PUT",
  `${root}/admin/more/finance/expenses/${expense.expenseId}`,
  { ...expenseInput, title: "일정 OFF 이후 정정", reason: "독립 편집 검증" },
);

assert.equal(updatedExpense.linkedScheduleEventId, event.eventId);
assert.equal(updatedExpense.linkedScheduleEventTitle, null);
assert.equal(
  updatedExpense.relatedEventName,
  expense.relatedEventName,
  "Unrelated edits must preserve the financial record snapshot",
);
assert.equal(
  (await request("POST", `${root}/admin/more/finance/expenses`, expenseInput)).status,
  400,
  "New financial schedule links must still require the source feature",
);

const operations = await api("GET", `${root}/admin/more/finance/operations`);

assert.deepEqual(operations.scheduleOptions, []);

findings.push({
  id: "F12",
  existingDecisionReferenceEditable: true,
  newDisabledReferenceStatus: rejectedDecisionLink.status,
});
findings.push({
  id: "F13",
  expenseEditableAfterSourceDisabled: true,
  disabledSourceTitleHidden: true,
  disabledScheduleOptionsEmpty: true,
});

// Each available app feature must open with only its declared prerequisites and mandatory foundation.
const overrides = {
  NOTICE: ["/board/notices"],
  SCHEDULE_MANAGE: ["/schedule"],
  POLL: ["/schedule", "/schedule/votes/summary"],
  ATTENDANCE: ["/schedule/attendance/summary"],
  JOIN_REQUEST: ["/admin/more/join-requests"],
};
const standalone = [];

for (const feature of catalog.filter((item) => item.available)) {
  await api("PUT", `${root}/features`, { enabledFeatureKeys: [feature.featureKey] });

  const current = await api("GET", `${root}/features`);
  const expected = new Set([
    feature.featureKey,
    ...feature.requiredFeatureKeys,
    ...current.filter((item) => item.mandatory).map((item) => item.featureKey),
  ]);

  assert.deepEqual(
    current
      .filter((item) => item.enabled)
      .map((item) => item.featureKey)
      .sort(),
    [...expected].sort(),
  );

  const paths = overrides[feature.featureKey] ?? [
    feature.userPath.slice(root.length),
    feature.adminPath.slice(root.length),
  ];

  for (const path of [...new Set(paths)]) {
    await api("GET", root + path);
  }

  const summary = await api("GET", `${root}/more/summary`);

  assert.ok(summary, feature.featureKey);
  assert.deepEqual(
    summary.featureStatuses.filter((item) => item.queueAvailable === false),
    [],
    `${feature.featureKey}: standalone summary must not silently degrade`,
  );

  if (feature.featureKey === "TODO") {
    await api("POST", `${root}/admin/more/todos`, {
      ...todoInput,
      title: "단독 업무",
      linkedScheduleEventId: null,
    });
  }
  if (feature.featureKey === "NOTICE") {
    await api("POST", `${root}/board/notices`, {
      title: "단독 공지",
      content: "다른 기능 없이 공지 작성",
      postToBoard: true,
      postToCalendar: false,
    });
  }
  if (feature.featureKey === "SCHEDULE_MANAGE") {
    await api("POST", `${root}/schedule/events`, {
      title: "단독 일정",
      startDate: date(5),
      startTime: "10:00",
      endTime: "11:00",
      postToBoard: true,
      postToCalendar: true,
    });
  }
  if (feature.featureKey === "POLL") {
    await api("POST", `${root}/schedule/votes`, {
      title: "단독 투표",
      voteStartDate: date(0),
      voteEndDate: date(5),
      optionLabels: ["선택 1", "선택 2"],
      postToBoard: true,
      postToCalendar: false,
    });
  }
  if (feature.featureKey === "BRACKET") {
    await api("POST", `${root}/more/brackets`, {
      title: "단독 대진표",
      bracketType: "SINGLE_ELIMINATION",
      participantType: "GUEST",
      sourceType: "DIRECT",
      participants: [
        { displayName: "참가자 1", seedNumber: 1 },
        { displayName: "참가자 2", seedNumber: 2 },
      ],
    });
  }
  if (feature.featureKey === "TOURNAMENT_RECORD") {
    const paid = await api("POST", `${root}/more/tournaments`, {
      title: "재정 없는 유료 대회",
      applicationStartAt: `${date(-1)}T00:00:00`,
      applicationEndAt: `${date(3)}T23:00:00`,
      startDate: date(5),
      endDate: date(5),
      matchFormat: "SINGLE",
      feeRequired: true,
      feeAmount: 1000,
      feeCurrencyCode: "KRW",
      postToBoard: true,
      postToCalendar: false,
    });

    await api("PUT", `${root}/admin/more/tournaments/${paid.tournamentRecordId}/review`, {
      approvalStatus: "APPROVED",
    });

    const application = await api(
      "POST",
      `${root}/more/tournaments/${paid.tournamentRecordId}/applications`,
      {},
    );
    const ownApplication = application.applications.find(
      (item) => item.clubProfileId === application.viewerClubProfileId,
    );

    assert.ok(ownApplication);

    const approved = await api(
      "PUT",
      `${root}/more/tournaments/${paid.tournamentRecordId}/applications/${ownApplication.tournamentApplicationId}/review`,
      { applicationStatus: "APPROVED" },
    );

    assert.equal(
      approved.applications.find(
        (item) => item.tournamentApplicationId === ownApplication.tournamentApplicationId,
      ).financePaymentId,
      null,
    );
  }
  if (feature.featureKey === "DECISION_LOG") {
    await api("POST", `${root}/admin/more/decisions/records`, {
      ...decisionInput,
      title: "단독 결정",
      relatedResources: [],
    });
  }
  if (feature.featureKey === "FINANCE") {
    const standaloneExpense = await api("POST", `${root}/admin/more/finance/expenses`, {
      ...expenseInput,
      title: "단독 지출",
      linkedScheduleEventId: null,
      relatedEventName: "직접 입력한 이름",
    });
    const cleared = await api(
      "PUT",
      `${root}/admin/more/finance/expenses/${standaloneExpense.expenseId}`,
      {
        ...expenseInput,
        title: "단독 지출 정정",
        linkedScheduleEventId: null,
        relatedEventName: null,
        reason: "직접 입력한 이름 제거",
      },
    );

    assert.equal(
      cleared.relatedEventName,
      null,
      "Unlinked expenses must still allow clearing a manually entered name",
    );
  }

  standalone.push(feature.featureKey);
}

const approvalClub = await api("POST", "/clubs", {
  name: "가입 승인 정책 독립 검증",
  membershipPolicy: "APPROVAL",
  visibilityStatus: "PUBLIC",
  activityCategory: "OTHER",
});
const approvalRoot = `/clubs/${approvalClub.clubId}`;

await api("PUT", `${approvalRoot}/features`, { enabledFeatureKeys: [] });

const approvalFeatures = await api("GET", `${approvalRoot}/features`);

assert.ok(
  approvalFeatures.find(
    (item) => item.featureKey === "JOIN_REQUEST" && item.enabled && item.mandatory,
  ),
);

await api("GET", `${approvalRoot}/admin/more/join-requests`);
standalone.push("JOIN_REQUEST");

assert.equal(standalone.length, catalog.length);

console.log(
  JSON.stringify(
    {
      calls,
      linkedSourceChecks: findings,
      standaloneFeatures: standalone,
      standaloneCreateFlows: 8,
    },
    null,
    2,
  ),
);
