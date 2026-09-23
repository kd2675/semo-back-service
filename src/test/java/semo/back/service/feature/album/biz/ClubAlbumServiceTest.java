package semo.back.service.feature.album.biz;

import java.time.*;
import java.util.*;

import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.album.vo.AlbumDtos.*;
import semo.back.service.feature.attachment.biz.ResourceAttachmentService;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.publiccontent.biz.ClubPublicContentService;

import static org.assertj.core.api.Assertions.*;

import static semo.back.service.support.TestCatalogSeeder.seedFeatureCatalogs;

@SpringBootTest(
        properties = {
            "database.datasource.pub.master.url=jdbc:h2:mem:albums_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "database.datasource.pub.slave1.url=jdbc:h2:mem:albums_test;MODE=MySQL;DB_CLOSE_DELAY=-1;DATABASE_TO_UPPER=false",
            "logging.level.org.hibernate.SQL=WARN",
            "spring.jpa.show-sql=false"
        })
@ActiveProfiles("test")
@Transactional("pubTransactionManager")
@DirtiesContext(classMode = DirtiesContext.ClassMode.AFTER_CLASS)
class ClubAlbumServiceTest {
    @Autowired ClubAlbumService service;
    @Autowired ActivityAlbumRepository albums;
    @Autowired AlbumPhotoRepository photos;
    @Autowired ClubRepository clubs;
    @Autowired ProfileUserRepository users;
    @Autowired ClubMemberRepository members;
    @Autowired ClubProfileRepository profiles;
    @Autowired ClubFeatureRepository activations;
    @Autowired FeatureCatalogRepository catalog;
    @Autowired ClubAccessResolver access;
    @Autowired ClubPublicContentService feed;
    @Autowired ResourceAttachmentRepository attachments;
    @Autowired ResourceAttachmentService files;
    @Autowired ClubNoticeRepository notices;
    String owner, alice, bob;
    Long clubId;

    String uuid() {
        return UUID.randomUUID().toString();
    }

    Long profile(String key) {
        return access.requireActiveMember(clubId, key).clubProfile().getClubProfileId();
    }

    @BeforeEach
    void setup() {
        seedFeatureCatalogs(catalog);

        String s = uuid();

        owner = "owner" + s;
        alice = "alice" + s;
        bob = "bob" + s;
        clubId =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name("활동 앨범 테스트")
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

        for (String k : List.of("ACTIVITY_ALBUM", "NOTICE")) {
            activations.saveAndFlush(
                    ClubFeature.builder()
                            .clubId(clubId)
                            .featureKey(k)
                            .enabled(true)
                            .sortOrder(1)
                            .build());
        }
    }

    void member(String key, String role) {
        var u = users.saveAndFlush(ProfileUser.builder().userKey(key).displayName(key).build());
        var m =
                members.saveAndFlush(
                        ClubMember.builder()
                                .clubId(clubId)
                                .profileId(u.getProfileId())
                                .roleCode(role)
                                .membershipStatus("ACTIVE")
                                .joinedAt(LocalDateTime.now())
                                .build());

        profiles.saveAndFlush(
                ClubProfile.builder().clubMemberId(m.getClubMemberId()).displayName(key).build());
    }

    Long create() {
        return service.save(
                        clubId,
                        owner,
                        null,
                        new Input(uuid(), null, "가을 정기 모임", "활동 사진", LocalDate.now(), null))
                .albumId();
    }

    Long publish() {
        Long id = create();

        service.albumAction(clubId, owner, id, "publish", new Command(1L, ""));

        return id;
    }

    Long photo(Long album) {
        return service.addPhoto(
                        clubId, alice, album, false, new PhotoInput(uuid(), "우리 모임의 사진", null))
                .photoId();
    }

    Long file(Long photo) {
        return attachments
                .saveAndFlush(
                        ResourceAttachment.builder()
                                .clubId(clubId)
                                .resourceType("ALBUM_PHOTO")
                                .resourceId(photo)
                                .uploaderClubProfileId(profile(alice))
                                .fileName("semo/attachments/album-photo/" + photo + "/test.jpg")
                                .originalFileName("test.jpg")
                                .contentType("image/jpeg")
                                .sizeBytes(10L)
                                .visibilityScope("ALBUM_POLICY")
                                .deleted(false)
                                .build())
                .getResourceAttachmentId();
    }

    void action(Long album, Long photo, String key, boolean admin, String action) {
        service.photoAction(
                clubId,
                key,
                album,
                photo,
                admin,
                action,
                new Command(photos.findById(photo).orElseThrow().getRevision(), "처리 사유"));
    }

    Long approved(Long album) {
        Long p = photo(album);

        file(p);
        action(album, p, alice, false, "submit");
        action(album, p, owner, true, "approve");

        return p;
    }

    @Test
    void draft_memberCannotSee() {
        Long id = create();

        assertThatThrownBy(() -> service.detail(clubId, alice, id, false, "ALL", 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void published_appearsInBoard() {
        publish();

        assertThat(feed.board(clubId, alice, "ACTIVITY_ALBUM", "", 0).items()).hasSize(1);
    }

    @Test
    void private_adminCannotRead() {
        Long a = publish();
        Long p = photo(a);

        file(p);

        assertThat(service.detail(clubId, owner, a, true, "ALL", 0).photos().items()).isEmpty();
    }

    @Test
    void private_adminDownloadDenied() {
        Long a = publish();
        Long f = file(photo(a));

        assertThatThrownBy(() -> files.prepareAttachmentDownload(clubId, f, owner))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void private_ownerCanRead() {
        Long a = publish();
        Long f = file(photo(a));

        assertThat(files.prepareAttachmentDownload(clubId, f, alice).contentType())
                .isEqualTo("image/jpeg");
    }

    @Test
    void pending_otherMemberCannotRead() {
        Long a = publish();
        Long p = photo(a);

        file(p);
        action(a, p, alice, false, "submit");

        assertThat(service.detail(clubId, bob, a, false, "ALL", 0).photos().items()).isEmpty();
    }

    @Test
    void pending_adminCanReview() {
        Long a = publish();
        Long p = photo(a);

        file(p);
        action(a, p, alice, false, "submit");

        assertThat(service.detail(clubId, owner, a, true, "REVIEW", 0).photos().items()).hasSize(1);
    }

    @Test
    void member_cannotApproveThroughUserRoute() {
        Long a = publish();
        Long p = photo(a);

        file(p);
        action(a, p, alice, false, "submit");

        assertThatThrownBy(() -> action(a, p, owner, false, "approve"))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void approved_memberCanRead() {
        Long a = publish();

        approved(a);

        assertThat(service.detail(clubId, bob, a, false, "ALL", 0).photos().items()).hasSize(1);
    }

    @Test
    void privateChange_clearsCover() {
        Long a = publish();
        Long p = approved(a);

        action(a, p, owner, true, "cover");
        action(a, p, alice, false, "private");

        assertThat(service.detail(clubId, bob, a, false, "ALL", 0).cover()).isNull();
    }

    @Test
    void privateChange_revokesDownload() {
        Long a = publish();
        Long p = approved(a);
        Long f =
                attachments
                        .findByClubIdAndResourceTypeAndResourceIdAndDeletedFalseOrderByResourceAttachmentIdAsc(
                                clubId, "ALBUM_PHOTO", p)
                        .getFirst()
                        .getResourceAttachmentId();

        action(a, p, alice, false, "private");

        assertThatThrownBy(() -> files.prepareAttachmentDownload(clubId, f, bob))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void deleteRequest_quarantinesPhoto() {
        Long a = publish();
        Long p = approved(a);

        action(a, p, bob, false, "request-delete");

        assertThat(service.detail(clubId, bob, a, false, "ALL", 0).photos().items()).isEmpty();
    }

    @Test
    void deleteReject_restoresVisibility() {
        Long a = publish();
        Long p = approved(a);

        action(a, p, bob, false, "request-delete");
        action(a, p, owner, true, "delete-reject");

        assertThat(service.detail(clubId, bob, a, false, "ALL", 0).photos().items()).hasSize(1);
    }

    @Test
    void deleteAccept_preservesAudit() {
        Long a = publish();
        Long p = approved(a);

        action(a, p, bob, false, "request-delete");
        action(a, p, owner, true, "delete-accept");

        assertThat(service.history(clubId, owner, a, 0).items())
                .extracting(Audit::action)
                .contains("DELETE-ACCEPT");
    }

    @Test
    void staleRevision_cannotOverwrite() {
        Long a = publish();

        assertThatThrownBy(() -> service.albumAction(clubId, owner, a, "hide", new Command(0L, "")))
                .isInstanceOf(SemoException.ConflictException.class);
    }

    @Test
    void hidden_removedFromBoard() {
        Long a = publish();

        service.albumAction(clubId, owner, a, "hide", new Command(2L, ""));

        assertThat(feed.board(clubId, alice, "ACTIVITY_ALBUM", "", 0).items()).isEmpty();
    }

    @Test
    void imageRequired_beforeSubmit() {
        Long a = publish();
        Long p = photo(a);

        assertThatThrownBy(() -> action(a, p, alice, false, "submit"))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void genericDelete_cannotBypassAlbumWorkflow() {
        Long a = publish();
        Long f = file(photo(a));

        assertThatThrownBy(() -> files.deleteAttachment(clubId, f, alice))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void repeatedPhotoRequest_returnsSamePhoto() {
        Long a = publish();
        var input = new PhotoInput(uuid(), "중복 방지", null);
        Long id = service.addPhoto(clubId, alice, a, false, input).photoId();

        assertThat(service.addPhoto(clubId, alice, a, false, input).photoId()).isEqualTo(id);
    }

    @Test
    void featureOff_blocksPhotoAndFileRead() {
        Long a = publish();
        Long p = approved(a);
        Long f =
                attachments
                        .findByClubIdAndResourceTypeAndResourceIdAndDeletedFalseOrderByResourceAttachmentIdAsc(
                                clubId, "ALBUM_PHOTO", p)
                        .getFirst()
                        .getResourceAttachmentId();
        var activation =
                activations.findByClubId(clubId).stream()
                        .filter(x -> x.getFeatureKey().equals("ACTIVITY_ALBUM"))
                        .findFirst()
                        .orElseThrow();

        activations.saveAndFlush(
                ClubFeature.builder()
                        .clubFeatureId(activation.getClubFeatureId())
                        .clubId(clubId)
                        .featureKey("ACTIVITY_ALBUM")
                        .enabled(false)
                        .sortOrder(1)
                        .build());

        assertThatThrownBy(() -> files.prepareAttachmentDownload(clubId, f, bob))
                .isInstanceOf(RuntimeException.class);
    }

    @Test
    void sources_areSingleOriginalRows() {
        notice();

        assertThat(service.sources(clubId, bob, "", 0, false).items()).hasSize(1);
    }

    Long notice() {
        return notices.saveAndFlush(
                        ClubNotice.builder()
                                .clubId(clubId)
                                .authorClubProfileId(profile(alice))
                                .title("공지와 일정 사진")
                                .content("설명")
                                .imageFileName("semo/notice/test.jpg")
                                .sharedToBoard(true)
                                .sharedToCalendar(true)
                                .publishedAt(LocalDateTime.now())
                                .deleted(false)
                                .build())
                .getNoticeId();
    }

    @Test
    void source_cannotBeImportedByUnrelatedMember() {
        Long a = publish();
        Long n = notice();

        assertThatThrownBy(
                        () ->
                                service.addPhoto(
                                        clubId, bob, a, false, new PhotoInput(uuid(), "", n)))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void sourceDelete_removesLinkedPhoto() {
        Long a = publish();
        Long n = notice();

        service.addPhoto(clubId, alice, a, false, new PhotoInput(uuid(), "", n));
        notices.deleteById(n);
        notices.flush();

        assertThat(service.detail(clubId, bob, a, false, "ALL", 0).photos().items()).isEmpty();
    }

    @Test
    void anotherClub_cannotReadAlbum() {
        Long a = publish();
        Long other =
                clubs.saveAndFlush(
                                Club.builder()
                                        .name("다른 모임")
                                        .regionScope("NATIONWIDE")
                                        .regionLabel("전국")
                                        .visibilityStatus("PUBLIC")
                                        .membershipPolicy("OPEN")
                                        .active(true)
                                        .build())
                        .getClubId();

        assertThatThrownBy(() -> service.detail(other, alice, a, false, "ALL", 0))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void administratorImport_preservesOriginalAuthor() {
        Long a = publish();
        Long n = notice();

        service.addPhoto(clubId, owner, a, true, new PhotoInput(uuid(), "", n));

        assertThat(service.detail(clubId, alice, a, false, "MINE", 0).photos().items()).hasSize(1);
    }

    @Test
    void privatePhoto_cannotBeApprovedByOperator() {
        Long a = publish();
        Long p = photo(a);

        file(p);

        assertThatThrownBy(() -> action(a, p, owner, true, "approve"))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    void hiddenAlbum_blocksExistingDownload() {
        Long a = publish();
        Long p = approved(a);
        Long f =
                attachments
                        .findByClubIdAndResourceTypeAndResourceIdAndDeletedFalseOrderByResourceAttachmentIdAsc(
                                clubId, "ALBUM_PHOTO", p)
                        .getFirst()
                        .getResourceAttachmentId();

        service.albumAction(
                clubId,
                owner,
                a,
                "hide",
                new Command(albums.findById(a).orElseThrow().getRevision(), ""));

        assertThatThrownBy(() -> files.prepareAttachmentDownload(clubId, f, bob))
                .isInstanceOf(SemoException.ResourceNotFoundException.class);
    }

    @Test
    @Transactional(
            propagation = org.springframework.transaction.annotation.Propagation.NOT_SUPPORTED)
    void concurrentReviews_onlyOneRevisionWins() throws Exception {
        Long a = publish();
        Long p = photo(a);

        file(p);
        action(a, p, alice, false, "submit");

        var gate = new java.util.concurrent.CountDownLatch(1);
        var outcomes = new java.util.concurrent.CopyOnWriteArrayList<Boolean>();

        try (var pool = java.util.concurrent.Executors.newFixedThreadPool(2)) {
            var futures = new java.util.ArrayList<java.util.concurrent.Future<?>>();

            for (String action : List.of("approve", "reject")) {
                futures.add(
                        pool.submit(
                                () -> {
                                    try {
                                        gate.await();
                                        service.photoAction(
                                                clubId,
                                                owner,
                                                a,
                                                p,
                                                true,
                                                action,
                                                new Command(1L, "검토 사유"));
                                        outcomes.add(true);
                                    } catch (SemoException.ConflictException expected) {
                                        outcomes.add(false);
                                    } catch (InterruptedException interrupted) {
                                        Thread.currentThread().interrupt();

                                        throw new IllegalStateException(interrupted);
                                    }
                                }));
            }

            gate.countDown();

            for (var future : futures) {
                future.get(15, java.util.concurrent.TimeUnit.SECONDS);
            }
        }

        assertThat(outcomes).containsExactlyInAnyOrder(true, false);
    }

    @Test
    void sourceFilter_returnsOnlyLinkedPublishedAlbums() {
        Long n = notice();
        Long a =
                service.save(
                                clubId,
                                owner,
                                null,
                                new Input(uuid(), null, "연결 앨범", "설명", LocalDate.now(), n))
                        .albumId();

        service.albumAction(clubId, owner, a, "publish", new Command(1L, ""));
        publish();

        assertThat(service.list(clubId, bob, false, "", 0, n).albums().items())
                .extracting(Summary::albumId)
                .containsExactly(a);
    }
}
