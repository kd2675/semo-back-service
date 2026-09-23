package semo.back.service.feature.profile.biz;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.HashSet;

import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.PersonalAchievement;
import semo.back.service.database.pub.entity.PersonalBadgeReceipt;
import semo.back.service.database.pub.repository.PersonalAchievementRepository;
import semo.back.service.database.pub.repository.PersonalBadgeReceiptRepository;
import semo.back.service.database.pub.repository.ProfileUserRepository;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.BadgeAcknowledgement;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.Challenge;
import semo.back.service.feature.profile.vo.PersonalSpaceContracts.RecordPage;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class PersonalBadgeReceiptService {
    private final ProfileUserRepository profiles;
    private final PersonalAchievementRepository awards;
    private final PersonalBadgeReceiptRepository receipts;

    /**
     * 계정이 아직 확인하지 않은 획득 트로피를 반환한다.
     *
     * 처리 규칙: 영구 획득 원장과 확인 기록만 조회하며 반복 조회에서 활동 지표를 재계산하지 않는다.
     */
    public RecordPage<Challenge> unseen(String userKey) {
        var profile =
                profiles.findByUserKey(userKey)
                        .orElseThrow(
                                () -> new SemoException.UnauthorizedException("프로필을 찾을 수 없습니다."));
        var page = awards.findUnseenByProfileId(profile.getProfileId(), PageRequest.of(0, 20));

        return new RecordPage<>(
                page.getContent().stream().map(PersonalAchievementService::owned).toList(),
                0,
                page.getTotalElements(),
                page.hasNext());
    }

    @Transactional(
            transactionManager = "pubTransactionManager",
            isolation = Isolation.READ_COMMITTED)
    public RecordPage<Challenge> acknowledge(String userKey, BadgeAcknowledgement body) {
        var profile =
                profiles.findForUpdateByUserKey(userKey)
                        .orElseThrow(
                                () -> new SemoException.UnauthorizedException("프로필을 찾을 수 없습니다."));

        if (body == null
                || body.badgeIds() == null
                || body.badgeIds().isEmpty()
                || body.badgeIds().size() > 20) {
            throw new SemoException.ValidationException("확인한 트로피를 1개 이상, 20개 이하로 선택해주세요.");
        }

        var requested = new HashSet<>(body.badgeIds());
        var owned =
                awards
                        .findByProfileIdOrderByEarnedAtAscPersonalAchievementIdAsc(
                                profile.getProfileId())
                        .stream()
                        .filter(a -> requested.contains(a.getChallengeId()))
                        .toList();

        if (owned.size() != requested.size()) {
            throw new SemoException.ValidationException("본인이 받은 트로피만 확인할 수 있어요.");
        }

        var existing = new HashSet<Long>();

        receipts.findAllById(
                        owned.stream().map(PersonalAchievement::getPersonalAchievementId).toList())
                .forEach(r -> existing.add(r.getPersonalAchievementId()));

        var now = LocalDateTime.now(ZoneId.of("Asia/Seoul"));

        receipts.saveAll(
                owned.stream()
                        .filter(a -> !existing.contains(a.getPersonalAchievementId()))
                        .map(a -> new PersonalBadgeReceipt(a.getPersonalAchievementId(), now))
                        .toList());

        return unseen(userKey);
    }
}
