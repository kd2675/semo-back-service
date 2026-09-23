package semo.back.service.database.pub.repository;

import java.util.Optional;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;

import semo.back.service.database.pub.entity.ActivityAlbum;

public interface ActivityAlbumRepository extends JpaRepository<ActivityAlbum, Long> {
    Optional<ActivityAlbum> findByAlbumIdAndClubId(Long id, Long clubId);

    Optional<ActivityAlbum> findByClubIdAndRequestKey(Long clubId, String requestKey);

    @Query(
            "select a from ActivityAlbum a where a.clubId=:clubId and (:sourceNoticeId is null or a.sourceNoticeId=:sourceNoticeId) and (:admin=true or a.statusCode='PUBLISHED') and (:search='' or lower(a.title) like :search escape '!' or lower(a.description) like :search escape '!') order by a.activityDate desc,a.albumId desc")
    Slice<ActivityAlbum> search(
            Long clubId, boolean admin, String search, Long sourceNoticeId, Pageable page);
}
