package semo.back.service.feature.handover.biz;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.handover.vo.*;
import semo.back.service.feature.document.biz.ClubDocumentService;
import semo.back.service.feature.document.vo.DocumentDtos;

import static org.assertj.core.api.Assertions.*;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:handover_continuity;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:handover_continuity;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.master.driver-class-name=org.h2.Driver",
            "database.datasource.pub.slave1.driver-class-name=org.h2.Driver",
            "logging.level.org.hibernate.SQL=WARN",
            "spring.jpa.show-sql=false"
        })
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class HandoverContinuityIntegrationTest {
    @Autowired ClubHandoverService service;
    @Autowired semo.back.service.feature.profile.biz.PersonalWithdrawalService withdrawal;
    @Autowired ProfilePushSubscriptionRepository pushSubscriptions;
    @Autowired ProfilePushReceiptRepository pushReceipts;
    @Autowired semo.back.service.feature.attachment.biz.ResourceAttachmentPolicy attachmentPolicy;
    @Autowired semo.back.service.feature.club.biz.policy.ClubAccessResolver accessResolver;
    @Autowired ClubRepository clubs;
    @Autowired ProfileUserRepository users;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository profiles;
    @Autowired ClubFeatureRepository features;
    @Autowired ClubPositionRepository positions;
    @Autowired ClubMemberPositionRepository assignments;
    @Autowired ClubDocumentService documents;
    @Autowired ClubHandoverNoteRepository notes;
    @Autowired TodoItemRepository todoItems;
    @Autowired TodoItemAssigneeRepository todoAssignees;
    @Autowired semo.back.service.feature.profile.biz.PersonalSpaceService personal;
    @Autowired ClubScheduleEventRepository events;
    @Autowired ClubScheduleVoteRepository votes;
    @Autowired ClubScheduleVoteSelectionRepository selections;
    private Long clubId, termId, positionId, aliceId, aliceMemberId;
    private String owner, alice, bob;

    @BeforeEach
    void setup() {
        String suffix = UUID.randomUUID().toString();

        owner = "owner-" + suffix;
        alice = "alice-" + suffix;
        bob = "bob-" + suffix;
        clubId =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name("운영 연속성")
                                        .visibilityStatus("PUBLIC")
                                        .membershipPolicy("OPEN")
                                        .regionScope("NATIONWIDE")
                                        .regionLabel("전국")
                                        .active(true)
                                        .build())
                        .getClubId();

        Long ownerId = member(owner, "OWNER");

        aliceId = member(alice, "MEMBER");
        member(bob, "MEMBER");
        aliceMemberId = profiles.findById(aliceId).orElseThrow().getClubMemberId();

        for (String key : List.of("HANDOVER", "ROLE_MANAGEMENT", "DOCUMENT_LIBRARY")) {
            features.saveAndFlush(
                    ClubFeature.builder()
                            .clubId(clubId)
                            .featureKey(key)
                            .enabled(true)
                            .sortOrder(0)
                            .build());
        }

        positionId =
                positions
                        .saveAndFlush(
                                ClubPosition.builder()
                                        .clubId(clubId)
                                        .positionCode("TREASURER")
                                        .displayName("총무")
                                        .active(true)
                                        .createdByClubProfileId(ownerId)
                                        .build())
                        .getClubPositionId();
        assignments.saveAndFlush(
                ClubMemberPosition.builder()
                        .clubMemberId(aliceMemberId)
                        .clubPositionId(positionId)
                        .assignedByClubProfileId(ownerId)
                        .assignedAt(LocalDateTime.now())
                        .build());
        termId =
                service.createTerm(
                                clubId,
                                owner,
                                new CreateOperatingTermRequest(
                                        "2026년",
                                        "YEAR",
                                        LocalDate.of(2026, 1, 1),
                                        LocalDate.of(2026, 12, 31),
                                        null))
                        .clubOperatingTermId();
    }

    @Test
    void personalWithdrawal_removesPushEndpointAndDeliveryReceipts() {
        var user = users.findByUserKey(alice).orElseThrow();
        var subscription =
                pushSubscriptions.saveAndFlush(
                        ProfilePushSubscription.builder()
                                .profileId(user.getProfileId())
                                .endpointHash(UUID.randomUUID().toString())
                                .endpoint("https://fcm.googleapis.com/test")
                                .p256dh("test-key")
                                .authKey("test-auth")
                                .quietStart(0)
                                .quietEnd(0)
                                .timezone("UTC")
                                .nextAttemptAt(LocalDateTime.now())
                                .build());
        var receipt =
                pushReceipts.saveAndFlush(
                        ProfilePushReceipt.builder()
                                .subscriptionId(subscription.getProfilePushSubscriptionId())
                                .notificationId(1L)
                                .build());

        withdrawal.withdraw(alice, true);

        assertThat(pushSubscriptions.findById(subscription.getProfilePushSubscriptionId()))
                .isEmpty();
        assertThat(pushReceipts.findById(receipt.getProfilePushReceiptId())).isEmpty();
    }

    @Test
    void sharedAttachments_operatorCannotReplaceFilesAfterTransfer() {
        var note = create("READY");
        var access = accessResolver.requireActiveMember(clubId, owner);

        assertThatThrownBy(
                        () ->
                                attachmentPolicy.requireCanAttach(
                                        access, "HANDOVER_NOTE", note.clubHandoverNoteId()))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void sharedAttachments_currentRoleCanViewWithoutOperatorPermission() {
        var note = create("READY");

        assertThatCode(
                        () ->
                                attachmentPolicy.requireCanView(
                                        accessResolver.requireActiveMember(clubId, alice),
                                        "HANDOVER_NOTE",
                                        note.clubHandoverNoteId()))
                .doesNotThrowAnyException();
    }

    @Test
    void requestedChanges_remainsVisibleInOperatorWorkQueue() {
        var note = create("READY");

        service.requestChanges(
                clubId,
                note.clubHandoverNoteId(),
                alice,
                new HandoverReviewRequest(note.revision(), "정산 자료가 필요합니다"));

        assertThat(service.getCenter(clubId, owner, null).queueSummary().openHandoverNoteCount())
                .isEqualTo(1);
    }

    @Test
    void sameTerm_handover_isAvailableToCurrentRoleWithoutGlobalOperatorPermission() {
        var note = create("READY");

        assertThat(service.getRoleRecords(clubId, alice, positionId, termId, "절차", 0).items())
                .extracting(ClubHandoverNoteResponse::clubHandoverNoteId)
                .containsExactly(note.clubHandoverNoteId());
    }

    @Test
    void unrelatedRole_cannotReadTimelineByGuessingPositionId() {
        create("READY");

        assertThatThrownBy(() -> service.getRoleRecords(clubId, bob, positionId, null, "", 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void draft_currentRole_cannotReadContentOrHistory() {
        var note = create("DRAFT");

        assertThatThrownBy(() -> service.getHistory(clubId, note.clubHandoverNoteId(), alice))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void acknowledged_revisedContent_keepsAcknowledgedOriginalInHistory() {
        var note = create("READY");
        var acknowledged =
                service.acknowledgeHandoverNote(
                        clubId,
                        note.clubHandoverNoteId(),
                        alice,
                        new HandoverReviewRequest(note.revision(), null));

        service.updateHandoverNote(
                clubId,
                note.clubHandoverNoteId(),
                owner,
                request("변경된 절차", "READY", acknowledged.revision(), null));

        assertThat(service.getHistory(clubId, note.clubHandoverNoteId(), alice))
                .filteredOn(h -> h.actionCode().equals("ACKNOWLEDGED"))
                .extracting(HandoverHistoryResponse::content)
                .containsExactly("기존 절차");
    }

    @Test
    void staleAcknowledgement_rejectedAfterConcurrentEdit() {
        var note = create("READY");

        service.updateHandoverNote(
                clubId,
                note.clubHandoverNoteId(),
                owner,
                request("수정된 절차", "READY", note.revision(), null));

        assertThatThrownBy(
                        () ->
                                service.acknowledgeHandoverNote(
                                        clubId,
                                        note.clubHandoverNoteId(),
                                        alice,
                                        new HandoverReviewRequest(note.revision(), null)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void proxyAcknowledgement_withoutReason_isRejected() {
        var note = create("READY");

        assertThatThrownBy(
                        () ->
                                service.acknowledgeHandoverNote(
                                        clubId,
                                        note.clubHandoverNoteId(),
                                        owner,
                                        new HandoverReviewRequest(note.revision(), "")))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void proxyAcknowledgement_withReason_recordsExplicitProxyAction() {
        var note = create("READY");

        service.acknowledgeHandoverNote(
                clubId,
                note.clubHandoverNoteId(),
                owner,
                new HandoverReviewRequest(note.revision(), "담당자 부재로 대리 확인"));

        assertThat(service.getHistory(clubId, note.clubHandoverNoteId(), alice))
                .extracting(HandoverHistoryResponse::actionCode)
                .contains("PROXY_ACKNOWLEDGED");
    }

    @Test
    void publishedNote_delete_isRejected() {
        var note = create("READY");

        assertThatThrownBy(
                        () -> service.deleteHandoverNote(clubId, note.clubHandoverNoteId(), owner))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void requestChanges_keepsReasonAndRequiresNewReadyVersion() {
        var note = create("READY");
        var changed =
                service.requestChanges(
                        clubId,
                        note.clubHandoverNoteId(),
                        alice,
                        new HandoverReviewRequest(note.revision(), "정산 기준을 알려주세요"));

        assertThatThrownBy(
                        () ->
                                service.acknowledgeHandoverNote(
                                        clubId,
                                        note.clubHandoverNoteId(),
                                        alice,
                                        new HandoverReviewRequest(changed.revision(), null)))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void documentReference_republished_keepsChosenVersionAndShowsCurrentVersion() {
        var draft =
                documents.create(
                        clubId, owner, new DocumentDtos.DraftRequest("규정", "첫 내용", null, null));
        var published =
                documents.publish(
                        clubId,
                        owner,
                        draft.documentId(),
                        new DocumentDtos.ActionRequest(draft.revision()));
        var note =
                service.createHandoverNote(
                        clubId,
                        owner,
                        request(
                                "기존 절차",
                                "READY",
                                null,
                                List.of(
                                        new HandoverReferenceService.Reference(
                                                "DOCUMENT", published.documentId(), 1))));
        var edit =
                documents.edit(
                        clubId,
                        owner,
                        published.documentId(),
                        new DocumentDtos.DraftRequest("새 규정", "새 내용", null, published.revision()));

        documents.publish(
                clubId, owner, edit.documentId(), new DocumentDtos.ActionRequest(edit.revision()));

        assertThat(service.references(clubId, note.clubHandoverNoteId(), alice, null))
                .singleElement()
                .satisfies(
                        ref -> {
                            assertThat(ref.version()).isEqualTo(1);
                            assertThat(ref.currentStatus()).isEqualTo("발행 2판");
                        });
    }

    @Test
    void documentReference_archived_doesNotLeakSnapshotTitle() {
        var draft =
                documents.create(
                        clubId, owner, new DocumentDtos.DraftRequest("숨길 규정", "본문", null, null));
        var published =
                documents.publish(
                        clubId,
                        owner,
                        draft.documentId(),
                        new DocumentDtos.ActionRequest(draft.revision()));
        var note =
                service.createHandoverNote(
                        clubId,
                        owner,
                        request(
                                "기존 절차",
                                "READY",
                                null,
                                List.of(
                                        new HandoverReferenceService.Reference(
                                                "DOCUMENT", published.documentId(), 1))));

        documents.archive(
                clubId,
                owner,
                published.documentId(),
                new DocumentDtos.ActionRequest(published.revision()));

        assertThat(service.references(clubId, note.clubHandoverNoteId(), alice, null))
                .extracting(HandoverReferenceService.View::title)
                .containsExactly("현재 열람할 수 없는 자료");
    }

    @Test
    void personalActions_assignedTaskAppearsOnceAndDisappearsWhenFeatureDisabled() {
        var activation =
                features.saveAndFlush(
                        ClubFeature.builder()
                                .clubId(clubId)
                                .featureKey("TODO")
                                .enabled(true)
                                .sortOrder(0)
                                .build());
        var todo =
                todoItems.saveAndFlush(
                        TodoItem.builder()
                                .clubId(clubId)
                                .createdByClubProfileId(aliceId)
                                .assignedClubProfileId(aliceId)
                                .todoType("GENERAL")
                                .assignmentMode("DIRECT")
                                .statusCode("IN_PROGRESS")
                                .title("마감 업무")
                                .description("확인")
                                .build());

        todoAssignees.saveAndFlush(
                TodoItemAssignee.builder()
                        .todoItemId(todo.getTodoItemId())
                        .clubProfileId(aliceId)
                        .assignedByClubProfileId(aliceId)
                        .build());

        assertThat(personal.getNextActions(alice))
                .extracting(
                        semo.back.service.feature.profile.biz.PersonalSpaceService.NextAction::id)
                .containsExactly(todo.getTodoItemId());

        features.delete(activation);

        assertThat(personal.getNextActions(alice)).isEmpty();
    }

    @Test
    void personalActions_unrelatedMember_cannotSeeAssignedTask() {
        features.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("TODO")
                        .enabled(true)
                        .sortOrder(0)
                        .build());
        todoItems.saveAndFlush(
                TodoItem.builder()
                        .clubId(clubId)
                        .createdByClubProfileId(aliceId)
                        .assignedClubProfileId(aliceId)
                        .todoType("GENERAL")
                        .assignmentMode("DIRECT")
                        .statusCode("IN_PROGRESS")
                        .title("담당자 전용 업무")
                        .description("확인")
                        .build());

        assertThat(personal.getNextActions(bob)).isEmpty();
    }

    @Test
    void personalActions_votesBeforeStartOrAfterResponse_areNotActionable() {
        features.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey("POLL")
                        .enabled(true)
                        .sortOrder(0)
                        .build());

        var today = LocalDate.now(java.time.ZoneId.of("Asia/Seoul"));

        votes.saveAndFlush(
                ClubScheduleVote.builder()
                        .clubId(clubId)
                        .authorClubProfileId(aliceId)
                        .title("미래 투표")
                        .voteStartDate(today.plusDays(1))
                        .voteEndDate(today.plusDays(2))
                        .build());

        assertThat(personal.getNextActions(alice)).isEmpty();
    }

    @Test
    void positionAssignmentRemoved_revokesRoleTimelineImmediately() {
        create("READY");
        assignments.deleteAll(assignments.findByClubMemberId(aliceMemberId));

        assertThatThrownBy(() -> service.getRoleRecords(clubId, alice, positionId, null, "", 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    private ClubHandoverNoteResponse create(String status) {
        return service.createHandoverNote(clubId, owner, request("기존 절차", status, null, null));
    }

    private UpsertHandoverNoteRequest request(
            String content,
            String status,
            Long revision,
            List<HandoverReferenceService.Reference> refs) {
        return new UpsertHandoverNoteRequest(
                termId,
                termId,
                positionId,
                aliceId,
                "회비 마감 절차",
                content,
                status,
                null,
                revision,
                refs);
    }

    private Long member(String key, String role) {
        var user = users.saveAndFlush(ProfileUser.builder().userKey(key).displayName(key).build());
        var member =
                members.saveAndFlush(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(user.getProfileId())
                                .roleCode(role)
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        return profiles.saveAndFlush(
                        ClubProfile.builder()
                                .clubMemberId(member.getClubMemberId())
                                .displayName(key)
                                .build())
                .getClubProfileId();
    }
}
