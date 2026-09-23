package semo.back.service.common.exception;

import auth.common.core.context.RequirePrincipalRoleFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

@SpringBootTest
@ActiveProfiles("test")
class RequestValidationContractIntegrationTest {
    @Autowired private WebApplicationContext context;

    @Autowired
    private FilterRegistrationBean<RequirePrincipalRoleFilter> requirePrincipalRoleFilter;

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc =
                MockMvcBuilders.webAppContextSetup(context)
                        .addFilters(requirePrincipalRoleFilter.getFilter())
                        .build();
    }

    @Test
    void createClub_malformedJson_returnsInputError() throws Exception {
        expectInputError(
                post("/api/semo/v1/clubs").content("{\"name\":"),
                "입력 형식이 올바르지 않습니다. 날짜와 숫자 등을 확인해주세요.");
    }

    @Test
    void createPeriod_invalidDate_returnsInputError() throws Exception {
        expectInputError(
                post("/api/semo/v1/clubs/1/admin/more/finance/periods")
                        .content(
                                """
                                {"title":"9월","startDate":"2026-02-30","endDate":"2026-09-30"}
                                """),
                "입력 형식이 올바르지 않습니다. 날짜와 숫자 등을 확인해주세요.");
    }

    @Test
    void getClub_invalidIdentifier_returnsInputError() throws Exception {
        expectInputError(
                get("/api/semo/v1/clubs/invalid"), "요청 값의 형식이 올바르지 않습니다. 주소와 선택 값을 확인해주세요.");
    }

    @Test
    void getAttachments_missingResourceIdentifier_returnsInputError() throws Exception {
        expectInputError(
                get("/api/semo/v1/clubs/1/attachments").param("resourceType", "NOTICE"),
                "필수 요청 값이 누락되었습니다. 화면을 새로고침한 뒤 다시 시도해주세요.");
    }

    @Test
    void createClub_blankName_returnsActionableValidationMessage() throws Exception {
        expectInputError(post("/api/semo/v1/clubs").content("{\"name\":\" \"}"), "클럽 이름은 필수입니다.");
    }

    private void expectInputError(MockHttpServletRequestBuilder request, String message)
            throws Exception {
        mockMvc.perform(
                        request.header("X-User-Key", "validation-contract-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON))
                .andExpect(
                        result ->
                                org.assertj.core.api.Assertions.assertThat(
                                                result.getResponse().getStatus())
                                        .isEqualTo(400))
                .andExpect(
                        content()
                                .json(
                                        """
                        {"success":false,"code":4000300,"message":"%s"}
                        """
                                                .formatted(message)));
    }
}
