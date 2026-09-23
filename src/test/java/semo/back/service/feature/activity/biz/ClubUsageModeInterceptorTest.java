package semo.back.service.feature.activity.biz;

import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.HandlerMapping;

import semo.back.service.common.exception.SemoException;
import semo.back.service.feature.club.biz.policy.ClubAccessResolver;
import semo.back.service.feature.clubfeature.biz.ClubMoreSummaryService;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class ClubUsageModeInterceptorTest {
    private final ClubAccessResolver resolver = mock(ClubAccessResolver.class);
    private final ClubMoreSummaryService summary = mock(ClubMoreSummaryService.class);
    private final ClubUsageModeInterceptor interceptor =
            new ClubUsageModeInterceptor(resolver, summary);

    @Test
    void request_userMode_keepsUserIntent() {
        var request = request("USER");

        interceptor.preHandle(request, new MockHttpServletResponse(), new Object());

        assertThat(request.getAttribute(ClubUsageContext.ATTRIBUTE)).isEqualTo("USER");
    }

    @Test
    void request_missingMode_doesNotInventPastIntent() {
        var request = request(null);

        interceptor.preHandle(request, new MockHttpServletResponse(), new Object());

        assertThat(request.getAttribute(ClubUsageContext.ATTRIBUTE)).isNull();
    }

    @Test
    void request_unknownMode_isRejected() {
        assertThatThrownBy(
                        () ->
                                interceptor.preHandle(
                                        request("OWNER"),
                                        new MockHttpServletResponse(),
                                        new Object()))
                .isInstanceOf(SemoException.ValidationException.class);
    }

    @Test
    void request_regularMemberCannotClaimAdminMode() {
        when(resolver.requireActiveMember(1L, "actor"))
                .thenReturn(mock(ClubAccessResolver.ClubAccess.class));

        assertThatThrownBy(
                        () ->
                                interceptor.preHandle(
                                        request("ADMIN"),
                                        new MockHttpServletResponse(),
                                        new Object()))
                .isInstanceOf(SemoException.ForbiddenException.class);
    }

    @Test
    void request_delegateWithAdminTools_canUseAdminMode() {
        var access = mock(ClubAccessResolver.ClubAccess.class);
        when(resolver.requireActiveMember(1L, "actor")).thenReturn(access);
        when(summary.canUseAdminTools(access)).thenReturn(true);
        var request = request("ADMIN");

        interceptor.preHandle(request, new MockHttpServletResponse(), new Object());

        assertThat(request.getAttribute(ClubUsageContext.ATTRIBUTE)).isEqualTo("ADMIN");
    }

    @Test
    void request_owner_canChooseAdminMode() {
        var access = mock(ClubAccessResolver.ClubAccess.class);
        when(resolver.requireActiveMember(1L, "actor")).thenReturn(access);
        when(access.isAdmin()).thenReturn(true);
        var request = request("ADMIN");

        interceptor.preHandle(request, new MockHttpServletResponse(), new Object());

        assertThat(request.getAttribute(ClubUsageContext.ATTRIBUTE)).isEqualTo("ADMIN");
    }

    private MockHttpServletRequest request(String mode) {
        var request = new MockHttpServletRequest("POST", "/api/semo/v1/clubs/1/schedule/events");

        request.setAttribute(
                HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE, Map.of("clubId", "1"));
        request.addHeader("X-User-Key", "actor");

        if (mode != null) {
            request.addHeader(ClubUsageContext.HEADER, mode);
        }

        return request;
    }
}
