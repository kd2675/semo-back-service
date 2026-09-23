package semo.back.service.database.pub.repository;

import java.time.LocalDateTime;
import java.util.List;

import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import semo.back.service.database.pub.entity.ClubScheduleEvent;

public interface ClubContentOperationsRepository extends Repository<ClubScheduleEvent, Long> {
    interface Row {
        String getKind();

        Long getId();

        Long getAuthorId();

        String getTitle();

        String getCreatorMode();

        // Native UNION results use numeric flags in MySQL; do not project them directly to Boolean.
        LocalDateTime getStartAt();

        String getStatus();

        Number getPinned();

        Number getSharedBoard();

        Number getSharedCalendar();

        Number getParticipationEnabled();

        Long getPendingCount();
    }

    @Query(
            value =
                    """
        SELECT c.kind, c.id, c.authorId, c.title, c.creatorMode, c.startAt, c.status,
          CASE WHEN c.pinned = true THEN 1 ELSE 0 END AS pinned,
          CASE WHEN c.sharedBoard = true THEN 1 ELSE 0 END AS sharedBoard,
          CASE WHEN c.sharedCalendar = true THEN 1 ELSE 0 END AS sharedCalendar,
          CASE WHEN c.participationEnabled = true THEN 1 ELSE 0 END AS participationEnabled,
          c.pendingCount
        FROM (
          SELECT 'NOTICE' AS kind, n.notice_id AS id, n.author_club_profile_id AS authorId,
            n.title, n.published_at AS startAt, 'PUBLISHED' AS status, n.pinned,
            n.shared_to_board AS sharedBoard, n.shared_to_calendar AS sharedCalendar,
            false AS participationEnabled, 0 AS pendingCount, n.creator_mode AS creatorMode
          FROM club_notice n WHERE n.club_id = :clubId AND n.deleted = false AND :notices = true
            AND NOT EXISTS (SELECT 1 FROM club_schedule_event e WHERE e.linked_notice_id = n.notice_id)
            AND NOT EXISTS (SELECT 1 FROM club_schedule_vote v WHERE v.linked_notice_id = n.notice_id)
          UNION ALL
          SELECT 'SCHEDULE_EVENT', e.event_id, e.author_club_profile_id, e.title, e.start_at,
            e.event_status, e.pinned, e.shared_to_board, e.shared_to_calendar, e.participation_enabled,
            CASE WHEN :attendance = true AND e.participation_enabled = true AND e.event_status <> 'CANCELLED'
              AND e.start_at <= :now THEN (SELECT COUNT(*) FROM club_event_participant p
                WHERE p.event_id = e.event_id AND p.participation_status = 'GOING' AND p.attendance_status IS NULL)
              ELSE 0 END, e.creator_mode
          FROM club_schedule_event e WHERE e.club_id = :clubId AND :events = true
            AND (:board = false OR :filter = 'UNSHARED' OR e.shared_to_board = true)
          UNION ALL
          SELECT 'SCHEDULE_VOTE', v.vote_id, v.author_club_profile_id, v.title, CAST(v.vote_start_date AS DATETIME),
            CASE WHEN v.closed_at IS NOT NULL OR v.vote_end_date < CAST(:now AS DATE) OR (v.vote_end_date = CAST(:now AS DATE) AND v.vote_end_time IS NOT NULL AND v.vote_end_time <= CAST(:now AS TIME)) THEN 'CLOSED' ELSE 'OPEN' END,
            v.pinned, v.shared_to_board, v.shared_to_calendar, false, 0, v.creator_mode
          FROM club_schedule_vote v WHERE v.club_id = :clubId AND :polls = true
            AND (:board = false OR :filter = 'UNSHARED' OR v.shared_to_board = true)
          UNION ALL
          SELECT 'TOURNAMENT', t.tournament_record_id, t.author_club_profile_id, t.title,
            CAST(t.start_date AS DATETIME), t.approval_status, t.pinned,
            t.shared_to_board, t.shared_to_calendar, false, 0, t.creator_mode
          FROM tournament_record t WHERE t.club_id = :clubId AND :tournaments = true
            AND (:filter = 'UNSHARED' OR t.shared_to_board = true)
        ) c
        WHERE (:kind = 'ALL' OR c.kind = :kind)
          AND LOWER(c.title) LIKE :keyword ESCAPE '!'
          AND (:filter = 'ALL'
            OR (:filter = 'PINNED' AND c.pinned = true)
            OR (:filter = 'UNSHARED' AND c.sharedBoard = false)
            OR (:filter = 'PENDING' AND c.pendingCount > 0)
            OR (:filter = 'UPCOMING' AND CAST(c.startAt AS DATE) >= CAST(:now AS DATE) AND c.status <> 'CANCELLED')
            OR (:filter = 'PAST' AND CAST(c.startAt AS DATE) < CAST(:now AS DATE)))
        ORDER BY CASE WHEN c.pendingCount > 0 THEN 0 ELSE 1 END,
          CASE WHEN :filter = 'UPCOMING' THEN c.startAt ELSE NULL END ASC,
          c.startAt DESC, c.kind ASC, c.id DESC
        LIMIT :size OFFSET :offset
        """,
            nativeQuery = true)
    List<Row> findContent(
            Long clubId,
            boolean board,
            boolean notices,
            boolean events,
            boolean polls,
            boolean tournaments,
            boolean attendance,
            String kind,
            String filter,
            String keyword,
            LocalDateTime now,
            int size,
            int offset);
}
