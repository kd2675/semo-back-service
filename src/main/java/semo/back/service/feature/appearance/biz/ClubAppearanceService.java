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

    /** Active members read the shared appearance; an untouched club has revision zero. */
    public ClubAppearanceResponse get(Long clubId, String userKey) {
        accessResolver.requireActiveMember(clubId, userKey);
        return appearances.findById(clubId).map(this::response)
                .orElse(new ClubAppearanceResponse(ClubThemeCatalog.DEFAULT_THEME, 0));
    }

    /** Serialize first-save inserts and reject stale previews instead of overwriting another operator. */
    @Transactional(transactionManager = "pubTransactionManager")
    public ClubAppearanceResponse update(Long clubId, String userKey, UpdateClubAppearanceRequest request) {
        accessResolver.requireAdmin(clubId, userKey);
        if (request.themeKey() == null || !ClubThemeCatalog.KEYS.contains(request.themeKey())
                || request.expectedRevision() == null || request.expectedRevision() < 0) {
            throw new SemoException.ValidationException("지원하는 테마와 유효한 설정 버전을 선택해 주세요.");
        }
        clubs.findForUpdate(clubId).orElseThrow(
                () -> new SemoException.ResourceNotFoundException("Club", "clubId", clubId));
        ClubAppearance appearance = appearances.findForUpdate(clubId).orElseGet(() -> new ClubAppearance(clubId));
        if (appearance.getRevision() != request.expectedRevision()) {
            throw new SemoException.ConflictException("다른 운영자가 테마를 변경했습니다. 최신 설정을 확인한 뒤 다시 적용해 주세요.");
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
