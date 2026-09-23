package semo.back.service.database.pub.repository;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.Collection;
import java.util.List;

import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

import semo.back.service.database.pub.entity.ProfileUser;

/** Account-owned records. Every query resolves ownership through club_member.profile_id. */
public interface PersonalRecordRepository extends Repository<ProfileUser, Long> {
    default long countJoinedClubs(Long profileId) {
        return countJoinedClubsByProfiles(List.of(profileId)).stream()
                .mapToLong(AchievementProgressRow::getValue)
                .sum();
    }

    @Query(
            "select count(m) from ClubMember m join Club c on c.clubId = m.clubId where m.profileId = :profileId and m.membershipStatus = 'ACTIVE' and c.active = true")
    long countActiveClubs(Long profileId);

    default long countVerifiedAttendance(Long profileId) {
        return countVerifiedAttendanceByProfiles(
                        List.of(profileId), LocalDateTime.now(java.time.ZoneId.of("Asia/Seoul")))
                .stream()
                .mapToLong(AchievementProgressRow::getValue)
                .sum();
    }

    default long countActiveMonths(Long profileId) {
        return countActiveMonthsByProfiles(
                        List.of(profileId), LocalDateTime.now(java.time.ZoneId.of("Asia/Seoul")))
                .stream()
                .mapToLong(AchievementProgressRow::getValue)
                .sum();
    }

    default long countCompletedAssignments(Long profileId) {
        return countCompletedAssignmentsByProfiles(List.of(profileId)).stream()
                .mapToLong(AchievementProgressRow::getValue)
                .sum();
    }

    default long sumApprovedVolunteerMinutes(Long profileId) {
        return sumApprovedVolunteerMinutesByProfiles(List.of(profileId)).stream()
                .mapToLong(AchievementProgressRow::getValue)
                .sum();
    }

    default long countRecognitions(Long profileId) {
        return countRecognitionsByProfiles(List.of(profileId)).stream()
                .mapToLong(AchievementProgressRow::getValue)
                .sum();
    }

    @Query(
            """
            select r.clubJoinRequestId as id, c.clubId as clubId, c.name as clubName,
                   case when c.active = true and c.visibilityStatus = 'PUBLIC' then true else false end as available,
                   case when c.active = true and c.visibilityStatus = 'PUBLIC' then a.themeKey else null end as themeKey
            from ClubJoinRequest r join Club c on c.clubId = r.clubId
            left join ClubAppearance a on a.clubId = c.clubId
            where r.profileId = :profileId and r.requestStatus = 'PENDING'
            order by r.clubJoinRequestId desc
            """)
    Page<PendingJoinRow> findPendingJoins(Long profileId, Pageable pageable);

    String ACTIVITY_UNION =
            """
            select a.club_activity_log_id as id, 'ACTION' as kind, a.subject as title, a.detail_text as description,
                   a.status_code as status, a.create_date as occurredAt, c.club_id as clubId, c.name as clubName,
                   case when m.membership_status = 'ACTIVE' and c.active = true then 1 else 0 end as clubAvailable
            from club_activity_log a
            join club_profile p on p.club_profile_id = a.actor_club_profile_id
            join club_member m on m.club_member_id = p.club_member_id and m.club_id = a.club_id
            join club c on c.club_id = m.club_id where m.profile_id = :profileId
            union all
            select m.club_member_id, 'JOIN', '모임에 함께하기 시작했어요', c.name, 'SUCCESS', m.joined_at,
                   c.club_id, c.name, case when m.membership_status = 'ACTIVE' and c.active = true then 1 else 0 end
            from club_member m join club c on c.club_id = m.club_id
            where m.profile_id = :profileId and m.joined_at is not null
            union all
            select a.club_event_participant_id, 'ATTENDANCE', '모임 출석을 확인받았어요', e.title, 'SUCCESS',
                   coalesce(a.checked_in_at, e.start_at), c.club_id, c.name,
                   case when m.membership_status = 'ACTIVE' and c.active = true then 1 else 0 end
            from club_event_participant a
            join club_profile p on p.club_profile_id = a.club_profile_id
            join club_member m on m.club_member_id = p.club_member_id
            join club_schedule_event e on e.event_id = a.event_id and e.club_id = m.club_id
            join club c on c.club_id = m.club_id
            where m.profile_id = :profileId and a.attendance_status in ('PRESENT', 'LATE')
              and a.verified_by_club_profile_id is not null and e.event_status <> 'CANCELLED'
              and e.start_at <= current_timestamp
            union all
            select v.volunteer_time_claim_id, 'VOLUNTEER', '봉사시간을 인정받았어요', v.activity_title, 'SUCCESS',
                   v.update_date, c.club_id, c.name,
                   case when m.membership_status = 'ACTIVE' and c.active = true then 1 else 0 end
            from volunteer_time_claim v
            join club_profile p on p.club_profile_id = v.club_profile_id
            join club_member m on m.club_member_id = p.club_member_id and m.club_id = v.club_id
            join club c on c.club_id = m.club_id
            where m.profile_id = :profileId and v.status_code = 'APPROVED'
            union all
            select q.qualification_claim_id, 'RECOGNITION', '자격·수료 인정을 받았어요', e.title, 'SUCCESS',
                   q.recognized_at, c.club_id, c.name,
                   case when m.membership_status = 'ACTIVE' and c.active = true then 1 else 0 end
            from qualification_claim q
            join club_profile p on p.club_profile_id = q.claimant_club_profile_id
            join club_member m on m.club_member_id = p.club_member_id and m.club_id = q.club_id
            join club c on c.club_id = m.club_id
            join qualification_event e on e.qualification_claim_id = q.qualification_claim_id and e.club_id = q.club_id
            where m.profile_id = :profileId and q.recognized_at is not null and q.status_code in ('APPROVED', 'SUPERSEDED')
              and e.action_code = 'APPROVE' and e.qualification_event_id = (select max(s.qualification_event_id)
                   from qualification_event s where s.qualification_claim_id = q.qualification_claim_id and s.action_code = 'APPROVE')
            """;

    @Query(
            value =
                    "select * from ("
                            + ACTIVITY_UNION
                            + ") feed order by occurredAt desc, kind, id desc",
            countQuery = "select count(*) from (" + ACTIVITY_UNION + ") feed",
            nativeQuery = true)
    Page<ActivityRow> findActivity(Long profileId, Pageable pageable);

    @Query(
            """
            select q.qualificationClaimId as id, e.title as title, e.memberName as memberName,
                   q.statusCode as status, q.recognizedAt as recognizedAt, q.validUntil as validUntil,
                   c.clubId as clubId, c.name as clubName
            from QualificationClaim q
            join ClubProfile p on p.clubProfileId = q.claimantClubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = q.clubId
            join Club c on c.clubId = m.clubId
            join QualificationEvent e on e.qualificationClaimId = q.qualificationClaimId and e.clubId = q.clubId
            where m.profileId = :profileId and q.recognizedAt is not null and e.actionCode = 'APPROVE'
              and e.qualificationEventId = (select max(s.qualificationEventId) from QualificationEvent s
                   where s.qualificationClaimId = q.qualificationClaimId and s.actionCode = 'APPROVE')
            order by q.recognizedAt desc, q.qualificationClaimId desc
            """)
    Page<RecognitionRow> findRecognitions(Long profileId, Pageable pageable);

    interface ActivityRow {
        Long getId();

        String getKind();

        String getTitle();

        String getDescription();

        String getStatus();

        LocalDateTime getOccurredAt();

        Long getClubId();

        String getClubName();

        int getClubAvailable();
    }

    interface PendingJoinRow {
        Long getId();

        Long getClubId();

        String getClubName();

        boolean getAvailable();

        String getThemeKey();
    }

    interface RecognitionRow {
        Long getId();

        String getTitle();

        String getMemberName();

        String getStatus();

        LocalDateTime getRecognizedAt();

        LocalDate getValidUntil();

        Long getClubId();

        String getClubName();
    }

    // Shared bulk queries: activity capture and owner read repair use the same eligibility rules.
    @Query(
            """
            select m.profileId as profileId, count(m) as value from ClubMember m where m.profileId in :profileIds and m.joinedAt is not null
            group by m.profileId
            """)
    List<AchievementProgressRow> countJoinedClubsByProfiles(Collection<Long> profileIds);

    @Query(
            """
            select m.profileId as profileId, count(distinct e.eventId) as value from ClubEventParticipant a
            join ClubProfile p on p.clubProfileId = a.clubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId
            join ClubScheduleEvent e on e.eventId = a.eventId and e.clubId = m.clubId
            where m.profileId in :profileIds and a.attendanceStatus in ('PRESENT', 'LATE')
              and a.verifiedByClubProfileId is not null and e.eventStatus <> 'CANCELLED'
              and e.startAt <= :now
            group by m.profileId
            """)
    List<AchievementProgressRow> countVerifiedAttendanceByProfiles(
            Collection<Long> profileIds, LocalDateTime now);

    @Query(
            """
            select m.profileId as profileId, count(distinct (year(e.startAt) * 100 + month(e.startAt))) as value from ClubEventParticipant a
            join ClubProfile p on p.clubProfileId = a.clubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId
            join ClubScheduleEvent e on e.eventId = a.eventId and e.clubId = m.clubId
            where m.profileId in :profileIds and a.attendanceStatus in ('PRESENT', 'LATE')
              and a.verifiedByClubProfileId is not null and e.eventStatus <> 'CANCELLED'
              and e.startAt <= :now
            group by m.profileId
            """)
    List<AchievementProgressRow> countActiveMonthsByProfiles(
            Collection<Long> profileIds, LocalDateTime now);

    @Query(
            """
            select m.profileId as profileId, count(distinct t.todoItemId) as value from TodoItem t
            join ClubProfile p on (p.clubProfileId = t.assignedClubProfileId or exists
                (select a.todoItemAssigneeId from TodoItemAssignee a where a.todoItemId = t.todoItemId and a.clubProfileId = p.clubProfileId))
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = t.clubId
            where m.profileId in :profileIds and t.statusCode = 'COMPLETED' and t.completedAt is not null
            group by m.profileId
            """)
    List<AchievementProgressRow> countCompletedAssignmentsByProfiles(Collection<Long> profileIds);

    @Query(
            """
            select m.profileId as profileId, coalesce(sum(v.recordedMinutes), 0) as value from VolunteerTimeClaim v
            join ClubProfile p on p.clubProfileId = v.clubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = v.clubId
            where m.profileId in :profileIds and v.statusCode = 'APPROVED'
            group by m.profileId
            """)
    List<AchievementProgressRow> sumApprovedVolunteerMinutesByProfiles(Collection<Long> profileIds);

    @Query(
            """
            select m.profileId as profileId, count(q) as value from QualificationClaim q
            join ClubProfile p on p.clubProfileId = q.claimantClubProfileId
            join ClubMember m on m.clubMemberId = p.clubMemberId and m.clubId = q.clubId
            where m.profileId in :profileIds and q.recognizedAt is not null
              and q.statusCode in ('APPROVED', 'SUPERSEDED')
            group by m.profileId
            """)
    List<AchievementProgressRow> countRecognitionsByProfiles(Collection<Long> profileIds);
}
