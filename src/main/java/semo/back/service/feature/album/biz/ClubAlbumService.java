package semo.back.service.feature.album.biz;

import java.util.*;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.common.util.ImageFileUrlResolver;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.activity.biz.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.album.vo.AlbumDtos.*;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubAlbumService {
    private final ActivityAlbumRepository albums;
    private final AlbumPhotoRepository photos;
    private final AlbumAuditRepository audits;
    private final ClubNoticeRepository notices;
    private final ResourceAttachmentRepository attachments;
    private final ClubProfileRepository profiles;
    private final semo.back.service.feature.notification.biz.ClubNotificationPublisher
            notifications;
    private final ClubRepository clubs;
    private final ClubAccessResolver accessResolver;
    private final AlbumAccessPolicy policy;
    private final ImageFileUrlResolver images;

    public ClubAccess access(Long clubId, String key, boolean admin) {
        var a = accessResolver.requireActiveMember(clubId, key);

        policy.enabled(clubId);

        if (admin && !policy.operate(a)) {
            throw forbidden();
        }

        return a;
    }

    private ClubAccess locked(Long clubId, String key, boolean admin) {
        var a = access(clubId, key, admin);

        clubs.findForUpdate(clubId).orElseThrow(() -> AlbumAccessPolicy.missing(clubId));

        return a;
    }

    private void manage(ClubAccess a) {
        if (!policy.manage(a)) {
            throw forbidden();
        }
    }

    private ActivityAlbum album(ClubAccess a, Long id, boolean admin) {
        var album = policy.album(a.club().getClubId(), id);

        if (!admin && !"PUBLISHED".equals(album.getStatusCode())) {
            throw AlbumAccessPolicy.missing(id);
        }

        return album;
    }

    public Photo photoDetail(Long clubId, String key, Long albumId, Long photoId, boolean admin) {
        var a = access(clubId, key, admin);
        var album = album(a, albumId, admin);
        var p = policy.photo(clubId, photoId);

        if (!p.getAlbumId().equals(albumId) || !policy.visible(a, album, p, admin)) {
            throw AlbumAccessPolicy.missing(photoId);
        }

        return dto(a, p, admin);
    }

    public Home list(
            Long clubId, String key, boolean admin, String search, int page, Long sourceNoticeId) {
        var a = access(clubId, key, admin);
        var result = albums.search(clubId, admin, search(search), sourceNoticeId, page(page));

        return new Home(
                new Page<>(
                        result.stream()
                                .map(
                                        x ->
                                                new Summary(
                                                        x.getAlbumId(),
                                                        x.getTitle(),
                                                        x.getDescription(),
                                                        x.getActivityDate(),
                                                        x.getStatusCode(),
                                                        cover(a, x, admin)))
                                .toList(),
                        page,
                        result.hasNext()),
                admin && policy.manage(a));
    }

    public Detail detail(Long clubId, String key, Long id, boolean admin, String scope, int page) {
        var a = access(clubId, key, admin);
        var album = album(a, id, admin);

        if (!Set.of("ALL", "MINE", "REVIEW", "REQUESTS").contains(scope)
                || !admin && Set.of("REVIEW", "REQUESTS").contains(scope)) {
            throw invalid("사진 필터를 확인해주세요.");
        }

        var result =
                photos.search(
                        clubId, id, a.clubProfile().getClubProfileId(), admin, scope, page(page));
        var items =
                result.stream()
                        .filter(p -> policy.visible(a, album, p, admin))
                        .map(p -> dto(a, p, admin))
                        .toList();

        return new Detail(
                id,
                album.getTitle(),
                album.getDescription(),
                album.getActivityDate(),
                album.getStatusCode(),
                album.getRevision(),
                album.getSourceNoticeId() != null
                                && notices.findByNoticeIdAndClubIdAndDeletedFalse(
                                                album.getSourceNoticeId(), clubId)
                                        .filter(policy::sourceVisible)
                                        .isPresent()
                        ? album.getSourceNoticeId()
                        : null,
                album.getSourceNoticeId() == null
                        ? null
                        : notices.findByNoticeIdAndClubIdAndDeletedFalse(
                                        album.getSourceNoticeId(), clubId)
                                .map(policy::sourceHref)
                                .orElse(null),
                cover(a, album, admin),
                new Page<>(items, page, result.hasNext()),
                admin && policy.manage(a));
    }

    private Photo cover(ClubAccess a, ActivityAlbum album, boolean admin) {
        if (album.getCoverPhotoId() == null) {
            return null;
        }

        var p =
                photos.findByPhotoIdAndClubId(album.getCoverPhotoId(), album.getClubId())
                        .orElse(null);

        return p != null
                        && "APPROVED".equals(p.getStatusCode())
                        && !p.isDeletionRequested()
                        && policy.visible(a, album, p, admin)
                ? dto(a, p, admin)
                : null;
    }

    private Photo dto(ClubAccess a, AlbumPhoto p, boolean admin) {
        var files =
                attachments
                        .findByClubIdAndResourceTypeAndResourceIdAndDeletedFalseOrderByResourceAttachmentIdAsc(
                                p.getClubId(), "ALBUM_PHOTO", p.getPhotoId());
        boolean mine = policy.owner(a, p);

        return new Photo(
                p.getPhotoId(),
                p.getRevision(),
                p.getCaption(),
                p.getOwnerName(),
                p.getStatusCode(),
                mine,
                p.isDeletionRequested(),
                mine || admin ? p.getReviewReason() : "",
                files.isEmpty() ? null : files.getFirst().getResourceAttachmentId(),
                p.getSourceNoticeId() == null
                        ? null
                        : images.resolveImageUrl(p.getSourceFileName()),
                p.getSourceNoticeId());
    }

    /** 기존 공지·일정 사진을 원본 기준으로 탐색하며 연결된 공지를 한 번만 반환한다. */
    public Page<Source> sources(
            Long clubId, String key, String query, int page, boolean includeWithoutPhoto) {
        return sources(clubId, key, query, page, includeWithoutPhoto, false);
    }

    public Page<Source> sources(
            Long clubId,
            String key,
            String query,
            int page,
            boolean includeWithoutPhoto,
            boolean admin) {
        var a = access(clubId, key, admin);
        var rows = notices.findAlbumSources(clubId, search(query), includeWithoutPhoto, page(page));
        var items =
                rows.stream()
                        .filter(policy::sourceVisible)
                        .map(
                                n ->
                                        new Source(
                                                n.getNoticeId(),
                                                n.getTitle(),
                                                n.getScheduleAt() == null
                                                        ? null
                                                        : n.getScheduleAt().toLocalDate(),
                                                images.resolveImageUrl(n.getImageFileName()),
                                                policy.sourceHref(n),
                                                Objects.equals(
                                                                n.getAuthorClubProfileId(),
                                                                a.clubProfile().getClubProfileId())
                                                        || admin && policy.manage(a)))
                        .toList();

        return new Page<>(items, page, rows.hasNext());
    }

    /** 앨범 소개와 행사일을 보존하고 공개 여부를 별도 관리한다. */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "활동 앨범")
    public Saved save(Long clubId, String key, Long id, Input in) {
        var a = locked(clubId, key, true);

        manage(a);

        uuid(in.requestKey());

        if (id == null) {
            var old = albums.findByClubIdAndRequestKey(clubId, in.requestKey());

            if (old.isPresent()) {
                return new Saved(old.get().getAlbumId(), null);
            }
        }

        if (in.activityDate() != null
                && (in.activityDate().getYear() < 1000 || in.activityDate().getYear() > 9999)) {
            throw invalid("활동일을 확인해주세요.");
        }

        if (in.sourceNoticeId() != null) {
            source(clubId, in.sourceNoticeId());
        }

        var x =
                id == null
                        ? ActivityAlbum.builder()
                                .clubId(clubId)
                                .requestKey(in.requestKey())
                                .revision(0L)
                                .statusCode("DRAFT")
                                .build()
                        : album(a, id, true);

        if (id != null) {
            revision(x.getRevision(), in.revision());
        }

        x.setTitle(text(in.title(), 160, true));
        x.setDescription(text(in.description(), 5000, false));
        x.setActivityDate(in.activityDate());
        x.setSourceNoticeId(in.sourceNoticeId());
        x.setRevision(x.getRevision() + 1);
        albums.save(x);
        audit(a, x, null, "ALBUM_SAVED", "앨범 소개 저장");

        return new Saved(x.getAlbumId(), null);
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "활동 앨범")
    public Saved albumAction(Long clubId, String key, Long id, String action, Command in) {
        var a = locked(clubId, key, true);

        manage(a);

        var x = album(a, id, true);

        revision(x.getRevision(), in.revision());

        x.setStatusCode(
                switch (action) {
                    case "publish" -> "PUBLISHED";
                    case "hide" -> "HIDDEN";
                    default -> throw invalid("지원하지 않는 앨범 작업입니다.");
                });
        x.setRevision(x.getRevision() + 1);
        audit(a, x, null, action.toUpperCase(Locale.ROOT), "앨범 공개 상태 변경");

        return new Saved(id, null);
    }

    /** 새 사진은 비공개로 시작한다. 기존 사진 연결은 원본 공개 범위를 유지하고 파일을 복제하지 않는다. */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    public Saved addPhoto(Long clubId, String key, Long id, boolean admin, PhotoInput in) {
        var a = locked(clubId, key, admin);

        if (admin) {
            manage(a);
        }

        var x = album(a, id, admin);

        uuid(in.requestKey());
        if (!"PUBLISHED".equals(x.getStatusCode())) {
            throw invalid("공개된 앨범에 사진을 추가해주세요.");
        }

        var previous = photos.findByClubIdAndRequestKey(clubId, in.requestKey());

        if (previous.isPresent()) {
            var p = previous.get();

            if (!Objects.equals(p.getCreatedByProfileId(), a.clubProfile().getClubProfileId())
                    || !p.getAlbumId().equals(id)) {
                throw forbidden();
            }

            return new Saved(id, p.getPhotoId());
        }

        ClubNotice source = null;

        if (in.sourceNoticeId() != null) {
            source = source(clubId, in.sourceNoticeId());

            if (source.getImageFileName() == null || source.getImageFileName().isBlank()) {
                throw invalid("원본에 사진이 없습니다.");
            }
            if (!Objects.equals(source.getAuthorClubProfileId(), a.clubProfile().getClubProfileId())
                    && !(admin && policy.manage(a))) {
                throw forbidden();
            }
            if (photos.existsByAlbumIdAndSourceNoticeIdAndSourceFileNameAndStatusCodeNot(
                    id, in.sourceNoticeId(), source.getImageFileName(), "REMOVED")) {
                throw invalid("이미 연결된 사진입니다.");
            }
        }

        var p =
                photos.save(
                        AlbumPhoto.builder()
                                .clubId(clubId)
                                .albumId(id)
                                .createdByProfileId(a.clubProfile().getClubProfileId())
                                .ownerProfileId(
                                        source == null
                                                ? a.clubProfile().getClubProfileId()
                                                : source.getAuthorClubProfileId())
                                .ownerName(
                                        source == null
                                                ? a.clubProfile().getDisplayName()
                                                : profiles.findById(source.getAuthorClubProfileId())
                                                        .map(ClubProfile::getDisplayName)
                                                        .orElse("이전 회원"))
                                .requestKey(in.requestKey())
                                .caption(text(in.caption(), 1000, false))
                                .statusCode(source == null ? "PRIVATE" : "APPROVED")
                                .sourceNoticeId(in.sourceNoticeId())
                                .sourceFileName(source == null ? null : source.getImageFileName())
                                .reviewReason("")
                                .revision(0L)
                                .build());

        if (source != null) {
            audit(a, x, p, "SOURCE_LINKED", "공지·일정 사진 연결");
        }

        return new Saved(id, p.getPhotoId());
    }

    /** 사진 공개·검토·삭제 요청을 직렬화한다. 공개 철회와 삭제 요청은 대표 사진에서도 즉시 숨긴다. */
    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = org.springframework.transaction.annotation.Isolation.READ_COMMITTED)
    @RecordClubActivity(subject = "활동 앨범")
    public Saved photoAction(
            Long clubId,
            String key,
            Long albumId,
            Long photoId,
            boolean admin,
            String action,
            Command in) {
        var a = locked(clubId, key, admin);

        if (admin) {
            manage(a);
        }

        var x = album(a, albumId, admin);
        var p = photos.lock(clubId, photoId).orElseThrow(() -> AlbumAccessPolicy.missing(photoId));

        if (!p.getAlbumId().equals(albumId) || !policy.visible(a, x, p, admin)) {
            throw AlbumAccessPolicy.missing(photoId);
        }
        revision(p.getRevision(), in.revision());

        boolean owner = policy.owner(a, p);

        switch (action) {
            case "submit", "private", "remove" -> {
                if (!owner) {
                    throw forbidden();
                }
                if (p.getSourceNoticeId() != null && !"remove".equals(action)) {
                    throw invalid("원본 사진의 공개 범위는 원본에서 변경해주세요.");
                }

                if ("submit".equals(action)) {
                    if (!Set.of("PRIVATE", "REJECTED").contains(p.getStatusCode())) {
                        throw invalid("공개 검토를 요청할 수 없는 상태입니다.");
                    }
                    if (attachments.countByClubIdAndResourceTypeAndResourceIdAndDeletedFalse(
                                    clubId, "ALBUM_PHOTO", photoId)
                            != 1) {
                        throw invalid("사진을 먼저 업로드해주세요.");
                    }
                }

                p.setStatusCode(
                        "submit".equals(action)
                                ? "PENDING"
                                : "private".equals(action) ? "PRIVATE" : "REMOVED");
                p.setDeletionRequested(false);
                p.setReviewReason("");
            }
            case "request-delete" -> {
                if (!"APPROVED".equals(p.getStatusCode()) || p.isDeletionRequested()) {
                    throw invalid("이미 처리 중이거나 공개되지 않은 사진입니다.");
                }

                p.setDeletionRequested(true);
                p.setReviewReason(text(in.reason(), 1000, true));
            }
            case "approve", "reject", "delete-accept", "delete-reject", "cover" -> {
                if (!admin) {
                    throw forbidden();
                }

                manage(a);

                if ("cover".equals(action)) {
                    if (!"APPROVED".equals(p.getStatusCode()) || p.isDeletionRequested()) {
                        throw invalid("검토가 끝난 회원 공개 사진만 대표 사진으로 선택할 수 있습니다.");
                    }

                    x.setCoverPhotoId(photoId);
                    x.setRevision(x.getRevision() + 1);
                } else if (action.startsWith("delete-")) {
                    if (!p.isDeletionRequested()) {
                        throw invalid("삭제 요청이 없습니다.");
                    }

                    p.setReviewReason(text(in.reason(), 1000, true));
                    p.setDeletionRequested(false);

                    if ("delete-accept".equals(action)) {
                        p.setStatusCode("REMOVED");
                    }
                } else {
                    if (!"PENDING".equals(p.getStatusCode())) {
                        throw invalid("공개 검토 중인 사진만 처리할 수 있습니다.");
                    }

                    p.setStatusCode("approve".equals(action) ? "APPROVED" : "REJECTED");
                    p.setReviewReason(text(in.reason(), 1000, "reject".equals(action)));
                }
            }
            default -> throw invalid("지원하지 않는 사진 작업입니다.");
        }

        p.setRevision(p.getRevision() + 1);

        if (!"APPROVED".equals(p.getStatusCode()) || p.isDeletionRequested()) {
            if (Objects.equals(x.getCoverPhotoId(), photoId)) {
                x.setCoverPhotoId(null);
                x.setRevision(x.getRevision() + 1);
            }
        }

        audit(
                a,
                x,
                p,
                action.toUpperCase(Locale.ROOT),
                "사진 #"
                        + photoId
                        + " · "
                        + p.getStatusCode()
                        + (p.getReviewReason().isBlank() ? "" : " · " + p.getReviewReason()));

        if (Set.of("approve", "reject", "request-delete", "delete-accept", "delete-reject")
                .contains(action)) {
            notifications.notifyClubProfile(
                    p.getOwnerProfileId(),
                    new semo.back.service.feature.notification.biz.ClubNotificationPublisher
                            .NotificationCommand(
                            clubId,
                            "ALBUM_REVIEW",
                            "활동 앨범 사진 안내",
                            "내 사진의 공개·삭제 검토 상태가 변경되었습니다.",
                            "ALBUM",
                            albumId,
                            "/clubs/" + clubId + "/more/albums/" + albumId,
                            "album-photo:" + photoId + ":" + p.getRevision()));
        }

        return new Saved(albumId, photoId);
    }

    public Page<Audit> history(Long clubId, String key, Long albumId, int page) {
        var a = access(clubId, key, true);

        album(a, albumId, true);

        var rows = audits.findByClubIdAndAlbumIdOrderByAuditIdDesc(clubId, albumId, page(page));

        return new Page<>(
                rows.stream()
                        .map(
                                e ->
                                        new Audit(
                                                e.getAuditId(),
                                                e.getActorName(),
                                                e.getActionCode(),
                                                e.getDetail(),
                                                String.valueOf(e.getCreateDate())))
                        .toList(),
                page,
                rows.hasNext());
    }

    private void audit(ClubAccess a, ActivityAlbum x, AlbumPhoto p, String action, String detail) {
        audits.save(
                AlbumAudit.builder()
                        .clubId(x.getClubId())
                        .albumId(x.getAlbumId())
                        .photoId(p == null ? null : p.getPhotoId())
                        .actorProfileId(a.clubProfile().getClubProfileId())
                        .actorName(a.clubProfile().getDisplayName())
                        .actionCode(action)
                        .detail(detail.length() > 1000 ? detail.substring(0, 1000) : detail)
                        .build());

        ClubActivityContextHolder.setSource("ALBUM", x.getAlbumId(), null);
        ClubActivityContextHolder.setSuccessDetail(x.getTitle() + " · 앨범 기록 처리");
    }

    private ClubNotice source(Long clubId, Long id) {
        var n =
                notices.findByNoticeIdAndClubIdAndDeletedFalse(id, clubId)
                        .orElseThrow(() -> AlbumAccessPolicy.missing(id));

        if (!policy.sourceVisible(n)) {
            throw AlbumAccessPolicy.missing(id);
        }

        return n;
    }

    private String text(String s, int max, boolean required) {
        s = s == null ? "" : s.trim();

        if (s.length() > max || required && s.isEmpty()) {
            throw invalid("필수 내용과 입력 길이를 확인해주세요.");
        }

        return s;
    }

    private String search(String s) {
        s = text(s, 100, false);

        return s.isEmpty()
                ? ""
                : "%"
                        + s.toLowerCase(Locale.ROOT)
                                .replace("!", "!!")
                                .replace("%", "!%")
                                .replace("_", "!_")
                        + "%";
    }

    private PageRequest page(int p) {
        if (p < 0 || p > 10000) {
            throw invalid("페이지를 확인해주세요.");
        }

        return PageRequest.of(p, 24);
    }

    private void uuid(String s) {
        try {
            if (!UUID.fromString(s).toString().equals(s)) {
                throw new IllegalArgumentException();
            }
        } catch (IllegalArgumentException | NullPointerException e) {
            throw invalid("요청 식별자를 확인해주세요.");
        }
    }

    private void revision(Long actual, Long expected) {
        if (!Objects.equals(actual, expected)) {
            throw new SemoException.ConflictException("다른 변경이 반영되었습니다. 최신 내용을 확인해주세요.");
        }
    }

    private SemoException.ValidationException invalid(String m) {
        return new SemoException.ValidationException(m);
    }

    private SemoException.ForbiddenException forbidden() {
        return new SemoException.ForbiddenException("활동 앨범의 해당 작업 권한이 없습니다.");
    }
}
