package semo.back.service.feature.clubfeature.biz;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.repository.ClubMemberRepository;
import semo.back.service.database.pub.repository.ClubNoticeRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.database.pub.repository.ClubScheduleEventRepository;
import semo.back.service.database.pub.repository.TodoItemRepository;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.vo.ClubFeatureResponse;
import semo.back.service.feature.clubfeature.vo.ClubSetupResponse;
import semo.back.service.feature.clubfeature.vo.ClubSetupResponse.Starter;
import semo.back.service.feature.clubfeature.vo.ClubSetupResponse.Step;
import semo.back.service.feature.clubfeature.vo.UpdateClubFeaturesRequest;

/** Setup is derived from the operating records; it is never a separate feature toggle. */
@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubSetupService {
    private static final Set<String> CORE_FEATURES = Set.of("JOIN_REQUEST", "ROLE_MANAGEMENT");
    private static final List<Starter> STARTERS =
            List.of(
                    new Starter(
                            "BASIC",
                            "가볍게 시작",
                            "공지와 일정으로 첫 모임을 준비해요.",
                            List.of("NOTICE", "SCHEDULE_MANAGE")),
                    new Starter(
                            "REGULAR",
                            "정기 모임 운영",
                            "일정 투표와 실제 출석까지 함께 관리해요.",
                            List.of("NOTICE", "SCHEDULE_MANAGE", "POLL", "ATTENDANCE")),
                    new Starter(
                            "OPERATIONS",
                            "함께 나누는 운영",
                            "할 일, 회비와 결정 기록으로 운영을 분담해요.",
                            List.of(
                                    "NOTICE",
                                    "SCHEDULE_MANAGE",
                                    "TODO",
                                    "FINANCE",
                                    "DECISION_LOG")));

    private final ClubAccessResolver clubAccessResolver;
    private final ClubFeatureService clubFeatureService;
    private final ClubRepository clubRepository;
    private final ClubMemberRepository clubMemberRepository;
    private final ClubNoticeRepository clubNoticeRepository;
    private final ClubScheduleEventRepository clubScheduleEventRepository;
    private final TodoItemRepository todoItemRepository;

    public ClubSetupResponse getSetup(Long clubId, String userKey) {
        var access = clubAccessResolver.requireAdmin(clubId, userKey);
        List<ClubFeatureResponse> features = clubFeatureService.getClubFeatures(clubId, userKey);
        Set<String> enabled =
                features.stream()
                        .filter(ClubFeatureResponse::enabled)
                        .map(ClubFeatureResponse::featureKey)
                        .collect(Collectors.toSet());
        String path = "/clubs/" + clubId;
        List<Step> steps = new ArrayList<>();

        steps.add(
                new Step(
                        "FEATURES",
                        "우리 모임에 맞는 기능 고르기",
                        "꼭 필요한 기능만 켜고 언제든 추가할 수 있어요.",
                        path + "/admin/setup#starter",
                        enabled.stream().anyMatch(key -> !CORE_FEATURES.contains(key))));

        if (enabled.contains("NOTICE")) {
            steps.add(
                    new Step(
                            "NOTICE",
                            "첫 공지 작성하기",
                            "모임 소개나 함께 지킬 약속을 게시판에 남겨보세요.",
                            path + "/board?action=notice",
                            clubNoticeRepository.existsByClubIdAndDeletedFalse(clubId)));
        }

        if (enabled.contains("SCHEDULE_MANAGE")) {
            steps.add(
                    new Step(
                            "SCHEDULE",
                            "첫 일정 잡기",
                            "날짜와 장소를 정하고 멤버의 참석 응답을 받아보세요.",
                            path + "/schedule?action=event",
                            clubScheduleEventRepository.existsByClubIdAndEventStatusNot(
                                    clubId, "CANCELLED")));
        }

        if (enabled.contains("TODO")) {
            steps.add(
                    new Step(
                            "TODO",
                            "첫 운영 업무 나누기",
                            "담당자와 마감일을 정해 함께 준비해보세요.",
                            path + "/admin/more/todos?action=create",
                            todoItemRepository.existsByClubIdAndStatusCodeNot(clubId, "CANCELED")));
        }

        long members =
                clubMemberRepository
                        .countMembersByClubIdInAndMembershipStatus(List.of(clubId), "ACTIVE")
                        .stream()
                        .mapToLong(row -> row.getMemberCount())
                        .sum();

        steps.add(
                new Step(
                        "MEMBERS",
                        "멤버와 함께 시작하기",
                        "멤버 관리에서 모임 고유 번호를 공유하고 새 멤버를 맞이하세요.",
                        path + "/admin/members",
                        members > 1));

        return new ClubSetupResponse(
                clubId,
                access.club().getName(),
                (int) steps.stream().filter(Step::completed).count(),
                steps.size(),
                List.copyOf(steps),
                STARTERS,
                features);
    }

    @Transactional(transactionManager = "pubTransactionManager")
    public ClubSetupResponse applyStarter(Long clubId, String userKey, String starterKey) {
        clubAccessResolver.requireAdmin(clubId, userKey);

        Starter starter =
                STARTERS.stream()
                        .filter(item -> item.key().equals(starterKey))
                        .findFirst()
                        .orElseThrow(
                                () -> new SemoException.ValidationException("지원하지 않는 시작 구성입니다."));

        clubRepository
                .findForUpdate(clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "Club", "clubId", clubId));

        List<ClubFeatureResponse> features = clubFeatureService.getClubFeatures(clubId, userKey);
        Set<String> available =
                features.stream()
                        .filter(ClubFeatureResponse::available)
                        .map(ClubFeatureResponse::featureKey)
                        .collect(Collectors.toSet());

        if (!available.containsAll(starter.featureKeys())) {
            throw new SemoException.ValidationException(
                    "시작 구성에 필요한 기능을 사용할 수 없습니다. 기능 설정을 확인해주세요.");
        }

        // Merge under the same club lock used by feature settings. Repeating setup preserves
        // existing data and tools.
        LinkedHashSet<String> enabled =
                features.stream()
                        .filter(ClubFeatureResponse::enabled)
                        .map(ClubFeatureResponse::featureKey)
                        .collect(Collectors.toCollection(LinkedHashSet::new));

        if (enabled.addAll(starter.featureKeys())) {
            clubFeatureService.updateClubFeatures(
                    clubId, userKey, new UpdateClubFeaturesRequest(List.copyOf(enabled)));
        }

        return getSetup(clubId, userKey);
    }
}
