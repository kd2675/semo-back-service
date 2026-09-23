package semo.back.service.database.pub.repository;

import java.util.*;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.*;
import jakarta.persistence.LockModeType;

import semo.back.service.database.pub.entity.AlbumPhoto;

public interface AlbumPhotoRepository extends JpaRepository<AlbumPhoto, Long> {
    Optional<AlbumPhoto> findByPhotoIdAndClubId(Long id, Long clubId);

    Optional<AlbumPhoto> findByClubIdAndRequestKey(Long clubId, String requestKey);

    boolean existsByAlbumIdAndSourceNoticeIdAndSourceFileNameAndStatusCodeNot(
            Long albumId, Long noticeId, String fileName, String status);

    @Query(
            "select p from AlbumPhoto p where p.clubId=:clubId and p.albumId=:albumId and p.statusCode<>'REMOVED' and (p.ownerProfileId=:actor or (:admin=true and p.statusCode<>'PRIVATE') or (p.statusCode='APPROVED' and p.deletionRequested=false)) and (:scope='ALL' or (:scope='MINE' and p.ownerProfileId=:actor) or (:scope='REVIEW' and p.statusCode='PENDING') or (:scope='REQUESTS' and p.deletionRequested=true)) order by p.photoId desc")
    Slice<AlbumPhoto> search(
            Long clubId, Long albumId, Long actor, boolean admin, String scope, Pageable page);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select p from AlbumPhoto p where p.photoId=:id and p.clubId=:clubId")
    Optional<AlbumPhoto> lock(Long clubId, Long id);

    @Query(
            "select count(p) from AlbumPhoto p where p.clubId=:clubId and (p.statusCode='PENDING' or p.deletionRequested=true) and p.statusCode not in ('PRIVATE','REMOVED')")
    long pending(Long clubId);
}
