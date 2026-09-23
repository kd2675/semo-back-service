package semo.back.service.feature.scrap.biz;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.ClubService;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.vo.CreateClubRequest;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;
import semo.back.service.feature.profile.biz.PersonalWithdrawalService;
import semo.back.service.feature.scrap.vo.ScrapContracts.*;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest
@ActiveProfiles("test")
@Transactional(transactionManager = "pubTransactionManager")
class ScrapServiceTest {
    @Autowired ScrapService service;
    @Autowired ClubService clubs;
    @Autowired ClubAccessResolver access;
    @Autowired ClubFeatureService features;
    @Autowired FeatureCatalogRepository catalog;
    @Autowired ProfileUserRepository profiles;
    @Autowired PersonalScrapRepository scraps;
    @Autowired PersonalScrapFolderRepository folders;
    @Autowired PersonalWithdrawalService withdrawal;

    @PersistenceContext(unitName = "pubEntityManager")
    EntityManager em;

    String user, other;
    Long clubId, noticeId;

    @BeforeEach
    void setup() {
        seedFeatureCatalogs(catalog);
        user = "scrap-" + UUID.randomUUID();
        other = "scrap-" + UUID.randomUUID();
        profiles.save(ProfileUser.builder().userKey(other).displayName("다른 계정").build());
        clubId =
                clubs.createClub(
                                user,
                                "작성자",
                                new CreateClubRequest(
                                        "원본 모임", "테스트", "OTHER", "PUBLIC", "OPEN", null))
                        .clubId();
        features.updateClubFeatures(
                clubId, user, new UpdateClubFeaturesRequest(List.of("NOTICE", "DOCUMENT_LIBRARY")));

        var notice =
                ClubNotice.builder()
                        .clubId(clubId)
                        .authorClubProfileId(
                                access.requireActiveMember(clubId, user)
                                        .clubProfile()
                                        .getClubProfileId())
                        .title("원본 제목")
                        .content("복사하지 않을 본문")
                        .publishedAt(LocalDateTime.now())
                        .sharedToBoard(true)
                        .build();

        em.persist(notice);
        em.flush();
        noticeId = notice.getNoticeId();
    }

    Create source(Long folder) {
        return new Create(
                UUID.randomUUID().toString(),
                "NOTICE",
                clubId,
                noticeId,
                folder,
                "위조 제목",
                "",
                "https://evil.example",
                "내 메모");
    }

    Create place(Long folder) {
        return new Create(
                UUID.randomUUID().toString(),
                "PLACE",
                null,
                null,
                folder,
                "연습 장소",
                "서울",
                "https://example.com/map",
                "지도 메모");
    }

    Folder folder(String owner) {
        return service.saveFolder(owner, null, new FolderInput("중요", null));
    }

    Edit edit(Item item, Long folder, String note) {
        return new Edit(item.revision(), folder, item.title(), item.address(), item.href(), note);
    }

    @Test
    void source_create_usesCanonicalRoute() {
        assertThat(service.create(user, source(null)).href())
                .isEqualTo("/clubs/" + clubId + "/board/" + noticeId);
    }

    @Test
    void source_create_doesNotCopyTitle() {
        var item = service.create(user, source(null));

        assertThat(scraps.findById(item.scrapId()).orElseThrow().getTitle()).isEmpty();
    }

    @Test
    void create_repeatedSource_keepsIdentity() {
        var a = service.create(user, source(null));

        assertThat(service.create(user, source(null)).scrapId()).isEqualTo(a.scrapId());
    }

    @Test
    void create_sameRequest_isIdempotent() {
        var request = place(null);
        var a = service.create(user, request);

        assertThat(service.create(user, request).scrapId()).isEqualTo(a.scrapId());
    }

    @Test
    void create_sameKeyDifferentContent_conflicts() {
        var a = place(null);

        service.create(user, a);

        assertThatThrownBy(
                        () ->
                                service.create(
                                        user,
                                        new Create(
                                                a.requestKey(),
                                                "PLACE",
                                                null,
                                                null,
                                                null,
                                                "다른 장소",
                                                "",
                                                "",
                                                "")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void list_otherOwner_hidesScraps() {
        service.create(user, source(null));

        assertThat(service.list(other, null, 0).items()).isEmpty();
    }

    @Test
    void edit_otherOwner_rejected() {
        var a = service.create(user, source(null));

        assertThatThrownBy(() -> service.edit(other, a.scrapId(), edit(a, null, "훔친 메모")))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void delete_otherOwner_rejected() {
        var a = service.create(user, source(null));

        assertThatThrownBy(() -> service.delete(other, a.scrapId(), a.revision()))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void create_otherOwnersFolder_rejected() {
        var f = folder(other);

        assertThatThrownBy(() -> service.create(user, place(f.folderId())))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void source_nonMember_rejected() {
        assertThatThrownBy(() -> service.create(other, source(null)))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void folder_rename_keepsContents() {
        var f = folder(user);

        service.create(user, source(f.folderId()));
        service.saveFolder(user, f.folderId(), new FolderInput("모임 공지", f.revision()));

        assertThat(service.list(user, f.folderId(), 0).items()).hasSize(1);
    }

    @Test
    void folder_duplicateName_conflicts() {
        folder(user);

        assertThatThrownBy(() -> folder(user)).isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void folder_delete_unfilesAndRevisesItems() {
        var f = folder(user);
        var a = service.create(user, source(f.folderId()));

        service.deleteFolder(user, f.folderId(), f.revision());
        em.clear();

        assertThat(service.list(user, 0L, 0).items().getFirst().revision())
                .isEqualTo(a.revision() + 1);
    }

    @Test
    void folder_delete_otherOwner_rejected() {
        var f = folder(user);

        assertThatThrownBy(() -> service.deleteFolder(other, f.folderId(), f.revision()))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void edit_staleRevision_rejected() {
        var a = service.create(user, source(null));

        service.edit(user, a.scrapId(), edit(a, null, "새 메모"));

        assertThatThrownBy(() -> service.edit(user, a.scrapId(), edit(a, null, "오래된 메모")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void source_disabled_masksTitleAndLink() {
        service.create(user, source(null));
        features.updateClubFeatures(clubId, user, new UpdateClubFeaturesRequest(List.of()));

        var a = service.list(user, null, 0).items().getFirst();

        assertThat(List.of(a.title(), a.note(), String.valueOf(a.href())))
                .containsExactly("원본을 볼 수 없는 기록", "내 메모", "null");
    }

    @Test
    void source_disabled_allowsMemoEdit() {
        var a = service.create(user, source(null));

        features.updateClubFeatures(clubId, user, new UpdateClubFeaturesRequest(List.of()));

        assertThat(service.edit(user, a.scrapId(), edit(a, null, "보관할 메모")).note())
                .isEqualTo("보관할 메모");
    }

    @Test
    void source_deleted_unavailable() {
        service.create(user, source(null));
        em.createNativeQuery("update club_notice set deleted=true where notice_id=:id")
                .setParameter("id", noticeId)
                .executeUpdate();
        em.clear();

        assertThat(service.list(user, null, 0).items().getFirst().available()).isFalse();
    }

    @Test
    void source_membershipLost_masksClubName() {
        service.create(user, source(null));
        em.createNativeQuery(
                        "update club_member set membership_status='WITHDRAWN' where club_id=:id")
                .setParameter("id", clubId)
                .executeUpdate();
        em.clear();

        assertThat(service.list(user, null, 0).items().getFirst().clubName()).isNull();
    }

    @Test
    void source_titleChanged_returnsCurrentTitle() {
        service.create(user, source(null));
        em.createNativeQuery("update club_notice set title='바뀐 제목' where notice_id=:id")
                .setParameter("id", noticeId)
                .executeUpdate();
        em.clear();

        assertThat(service.list(user, null, 0).items().getFirst().title()).isEqualTo("바뀐 제목");
    }

    @Test
    void place_withoutMembership_canSave() {
        assertThat(service.create(other, place(null)).available()).isTrue();
    }

    @Test
    void place_javascriptLink_rejected() {
        assertThatThrownBy(
                        () ->
                                service.create(
                                        other,
                                        new Create(
                                                UUID.randomUUID().toString(),
                                                "PLACE",
                                                null,
                                                null,
                                                null,
                                                "장소",
                                                "",
                                                "javascript:alert(1)",
                                                "")))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void place_urlCredentials_rejected() {
        assertThatThrownBy(
                        () ->
                                service.create(
                                        other,
                                        new Create(
                                                UUID.randomUUID().toString(),
                                                "PLACE",
                                                null,
                                                null,
                                                null,
                                                "장소",
                                                "",
                                                "https://user:password@example.com",
                                                "")))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void source_unknownKind_rejected() {
        assertThatThrownBy(
                        () ->
                                service.create(
                                        user,
                                        new Create(
                                                UUID.randomUUID().toString(),
                                                "PROFILE",
                                                clubId,
                                                noticeId,
                                                null,
                                                "",
                                                "",
                                                "",
                                                "")))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void page_twentyOneItems_hasNextPage() {
        for (int i = 0; i < 21; i++) {
            service.create(other, place(null));
        }

        assertThat(service.list(other, null, 1).items()).hasSize(1);
    }

    @Test
    void withdrawal_deletesPrivateData() {
        var id = profiles.findByUserKey(other).orElseThrow().getProfileId();

        service.create(other, place(folder(other).folderId()));
        withdrawal.withdraw(other, true);

        assertThat(scraps.countByProfileId(id) + folders.countByProfileId(id)).isZero();
    }
}
