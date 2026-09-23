package semo.back.service.database.pub.repository;

import java.util.List;
import java.util.Optional;

import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Slice;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import semo.back.service.database.pub.entity.LostFoundItem;

public interface LostFoundItemRepository extends JpaRepository<LostFoundItem, Long> {
    @Query(
            "select i from LostFoundItem i where i.clubId = :clubId and (:operator = true or i.statusCode <> 'ARCHIVED') order by i.itemId desc")
    Slice<LostFoundItem> findVisible(
            @Param("clubId") Long clubId, @Param("operator") boolean operator, Pageable pageable);

    Optional<LostFoundItem> findByItemIdAndClubId(Long itemId, Long clubId);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select i from LostFoundItem i where i.itemId = :itemId and i.clubId = :clubId")
    Optional<LostFoundItem> findForUpdate(
            @Param("itemId") Long itemId, @Param("clubId") Long clubId);
}
