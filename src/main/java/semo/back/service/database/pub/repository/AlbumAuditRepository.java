package semo.back.service.database.pub.repository;

import org.springframework.data.domain.*;
import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.AlbumAudit;

public interface AlbumAuditRepository extends JpaRepository<AlbumAudit, Long> {
    Slice<AlbumAudit> findByClubIdAndAlbumIdOrderByAuditIdDesc(
            Long clubId, Long albumId, Pageable page);
}
