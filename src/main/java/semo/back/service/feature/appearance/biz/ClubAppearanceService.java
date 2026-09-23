package semo.back.service.feature.appearance.biz;

import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import semo.back.service.common.exception.SemoException;
import semo.back.service.database.pub.entity.ClubAppearance;
import semo.back.service.database.pub.repository.ClubAppearanceRepository;
import semo.back.service.database.pub.repository.ClubRepository;
import semo.back.service.feature.appearance.vo.ClubAppearanceResponse;
import semo.back.service.feature.appearance.vo.UpdateClubAppearanceRequest;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;

@Service
@RequiredArgsConstructor
@Transactional(transactionManager = "pubTransactionManager", readOnly = true)
public class ClubAppearanceService {
    private final ClubAccessResolver accessResolver;
    private final ClubRepository clubs;
    private final ClubAppearanceRepository appearances;

    /**
     * 활성 회원에게 현재 공유 테마와 revision을 반환한다.
     *
     * 처리 규칙: 아직 외관 설정을 저장하지 않은 모임은 기본 테마와 revision 0으로 표현한다.
     */
    public ClubAppearanceResponse get(Long clubId, String userKey) {
        accessResolver.requireActiveMember(clubId, userKey);

        return appearances
                .findById(clubId)
                .map(this::response)
                .orElse(new ClubAppearanceResponse(ClubThemeCatalog.DEFAULT_THEME, 0));
    }

    /**
     * 외관 최초 저장과 변경을 직렬화하고 오래된 미리보기 덮어쓰기를 막는다.
     *
     * 처리 규칙: 모임·외관 잠금과 요청 revision을 확인한 뒤 테마를 적용한다.
     */
    @Transactional(transactionManager = "pubTransactionManager")
    public ClubAppearanceResponse update(
            Long clubId, String userKey, UpdateClubAppearanceRequest request) {
        accessResolver.requireAdmin(clubId, userKey);

        if (request.themeKey() == null
                || !ClubThemeCatalog.KEYS.contains(request.themeKey())
                || request.expectedRevision() == null
                || request.expectedRevision() < 0) {
            throw new SemoException.ValidationException("지원하는 테마와 유효한 설정 버전을 선택해 주세요.");
        }

        clubs.findForUpdate(clubId)
                .orElseThrow(
                        () ->
                                new SemoException.ResourceNotFoundException(
                                        "Club", "clubId", clubId));

        ClubAppearance appearance =
                appearances.findForUpdate(clubId).orElseGet(() -> new ClubAppearance(clubId));

        if (appearance.getRevision() != request.expectedRevision()) {
            throw new SemoException.ConflictException(
                    "다른 운영자가 테마를 변경했습니다. 최신 설정을 확인한 뒤 다시 적용해 주세요.");
        }

        if (!appearance.getThemeKey().equals(request.themeKey())) {
            appearance.apply(request.themeKey());
            appearances.saveAndFlush(appearance);
        }

        return response(appearance);
    }

    private ClubAppearanceResponse response(ClubAppearance appearance) {
        return new ClubAppearanceResponse(appearance.getThemeKey(), appearance.getRevision());
    }
}
