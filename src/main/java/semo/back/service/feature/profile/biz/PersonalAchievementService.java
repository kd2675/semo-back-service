package semo.back.service.feature.profile.biz;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.EnumMap;
import java.util.List;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.database.pub.repository.PersonalAchievementRecordRepository;
import semo.back.service.database.pub.repository.PersonalRecordRepository;
import semo.back.service.feature.profile.biz.PersonalAchievementCatalog.Metric;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.Challenge;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.Stats;

/** One policy for the owner's collection and the explicitly shared applicant presentation. */
@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class PersonalAchievementService {
    private final PersonalRecordRepository records;
    private final PersonalAchievementRecordRepository achievementRecords;

    public Snapshot calculate(Long profileId) {
        var stats = new Stats(records.countActiveClubs(profileId), records.countJoinedClubs(profileId),
                records.countVerifiedAttendance(profileId), records.sumApprovedVolunteerMinutes(profileId),
                records.countRecognitions(profileId), records.countActiveMonths(profileId), records.countCompletedAssignments(profileId));
        var now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));
        var mentoring = achievementRecords.countMentoringPartners(profileId);
        var tournaments = achievementRecords.countTournamentRecords(profileId, now.toLocalDate(), now);
        var progress = new EnumMap<Metric, Long>(Metric.class);
        progress.put(Metric.JOINED_CLUBS, stats.joinedClubs());
        progress.put(Metric.ATTENDANCE, stats.attendanceCount());
        progress.put(Metric.ACTIVE_MONTHS, stats.activeMonths());
        progress.put(Metric.VOLUNTEER_MINUTES, stats.volunteerMinutes());
        progress.put(Metric.RECOGNITIONS, stats.recognitionCount());
        progress.put(Metric.COMPLETED_TODOS, stats.completedTodos());
        progress.put(Metric.MENTORS, mentoring.getMentors());
        progress.put(Metric.MENTEES, mentoring.getMentees());
        progress.put(Metric.COMPLETED_DUTIES, achievementRecords.countCompletedDuties(profileId, now));
        progress.put(Metric.DRIVEN_CARPOOLS, achievementRecords.countDrivenCarpools(profileId, now));
        progress.put(Metric.RIDDEN_CARPOOLS, achievementRecords.countRiddenCarpools(profileId, now));
        progress.put(Metric.RETURNED_LOANS, achievementRecords.countReturnedLoans(profileId, now));
        progress.put(Metric.TOURNAMENTS, tournaments.getAppearances());
        progress.put(Metric.TOURNAMENT_PODIUMS, tournaments.getPodiums());
        progress.put(Metric.TOURNAMENT_WINS, tournaments.getWins());
        progress.put(Metric.CLOSED_VOTES, achievementRecords.countClosedVotes(profileId, now.toLocalDate(), now.toLocalTime(), now));
        progress.put(Metric.RETURNED_FINDS, achievementRecords.countReturnedFinds(profileId, now));
        var challenges = PersonalAchievementCatalog.DEFINITIONS.stream().map(d -> d.evaluate(progress.get(d.metric()))).toList();
        // Existing summary consent covers only its original five fields. New ledgers appear through chosen trophies.
        return new Snapshot(stats, challenges);
    }

    public record Snapshot(Stats stats, List<Challenge> challenges) { }
}
