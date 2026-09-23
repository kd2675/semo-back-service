package semo.back.service.database.pub.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;

import semo.back.service.database.pub.entity.ClubHandoverHistory;

public interface ClubHandoverHistoryRepository extends JpaRepository<ClubHandoverHistory, Long> {
    List<ClubHandoverHistory> findByClubIdAndClubHandoverNoteIdOrderByClubHandoverHistoryIdDesc(
            Long clubId, Long noteId);
}
