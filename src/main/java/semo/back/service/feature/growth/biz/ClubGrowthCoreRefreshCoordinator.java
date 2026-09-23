package semo.back.service.feature.growth.biz;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
@Slf4j
public class ClubGrowthCoreRefreshCoordinator {
    private final ClubGrowthCoreProjectionService clubGrowthCoreProjectionService;

    /**
     * 원본 업무 성공 후 성장 상태 갱신을 시도한다.
     *
     * 처리 규칙: 갱신 실패는 모임 ID와 함께 로그로 남기고 호출자에게 예외를 전파하지 않는다.
     *
     * 주의: 실패를 숨긴 성공 응답이 성장 갱신까지 완료되었다는 뜻은 아니므로 후속 재조정 경로가 필요하다.
     */
    public void refreshSafely(Long clubId) {
        if (clubId == null) {
            return;
        }

        try {
            clubGrowthCoreProjectionService.refresh(clubId);
        } catch (RuntimeException exception) {
            log.error("Failed to refresh club growth core. clubId={}", clubId, exception);
        }
    }
}
