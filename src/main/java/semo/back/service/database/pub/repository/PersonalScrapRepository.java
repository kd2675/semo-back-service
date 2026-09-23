package semo.back.service.database.pub.repository;

import java.util.Optional;

import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;

import semo.back.service.database.pub.entity.PersonalScrap;

public interface PersonalScrapRepository extends JpaRepository<PersonalScrap, Long> {
    Optional<PersonalScrap> findByScrapIdAndProfileId(Long scrapId, Long profileId);

    Optional<PersonalScrap> findByProfileIdAndClubIdAndKindAndResourceId(
            Long profileId, Long clubId, String kind, Long resourceId);

    Optional<PersonalScrap> findByProfileIdAndRequestKey(Long profileId, String requestKey);

    long countByProfileId(Long profileId);

    @Query(
            "select s from PersonalScrap s where s.profileId = :profileId and (:folderId is null or (:folderId = 0 and s.folderId is null) or s.folderId = :folderId) order by s.scrapId desc")
    Slice<PersonalScrap> list(Long profileId, Long folderId, Pageable page);

    @Modifying
    @Query(
            "update PersonalScrap s set s.folderId = null, s.revision = s.revision + 1 where s.profileId = :profileId and s.folderId = :folderId")
    void unfile(Long profileId, Long folderId);
}
