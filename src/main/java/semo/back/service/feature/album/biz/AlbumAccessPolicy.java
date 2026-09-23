package semo.back.service.feature.album.biz;

import java.util.Objects;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.*;
import semo.back.service.database.pub.repository.*;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver.ClubAccess;
import semo.back.service.feature.clubfeature.biz.ClubFeatureService;
import semo.back.service.feature.position.biz.*;

@Component
@RequiredArgsConstructor
public class AlbumAccessPolicy {
    public static final String FEATURE = "ACTIVITY_ALBUM";

    private final ActivityAlbumRepository albums;
    private final AlbumPhotoRepository photos;
    private final ClubNoticeRepository notices;
    private final ClubScheduleEventRepository scheduleEvents;
    private final ClubScheduleVoteRepository scheduleVotes;
    private final ClubFeatureService features;
    private final ClubPositionPermissionEvaluator permissions;

    public boolean manage(ClubAccess a) {
        return permissions.hasPermission(a, ClubCapability.ALBUM_MANAGE);
    }

    public boolean operate(ClubAccess a) {
        return permissions.hasAnyPermission(
                a, ClubCapability.ALBUM_VIEW, ClubCapability.ALBUM_MANAGE);
    }

    public ActivityAlbum album(Long clubId, Long id) {
        return albums.findByAlbumIdAndClubId(id, clubId).orElseThrow(() -> missing(id));
    }

    public AlbumPhoto photo(Long clubId, Long id) {
        return photos.findByPhotoIdAndClubId(id, clubId).orElseThrow(() -> missing(id));
    }

    public void enabled(Long clubId) {
        features.requireFeatureEnabled(clubId, FEATURE, "활동 앨범");
    }

    public boolean owner(ClubAccess a, AlbumPhoto p) {
        return Objects.equals(a.clubProfile().getClubProfileId(), p.getOwnerProfileId());
    }

    /** 현재 공개 범위와 원본 상태를 검사한다. 나만 보기 사진은 운영 권한으로도 열람하지 않는다. */
    public boolean visible(ClubAccess a, ActivityAlbum album, AlbumPhoto p, boolean admin) {
        if ("REMOVED".equals(p.getStatusCode())) {
            return false;
        }

        if (!"PUBLISHED".equals(album.getStatusCode()) && !(admin && operate(a))) {
            return false;
        }

        if (p.getSourceNoticeId() != null && source(p) == null) {
            return false;
        }

        if ("PRIVATE".equals(p.getStatusCode())) {
            return owner(a, p);
        }

        if (admin && operate(a)) {
            return true;
        }

        return "PUBLISHED".equals(album.getStatusCode())
                && (owner(a, p)
                        || "APPROVED".equals(p.getStatusCode()) && !p.isDeletionRequested());
    }

    /** 다운로드에도 목록과 같은 권한을 적용하며 숨김·삭제·기능 OFF를 즉시 반영한다. */
    public void viewAttachment(ClubAccess a, Long photoId) {
        enabled(a.club().getClubId());

        var p = photo(a.club().getClubId(), photoId);

        if (!visible(a, album(p.getClubId(), p.getAlbumId()), p, true)) {
            throw missing(photoId);
        }
    }

    public void lock(Long clubId, Long id) {
        photos.lock(clubId, id).orElseThrow(() -> missing(id));
    }

    public String attach(ClubAccess a, Long photoId, boolean lock) {
        enabled(a.club().getClubId());

        var p =
                lock
                        ? photos.lock(a.club().getClubId(), photoId)
                                .orElseThrow(() -> missing(photoId))
                        : photo(a.club().getClubId(), photoId);

        if (!owner(a, p)
                || !"PRIVATE".equals(p.getStatusCode())
                || p.getSourceNoticeId() != null
                || !"PUBLISHED".equals(album(p.getClubId(), p.getAlbumId()).getStatusCode())) {
            throw new SemoException.ForbiddenException("내 비공개 사진에만 파일을 추가할 수 있습니다.");
        }

        return "ALBUM_POLICY";
    }

    public boolean sourceVisible(ClubNotice n) {
        return sourceHref(n) != null;
    }

    public String sourceHref(ClubNotice n) {
        if (n.isDeleted()) {
            return null;
        }

        String base = "/clubs/" + n.getClubId();
        boolean noticeEnabled = features.isFeatureEnabled(n.getClubId(), "NOTICE");

        if (n.isSharedToBoard() && noticeEnabled) {
            return base + "/board/" + n.getNoticeId();
        }

        if (n.isSharedToCalendar()) {
            var event =
                    scheduleEvents
                            .findByLinkedNoticeId(n.getNoticeId())
                            .filter(
                                    e ->
                                            e.getClubId().equals(n.getClubId())
                                                    && e.isSharedToCalendar())
                            .orElse(null);

            if (event != null && features.isFeatureEnabled(n.getClubId(), "SCHEDULE_MANAGE")) {
                return base + "/schedule/" + event.getEventId();
            }

            var vote =
                    scheduleVotes
                            .findByLinkedNoticeId(n.getNoticeId())
                            .filter(
                                    v ->
                                            v.getClubId().equals(n.getClubId())
                                                    && v.isSharedToCalendar())
                            .orElse(null);

            if (vote != null && features.isFeatureEnabled(n.getClubId(), "POLL")) {
                return base + "/schedule/votes/" + vote.getVoteId();
            }

            if (noticeEnabled) {
                return base + "/board/" + n.getNoticeId();
            }
        }

        return null;
    }

    public ClubNotice source(AlbumPhoto p) {
        var n =
                notices.findByNoticeIdAndClubIdAndDeletedFalse(p.getSourceNoticeId(), p.getClubId())
                        .orElse(null);

        return n != null
                        && sourceVisible(n)
                        && Objects.equals(n.getImageFileName(), p.getSourceFileName())
                ? n
                : null;
    }

    public static SemoException.ResourceNotFoundException missing(Long id) {
        return new SemoException.ResourceNotFoundException("활동 앨범", "id", id);
    }
}
