package semo.back.service.feature.profile.biz;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.repository.PersonalRecordRepository;
import semo.back.service.feature.appearance.biz.ClubThemeCatalog;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.*;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class PersonalSpaceService {
    private final semo.back.service.database.pub.repository.PersonalActionRepository actions;
    private final ProfileUserService profiles;
    private final PersonalRecordRepository records;
    private final PersonalAchievementService achievements;

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public Overview getOverview(String userKey) {
        var profile = profiles.getProfileSummary(userKey);
        var snapshot = achievements.calculate(profile.profileId());

        return new Overview(profile, snapshot.stats(), snapshot.challenges());
    }

    public RecordPage<Activity> getActivity(String userKey, int page) {
        var rows = records.findActivity(profiles.getProfileIdByUserKey(userKey), page(page));

        return new RecordPage<>(
                rows.map(
                                r ->
                                        new Activity(
                                                r.getId(),
                                                r.getKind(),
                                                r.getTitle(),
                                                r.getDescription(),
                                                r.getStatus(),
                                                r.getOccurredAt(),
                                                r.getClubId(),
                                                r.getClubName(),
                                                r.getClubAvailable() == 1))
                        .getContent(),
                page,
                rows.getTotalElements(),
                rows.hasNext());
    }

    public RecordPage<PendingJoin> getPendingJoins(String userKey, int page) {
        var rows = records.findPendingJoins(profiles.getProfileIdByUserKey(userKey), page(page));

        return new RecordPage<>(
                rows.map(
                                r ->
                                        new PendingJoin(
                                                r.getId(),
                                                r.getClubId(),
                                                r.getClubName(),
                                                r.getAvailable(),
                                                r.getAvailable()
                                                        ? (r.getThemeKey() == null
                                                                ? ClubThemeCatalog.DEFAULT_THEME
                                                                : r.getThemeKey())
                                                        : null))
                        .getContent(),
                page,
                rows.getTotalElements(),
                rows.hasNext());
    }

    public RecordPage<Recognition> getRecognitions(String userKey, int page) {
        var rows = records.findRecognitions(profiles.getProfileIdByUserKey(userKey), page(page));

        return new RecordPage<>(
                rows.map(
                                r ->
                                        new Recognition(
                                                r.getId(),
                                                r.getTitle(),
                                                r.getMemberName(),
                                                r.getStatus(),
                                                r.getRecognizedAt(),
                                                r.getValidUntil(),
                                                r.getClubId(),
                                                r.getClubName()))
                        .getContent(),
                page,
                rows.getTotalElements(),
                rows.hasNext());
    }

    public record NextAction(
            String kind,
            Long id,
            Long clubId,
            String clubName,
            String title,
            java.time.LocalDateTime dueAt,
            String targetPath) {}

    public java.util.List<NextAction> getNextActions(String userKey) {
        Long profileId = profiles.getProfileIdByUserKey(userKey);
        var now = java.time.LocalDateTime.now(java.time.ZoneId.of("Asia/Seoul"));
        var limit = PageRequest.of(0, 5);
        var result = new java.util.ArrayList<NextAction>();

        actions.events(profileId, now, now.plusDays(30), limit)
                .forEach(
                        row ->
                                result.add(
                                        new NextAction(
                                                "EVENT",
                                                row.getId(),
                                                row.getClubId(),
                                                row.getClubName(),
                                                row.getTitle(),
                                                row.getDueAt(),
                                                "/clubs/"
                                                        + row.getClubId()
                                                        + "/schedule/events/"
                                                        + row.getId())));
        actions.todos(profileId, limit)
                .forEach(
                        row ->
                                result.add(
                                        new NextAction(
                                                "TODO",
                                                row.getId(),
                                                row.getClubId(),
                                                row.getClubName(),
                                                row.getTitle(),
                                                row.getDueAt(),
                                                "/clubs/"
                                                        + row.getClubId()
                                                        + "/more/todos#todo-"
                                                        + row.getId())));
        actions.votes(profileId, now.toLocalDate(), now.toLocalTime(), limit)
                .forEach(
                        row ->
                                result.add(
                                        new NextAction(
                                                "VOTE",
                                                row.getId(),
                                                row.getClubId(),
                                                row.getClubName(),
                                                row.getTitle(),
                                                row.getEndDate()
                                                        .atTime(
                                                                row.getEndTime() == null
                                                                        ? java.time.LocalTime.MAX
                                                                        : row.getEndTime()),
                                                "/clubs/"
                                                        + row.getClubId()
                                                        + "/schedule/votes/"
                                                        + row.getId())));

        return result.stream()
                .sorted(
                        java.util.Comparator.comparing(
                                        NextAction::dueAt,
                                        java.util.Comparator.nullsLast(
                                                java.util.Comparator.naturalOrder()))
                                .thenComparing(NextAction::kind)
                                .thenComparing(NextAction::id))
                .toList();
    }

    private PageRequest page(int value) {
        if (value < 0 || value > 10000) {
            throw new SemoException.ValidationException("페이지는 0부터 10000 사이여야 합니다.");
        }

        return PageRequest.of(value, 20);
    }
}
