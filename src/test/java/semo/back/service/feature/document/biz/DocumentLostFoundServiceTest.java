package semo.back.service.feature.document.biz;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.document.vo.DocumentDtos;
import semo.back.service.feature.lostfound.biz.ClubLostFoundService;
import semo.back.service.feature.lostfound.vo.LostFoundDtos;
import semo.back.service.feature.position.biz.ClubCapability;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:document_lost_found_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:document_lost_found_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "logging.level.org.hibernate.SQL=WARN",
            "spring.jpa.show-sql=false"
        })
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class DocumentLostFoundServiceTest {
    @Autowired private ClubDocumentService documents;
    @Autowired private ClubLostFoundService lostFound;
    @Autowired private DocumentVersionRepository versions;
    @Autowired private LostFoundClaimRepository claims;
    @Autowired private ClubRepository clubs;
    @Autowired private ProfileUserRepository users;
    @Autowired private ClubMemberRepository members;
    @Autowired private ClubProfileRepository profiles;
    @Autowired private ClubFeatureRepository activations;
    @Autowired private ClubPositionRepository positions;
    @Autowired private ClubMemberPositionRepository assignments;
    @Autowired private ClubPositionPermissionRepository grants;
    @Autowired private ClubNotificationRepository notifications;
    private Long clubId;
    private String owner;
    private String alice;
    private String bob;

    @BeforeEach
    void setup() {
        String suffix = UUID.randomUUID().toString();

        owner = "doc-owner-" + suffix;
        alice = "doc-alice-" + suffix;
        bob = "doc-bob-" + suffix;
        clubId =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name("문서·분실물 검증")
                                        .visibilityStatus("PUBLIC")
                                        .membershipPolicy("OPEN")
                                        .regionScope("NATIONWIDE")
                                        .regionLabel("전국")
                                        .active(true)
                                        .build())
                        .getClubId();
        member(owner, "OWNER");
        member(alice, "MEMBER");
        member(bob, "MEMBER");
        enable("DOCUMENT_LIBRARY");
        enable("LOST_FOUND");
    }

    @Test
    void document_publish_editAndRepublish_preservesPriorSnapshotAndHidesNewDraft() {
        var first = publishDraft("첫 규정", "첫 본문", "https://example.test/v1");
        var edited =
                documents.edit(
                        clubId,
                        owner,
                        first.documentId(),
                        new DocumentDtos.DraftRequest(
                                "비공개 개정 제목",
                                "비공개 개정 본문",
                                "https://example.test/v2",
                                first.revision()));

        assertThat(documents.detail(clubId, alice, first.documentId(), false).content())
                .isEqualTo("첫 본문");
        assertThat(documents.list(clubId, alice, false, 0).items().getFirst().title())
                .isEqualTo("첫 규정");

        documents.publish(
                clubId,
                owner,
                first.documentId(),
                new DocumentDtos.ActionRequest(edited.revision()));

        assertThat(documents.version(clubId, alice, first.documentId(), false, 1))
                .extracting(
                        DocumentDtos.Version::title,
                        DocumentDtos.Version::content,
                        DocumentDtos.Version::referenceUrl)
                .containsExactly("첫 규정", "첫 본문", "https://example.test/v1");
    }

    @Test
    void document_draft_regularMember_cannotReadDetailOrHistory() {
        var draft = documents.create(clubId, owner, draft());

        assertThat(documents.list(clubId, alice, false, 0).items()).isEmpty();
        assertThatThrownBy(() -> documents.detail(clubId, alice, draft.documentId(), false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(() -> documents.versions(clubId, alice, draft.documentId(), false, 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void document_staleDraftRevision_rejectsConcurrentOverwrite() {
        var draft = documents.create(clubId, owner, draft());

        documents.edit(
                clubId,
                owner,
                draft.documentId(),
                new DocumentDtos.DraftRequest("새 제목", "새 본문", null, draft.revision()));

        assertThatThrownBy(
                        () ->
                                documents.edit(
                                        clubId,
                                        owner,
                                        draft.documentId(),
                                        new DocumentDtos.DraftRequest(
                                                "낡은 변경", "낡은 본문", null, draft.revision())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void document_repeatPublish_rejectsWithoutAddingVersion() {
        var published = publishDraft("문서", "본문", null);

        assertThatThrownBy(
                        () ->
                                documents.publish(
                                        clubId,
                                        owner,
                                        published.documentId(),
                                        new DocumentDtos.ActionRequest(published.revision())))
                .isInstanceOf(SemoException.ConflictException.class);
        assertThat(
                        versions.findByDocumentIdAndClubIdAndVersionNumber(
                                published.documentId(), clubId, 2))
                .isEmpty();
    }

    @Test
    void document_archive_preservesHistoryAndBlocksMemberAndFurtherEdits() {
        var published = publishDraft("문서", "본문", null);
        var archived =
                documents.archive(
                        clubId,
                        owner,
                        published.documentId(),
                        new DocumentDtos.ActionRequest(published.revision()));

        assertThat(documents.version(clubId, owner, published.documentId(), true, 1).content())
                .isEqualTo("본문");
        assertThatThrownBy(() -> documents.detail(clubId, alice, published.documentId(), false))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
        assertThatThrownBy(
                        () ->
                                documents.edit(
                                        clubId,
                                        owner,
                                        published.documentId(),
                                        new DocumentDtos.DraftRequest(
                                                "수정", "수정", null, archived.revision())))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "http://example.test",
                "javascript:alert(1)",
                "https://user:secret@example.test",
                "https://",
                "//example.test"
            })
    void document_invalidReference_rejectsUnsafeAddress(String url) {
        assertThatThrownBy(
                        () ->
                                documents.create(
                                        clubId,
                                        owner,
                                        new DocumentDtos.DraftRequest("문서", "본문", url, null)))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void document_featureOff_deniesReadAndWriteWithoutDeletingPublishedVersion() {
        var published = publishDraft("문서", "본문", null);

        disable("DOCUMENT_LIBRARY");

        assertThatThrownBy(() -> documents.detail(clubId, owner, published.documentId(), true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> documents.create(clubId, owner, draft()))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(
                        versions.findByDocumentIdAndClubIdAndVersionNumber(
                                published.documentId(), clubId, 1))
                .isPresent();
    }

    @Test
    void document_anotherClub_rejectsForeignDocumentId() {
        var published = publishDraft("문서", "본문", null);
        Long old = clubId;

        clubId = anotherClub();
        member(owner, "OWNER");
        enable("DOCUMENT_LIBRARY");

        assertThatThrownBy(() -> documents.detail(clubId, owner, published.documentId(), true))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);

        clubId = old;
    }

    @Test
    void document_delegatedViewer_readsDraftButCannotPublish() {
        var draft = documents.create(clubId, owner, draft());

        grant(alice, ClubCapability.DOCUMENT_VIEW);

        assertThat(documents.detail(clubId, alice, draft.documentId(), true).canManage()).isFalse();
        assertThatThrownBy(
                        () ->
                                documents.publish(
                                        clubId,
                                        alice,
                                        draft.documentId(),
                                        new DocumentDtos.ActionRequest(draft.revision())))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void document_delegatedManager_completesStandalonePublishing() {
        grant(alice, ClubCapability.DOCUMENT_MANAGE);

        var draft = documents.create(clubId, alice, draft());

        assertThat(
                        documents
                                .publish(
                                        clubId,
                                        alice,
                                        draft.documentId(),
                                        new DocumentDtos.ActionRequest(draft.revision()))
                                .statusCode())
                .isEqualTo("PUBLISHED");
    }

    @Test
    void document_regularMember_cannotCreateDraft() {
        assertThatThrownBy(() -> documents.create(clubId, alice, draft()))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void document_list_isBoundedAtTwentyItems() {
        for (int i = 0; i < 21; i++) {
            documents.create(clubId, owner, draft());
        }

        assertThat(documents.list(clubId, owner, true, 0).items()).hasSize(20);
        assertThat(documents.list(clubId, owner, true, 1).items()).hasSize(1);
    }

    @Test
    void lostFound_publicDetail_doesNotExposeAnotherClaimOrContact() {
        var item = item();

        lostFound.claim(clubId, alice, item.itemId(), evidence());

        assertThat(lostFound.detail(clubId, bob, item.itemId(), false).toString())
                .doesNotContain("secret-evidence", "private-contact", alice);
        assertThat(lostFound.detail(clubId, owner, item.itemId(), false).myClaim()).isNull();
        assertThatThrownBy(() -> lostFound.claims(clubId, bob, item.itemId(), 0))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void lostFound_regularMember_cannotReviewOrCancelAnotherClaim() {
        var item = item();
        var claim = lostFound.claim(clubId, alice, item.itemId(), evidence());

        assertThatThrownBy(
                        () ->
                                lostFound.review(
                                        clubId,
                                        bob,
                                        item.itemId(),
                                        claim.claimId(),
                                        review("APPROVED")))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> lostFound.cancel(clubId, bob, item.itemId(), claim.claimId()))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void lostFound_approvedClaim_cancelReopensItemAndKeepsPrivateHistory() {
        var item = item();
        var claim = lostFound.claim(clubId, alice, item.itemId(), evidence());

        lostFound.review(clubId, owner, item.itemId(), claim.claimId(), review("APPROVED"));
        lostFound.cancel(clubId, alice, item.itemId(), claim.claimId());

        assertThat(lostFound.detail(clubId, owner, item.itemId(), true).statusCode())
                .isEqualTo("OPEN");
        assertThat(lostFound.myClaims(clubId, alice, 0).items().getFirst().statusCode())
                .isEqualTo("CANCELLED");
        assertThatThrownBy(() -> lostFound.claim(clubId, alice, item.itemId(), evidence()))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void lostFound_handover_closesOtherPendingClaimsAndCreatesPrivateDeepLinkNotifications() {
        var item = item();
        var first = lostFound.claim(clubId, alice, item.itemId(), evidence());
        var other = lostFound.claim(clubId, bob, item.itemId(), evidence());

        lostFound.review(clubId, owner, item.itemId(), first.claimId(), review("APPROVED"));

        var current = lostFound.detail(clubId, owner, item.itemId(), true);

        lostFound.handOver(
                clubId,
                owner,
                item.itemId(),
                new LostFoundDtos.ItemAction(current.revision(), null));

        assertThat(claims.findById(other.claimId()).orElseThrow().getStatusCode())
                .isEqualTo("REJECTED");
        assertThat(
                        notifications.findFeed(
                                users.findByUserKey(alice).orElseThrow().getProfileId(),
                                false,
                                null,
                                org.springframework.data.domain.PageRequest.of(0, 20)))
                .allSatisfy(
                        notification -> {
                            assertThat(notification.getTargetPath())
                                    .isEqualTo(
                                            "/clubs/"
                                                    + clubId
                                                    + "/more/lost-found/"
                                                    + item.itemId());
                            assertThat(notification.getMessage())
                                    .doesNotContain("secret-evidence", "private-contact");
                        });
        assertThatThrownBy(() -> lostFound.cancel(clubId, alice, item.itemId(), first.claimId()))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void lostFound_approvedClaim_remainsInOperatingQueueUntilHandover() {
        var item = item();
        var claim = lostFound.claim(clubId, alice, item.itemId(), evidence());

        lostFound.review(clubId, owner, item.itemId(), claim.claimId(), review("APPROVED"));

        assertThat(lostFound.pendingClaims(clubId, owner, 0).items())
                .extracting(LostFoundDtos.Claim::statusCode)
                .containsExactly("APPROVED");
        assertThat(lostFound.countPendingClaims(clubId)).isEqualTo(1);

        var current = lostFound.detail(clubId, owner, item.itemId(), true);

        lostFound.handOver(
                clubId,
                owner,
                item.itemId(),
                new LostFoundDtos.ItemAction(current.revision(), null));

        assertThat(lostFound.pendingClaims(clubId, owner, 0).items()).isEmpty();
        assertThat(lostFound.countPendingClaims(clubId)).isZero();
    }

    @Test
    void lostFound_delegatedManager_cannotApproveOwnClaim() {
        var item = item();
        var claim = lostFound.claim(clubId, alice, item.itemId(), evidence());

        grant(alice, ClubCapability.LOST_FOUND_MANAGE);

        assertThatThrownBy(
                        () ->
                                lostFound.review(
                                        clubId,
                                        alice,
                                        item.itemId(),
                                        claim.claimId(),
                                        review("APPROVED")))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void lostFound_delegatedViewer_readsPrivateQueueButCannotReview() {
        var item = item();
        var claim = lostFound.claim(clubId, alice, item.itemId(), evidence());

        grant(bob, ClubCapability.LOST_FOUND_VIEW);

        assertThat(lostFound.claims(clubId, bob, item.itemId(), 0).items().getFirst().evidence())
                .isEqualTo("secret-evidence");
        assertThatThrownBy(
                        () ->
                                lostFound.review(
                                        clubId,
                                        bob,
                                        item.itemId(),
                                        claim.claimId(),
                                        review("APPROVED")))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void lostFound_archiveRequiresReason_andDeniesNewClaims() {
        var created = item();
        var item = lostFound.detail(clubId, owner, created.itemId(), true);

        assertThatThrownBy(
                        () ->
                                lostFound.archive(
                                        clubId,
                                        owner,
                                        item.itemId(),
                                        new LostFoundDtos.ItemAction(item.revision(), " ")))
                .isInstanceOf(SemoException.ValidationException.class);

        lostFound.archive(
                clubId,
                owner,
                item.itemId(),
                new LostFoundDtos.ItemAction(item.revision(), "보관 기한 종료"));

        assertThatThrownBy(() -> lostFound.claim(clubId, alice, item.itemId(), evidence()))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void lostFound_featureOff_blocksReadWriteAndPreservesClaims() {
        var item = item();
        var claim = lostFound.claim(clubId, alice, item.itemId(), evidence());

        disable("LOST_FOUND");

        assertThatThrownBy(() -> lostFound.detail(clubId, owner, item.itemId(), true))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThatThrownBy(() -> lostFound.cancel(clubId, alice, item.itemId(), claim.claimId()))
                .isInstanceOf(SemoException.ForbiddenException.class);
        assertThat(claims.findById(claim.claimId())).isPresent();
    }

    @Test
    void lostFound_anotherClub_cannotReadOrReviewClaim() {
        var item = item();
        var claim = lostFound.claim(clubId, alice, item.itemId(), evidence());

        clubId = anotherClub();
        member(owner, "OWNER");
        enable("LOST_FOUND");

        assertThatThrownBy(
                        () ->
                                lostFound.review(
                                        clubId,
                                        owner,
                                        item.itemId(),
                                        claim.claimId(),
                                        review("APPROVED")))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    @Transactional(
            transactionManager = "pubTransactionManager",
            propagation = Propagation.NOT_SUPPORTED)
    void lostFound_concurrentApprovals_allowOnlyOneHandoverRecipient() throws Exception {
        var item = item();
        var first = lostFound.claim(clubId, alice, item.itemId(), evidence());
        var second = lostFound.claim(clubId, bob, item.itemId(), evidence());
        CountDownLatch start = new CountDownLatch(1);

        try (var executor = Executors.newFixedThreadPool(2)) {
            Callable<String> firstApproval =
                    () -> approveAfter(start, item.itemId(), first.claimId());
            Callable<String> secondApproval =
                    () -> approveAfter(start, item.itemId(), second.claimId());
            var one = executor.submit(firstApproval);
            var two = executor.submit(secondApproval);

            start.countDown();

            assertThat(List.of(one.get(15, TimeUnit.SECONDS), two.get(15, TimeUnit.SECONDS)))
                    .containsExactlyInAnyOrder("APPROVED", "CONFLICT");
        }

        assertThat(claims.findByItemIdAndStatusCode(item.itemId(), "APPROVED")).hasSize(1);
    }

    private String approveAfter(CountDownLatch start, Long itemId, Long claimId) throws Exception {
        start.await(5, TimeUnit.SECONDS);

        try {
            lostFound.review(clubId, owner, itemId, claimId, review("APPROVED"));

            return "APPROVED";
        } catch (SemoException.ConflictException expected) {
            return "CONFLICT";
        }
    }

    private DocumentDtos.DraftRequest draft() {
        return new DocumentDtos.DraftRequest("운영 규정", "모임 운영 본문", null, null);
    }

    private DocumentDtos.Detail publishDraft(String title, String content, String url) {
        var draft =
                documents.create(
                        clubId, owner, new DocumentDtos.DraftRequest(title, content, url, null));

        return documents.publish(
                clubId,
                owner,
                draft.documentId(),
                new DocumentDtos.ActionRequest(draft.revision()));
    }

    private LostFoundDtos.Item item() {
        return lostFound.create(
                clubId,
                owner,
                new LostFoundDtos.CreateItem("검은 우산", "투명 손잡이의 우산", "체육관 입구", LocalDate.now()));
    }

    private LostFoundDtos.CreateClaim evidence() {
        return new LostFoundDtos.CreateClaim("secret-evidence", "private-contact");
    }

    private LostFoundDtos.ReviewClaim review(String status) {
        return new LostFoundDtos.ReviewClaim(status, "확인 사유");
    }

    private Long anotherClub() {
        return clubs.saveAndFlush(
                        Club.builder()
                                .name("다른 모임")
                                .visibilityStatus("PUBLIC")
                                .membershipPolicy("OPEN")
                                .regionScope("NATIONWIDE")
                                .regionLabel("전국")
                                .active(true)
                                .build())
                .getClubId();
    }

    private void member(String key, String role) {
        ProfileUser user =
                users.findByUserKey(key)
                        .orElseGet(
                                () ->
                                        users.saveAndFlush(
                                                ProfileUser.builder()
                                                        .userKey(key)
                                                        .displayName(key)
                                                        .build()));
        ClubMember member =
                members.saveAndFlush(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(user.getProfileId())
                                .roleCode(role)
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        profiles.saveAndFlush(
                ClubProfile.builder()
                        .clubMemberId(member.getClubMemberId())
                        .displayName(key)
                        .build());
    }

    private void enable(String key) {
        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubId(clubId)
                        .featureKey(key)
                        .enabled(true)
                        .sortOrder(0)
                        .build());
    }

    private void disable(String key) {
        activations.delete(activations.findByClubIdAndFeatureKey(clubId, key).orElseThrow());
        activations.flush();
    }

    private void grant(String key, ClubCapability capability) {
        ClubMember member =
                members.findByClubIdAndProfileId(
                                clubId, users.findByUserKey(key).orElseThrow().getProfileId())
                        .orElseThrow();
        ClubPosition position =
                positions.saveAndFlush(
                        ClubPosition.builder()
                                .clubId(clubId)
                                .positionCode(UUID.randomUUID().toString())
                                .displayName("전용 운영자")
                                .active(true)
                                .build());

        grants.saveAndFlush(
                ClubPositionPermission.builder()
                        .clubPositionId(position.getClubPositionId())
                        .permissionKey(capability.permissionKey())
                        .build());
        assignments.saveAndFlush(
                ClubMemberPosition.builder()
                        .clubMemberId(member.getClubMemberId())
                        .clubPositionId(position.getClubPositionId())
                        .build());
    }
}
