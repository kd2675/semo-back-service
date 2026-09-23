package semo.back.service.database.pub.repository;

import java.util.Optional;

import org.springframework.data.repository.Repository;

import semo.back.service.database.pub.entity.ClubTermMetricsSnapshot;

/** Term closure writes once; later source edits must not revise this report. */
public interface ClubTermMetricsSnapshotRepository
        extends Repository<ClubTermMetricsSnapshot, Long> {
    Optional<ClubTermMetricsSnapshot> findById(Long clubOperatingTermId);

    ClubTermMetricsSnapshot save(ClubTermMetricsSnapshot snapshot);
}
