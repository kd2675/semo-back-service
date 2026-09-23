package semo.back.service.feature.activity.biz;

import java.util.Map;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubMoreSummaryService;

@Component
@RequiredArgsConstructor
public class ClubUsageModeInterceptor implements HandlerInterceptor {
    private final ClubAccessResolver accessResolver;
    private final ClubMoreSummaryService moreSummary;

    /**
     * 요청이 사용자 또는 운영자로 수행된 맥락을 검증하고 보관한다.
     *
     * 처리 규칙: ADMIN 사용 모드는 실제 모임 관리 자격이나 운영 도구 권한을 확인한 뒤에만 요청 속성에 저장한다.
     *
     * 주의: 모드 헤더가 없는 기존 요청은 모드를 추측하지 않으며 이 값만으로 개별 기능 권한을 부여하지 않는다.
     */
    @Override
    public boolean preHandle(
            HttpServletRequest request, HttpServletResponse response, Object handler) {
        Object variables = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);

        if (!(variables instanceof Map<?, ?> values) || values.get("clubId") == null) {
            return true;
        }

        String mode = request.getHeader(ClubUsageContext.HEADER);

        if (mode == null) {
            return true;
        } // Older clients/records have no proven usage mode.
        if (!"USER".equals(mode) && !"ADMIN".equals(mode)) {
            throw new SemoException.ValidationException("사용 모드를 확인해주세요.");
        }

        if ("ADMIN".equals(mode)) {
            Long clubId = Long.valueOf(values.get("clubId").toString());
            String userKey = request.getHeader("X-User-Key");

            if (userKey == null || userKey.isBlank()) {
                throw new SemoException.UnauthorizedException("Login required");
            }

            var access = accessResolver.requireActiveMember(clubId, userKey);

            if (!access.isAdmin() && !moreSummary.canUseAdminTools(access)) {
                throw new SemoException.ForbiddenException("운영자로 사용할 권한이 없습니다.");
            }
        }

        request.setAttribute(ClubUsageContext.ATTRIBUTE, mode);

        return true;
    }
}
