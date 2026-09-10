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
    private final ProfileUserService profiles;
    private final PersonalRecordRepository records;
    private final PersonalAchievementService achievements;

    @Transactional(transactionManager = "pubTransactionManager", isolation = Isolation.READ_COMMITTED)
    public Overview getOverview(String userKey) {
        var profile = profiles.getProfileSummary(userKey);
        var snapshot = achievements.calculate(profile.profileId());
        return new Overview(profile, snapshot.stats(), snapshot.challenges());
    }

    public RecordPage<Activity> getActivity(String userKey, int page) {
        var rows = records.findActivity(profiles.getProfileIdByUserKey(userKey), page(page));
        return new RecordPage<>(rows.map(r -> new Activity(r.getId(), r.getKind(), r.getTitle(), r.getDescription(), r.getStatus(),
                r.getOccurredAt(), r.getClubId(), r.getClubName(), r.getClubAvailable() == 1)).getContent(), page, rows.getTotalElements(), rows.hasNext());
    }

    public RecordPage<PendingJoin> getPendingJoins(String userKey, int page) {
        var rows = records.findPendingJoins(profiles.getProfileIdByUserKey(userKey), page(page));
        return new RecordPage<>(rows.map(r -> new PendingJoin(r.getId(), r.getClubId(), r.getClubName(), r.getAvailable(),
                        r.getAvailable() ? (r.getThemeKey() == null ? ClubThemeCatalog.DEFAULT_THEME : r.getThemeKey()) : null))
                .getContent(), page, rows.getTotalElements(), rows.hasNext());
    }

    public RecordPage<Recognition> getRecognitions(String userKey, int page) {
        var rows = records.findRecognitions(profiles.getProfileIdByUserKey(userKey), page(page));
        return new RecordPage<>(rows.map(r -> new Recognition(r.getId(), r.getTitle(), r.getMemberName(), r.getStatus(),
                r.getRecognizedAt(), r.getValidUntil(), r.getClubId(), r.getClubName())).getContent(), page, rows.getTotalElements(), rows.hasNext());
    }

    private PageRequest page(int value) {
        if (value < 0 || value > 10000) throw new SemoException.ValidationException("페이지는 0부터 10000 사이여야 합니다.");
        return PageRequest.of(value, 20);
    }
}
