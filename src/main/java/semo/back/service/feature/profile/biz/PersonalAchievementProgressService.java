package semo.back.service.feature.profile.biz;

import java.time.LocalDateTime;
import java.util.Collection;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import semo.back.service.database.pub.repository.AchievementProgressRow;
import semo.back.service.database.pub.repository.PersonalAchievementRecordRepository;
import semo.back.service.database.pub.repository.PersonalRecordRepository;
import semo.back.service.feature.profile.biz.PersonalAchievementCatalog.Metric;

/** Queries are grouped by account, across all clubs, and only for the changed metric families. */
@Service
@RequiredArgsConstructor
public class PersonalAchievementProgressService {
    private final PersonalRecordRepository records;
    private final PersonalAchievementRecordRepository additional;

    public Map<Long, EnumMap<Metric, Long>> load(
            Collection<Long> profileIds, Set<Metric> metrics, LocalDateTime now) {
        var result = new LinkedHashMap<Long, EnumMap<Metric, Long>>();

        profileIds.forEach(id -> result.put(id, new EnumMap<>(Metric.class)));

        if (profileIds.isEmpty()) {
            return result;
        }

        if (metrics.contains(Metric.JOINED_CLUBS)) {
            put(result, Metric.JOINED_CLUBS, records.countJoinedClubsByProfiles(profileIds));
        }

        if (metrics.contains(Metric.ATTENDANCE)) {
            put(
                    result,
                    Metric.ATTENDANCE,
                    records.countVerifiedAttendanceByProfiles(profileIds, now));
        }

        if (metrics.contains(Metric.ACTIVE_MONTHS)) {
            put(result, Metric.ACTIVE_MONTHS, records.countActiveMonthsByProfiles(profileIds, now));
        }

        if (metrics.contains(Metric.VOLUNTEER_MINUTES)) {
            put(
                    result,
                    Metric.VOLUNTEER_MINUTES,
                    records.sumApprovedVolunteerMinutesByProfiles(profileIds));
        }

        if (metrics.contains(Metric.RECOGNITIONS)) {
            put(result, Metric.RECOGNITIONS, records.countRecognitionsByProfiles(profileIds));
        }

        if (metrics.contains(Metric.COMPLETED_TODOS)) {
            put(
                    result,
                    Metric.COMPLETED_TODOS,
                    records.countCompletedAssignmentsByProfiles(profileIds));
        }

        if (metrics.contains(Metric.MENTORS) || metrics.contains(Metric.MENTEES)) {
            additional
                    .countMentoringPartnersByProfiles(profileIds)
                    .forEach(
                            row -> {
                                result.get(row.getProfileId())
                                        .put(Metric.MENTORS, row.getMentors());
                                result.get(row.getProfileId())
                                        .put(Metric.MENTEES, row.getMentees());
                            });
        }

        if (metrics.contains(Metric.COMPLETED_DUTIES)) {
            put(
                    result,
                    Metric.COMPLETED_DUTIES,
                    additional.countCompletedDutiesByProfiles(profileIds, now));
        }

        if (metrics.contains(Metric.DRIVEN_CARPOOLS)) {
            put(
                    result,
                    Metric.DRIVEN_CARPOOLS,
                    additional.countDrivenCarpoolsByProfiles(profileIds, now));
        }

        if (metrics.contains(Metric.RIDDEN_CARPOOLS)) {
            put(
                    result,
                    Metric.RIDDEN_CARPOOLS,
                    additional.countRiddenCarpoolsByProfiles(profileIds, now));
        }

        if (metrics.contains(Metric.RETURNED_LOANS)) {
            put(
                    result,
                    Metric.RETURNED_LOANS,
                    additional.countReturnedLoansByProfiles(profileIds, now));
        }

        if (metrics.contains(Metric.TOURNAMENTS)
                || metrics.contains(Metric.TOURNAMENT_PODIUMS)
                || metrics.contains(Metric.TOURNAMENT_WINS)) {
            additional
                    .countTournamentRecordsByProfiles(profileIds, now.toLocalDate(), now)
                    .forEach(
                            row -> {
                                result.get(row.getProfileId())
                                        .put(Metric.TOURNAMENTS, row.getAppearances());
                                result.get(row.getProfileId())
                                        .put(Metric.TOURNAMENT_PODIUMS, row.getPodiums());
                                result.get(row.getProfileId())
                                        .put(Metric.TOURNAMENT_WINS, row.getWins());
                            });
        }

        if (metrics.contains(Metric.CLOSED_VOTES)) {
            put(
                    result,
                    Metric.CLOSED_VOTES,
                    additional.countClosedVotesByProfiles(
                            profileIds, now.toLocalDate(), now.toLocalTime(), now));
        }

        if (metrics.contains(Metric.RETURNED_FINDS)) {
            put(
                    result,
                    Metric.RETURNED_FINDS,
                    additional.countReturnedFindsByProfiles(profileIds, now));
        }

        return result;
    }

    private void put(
            Map<Long, EnumMap<Metric, Long>> result,
            Metric metric,
            List<AchievementProgressRow> rows) {
        rows.forEach(row -> result.get(row.getProfileId()).put(metric, row.getValue()));
    }
}
