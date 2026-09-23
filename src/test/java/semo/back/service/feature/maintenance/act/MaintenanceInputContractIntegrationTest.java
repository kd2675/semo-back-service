package semo.back.service.feature.maintenance.act;

import java.util.List;
import java.util.stream.Stream;

import auth.common.core.context.RequirePrincipalRoleFilter;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class MaintenanceInputContractIntegrationTest {
    @Autowired WebApplicationContext context;
    @Autowired FilterRegistrationBean<RequirePrincipalRoleFilter> principalFilter;
    private MockMvc mvc;

    @BeforeEach
    void setUp() {
        mvc =
                MockMvcBuilders.webAppContextSetup(context)
                        .addFilters(principalFilter.getFilter())
                        .build();
    }

    @ParameterizedTest(name = "{0} rejects {1}")
    @MethodSource("invalidBodies")
    void numberAndDateInputs_rejectCoercionBeforeReachingService(
            String endpoint, String token, String body) throws Exception {
        // Missing membership would yield404 if coercion silently admitted the invalid body.
        mvc.perform(
                        post("/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "maintenance-input-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    static Stream<Arguments> invalidBodies() {
        String operation = "\"operationKey\":\"a743b7cd-c243-4e71-aeef-2f5d4861155d\"";
        Stream<Arguments> numbers =
                List.of("1.5", "1.0", "1e2", "\"2\"", "true", "2147483648", "-1", "[]").stream()
                        .flatMap(
                                value ->
                                        Stream.of(
                                                Arguments.of(
                                                        "admin/more/maintenance/facilities",
                                                        value,
                                                        "{\"name\":\"시설\",\"checklist\":\"문 확인\",\"inspectionIntervalDays\":"
                                                                + value
                                                                + ",\"firstInspectionDueDate\":\"2026-09-08\",\"active\":true}"),
                                                Arguments.of(
                                                        "admin/more/maintenance/facilities",
                                                        value,
                                                        "{\"name\":\"시설\",\"checklist\":\"문 확인\",\"inspectionIntervalDays\":30,\"firstInspectionDueDate\":\"2026-09-08\",\"active\":true,\"expectedVersion\":"
                                                                + value
                                                                + "}"),
                                                Arguments.of(
                                                        "admin/more/maintenance/facilities/1/inspections",
                                                        value,
                                                        "{"
                                                                + operation
                                                                + ",\"resultCode\":\"PASS\",\"note\":\"확인\",\"expectedDueDate\":\"2026-09-08\",\"expectedVersion\":"
                                                                + value
                                                                + "}"),
                                                Arguments.of(
                                                        "more/maintenance/tickets/1/events",
                                                        value,
                                                        "{"
                                                                + operation
                                                                + ",\"actionCode\":\"CANCEL\",\"note\":\"확인\",\"expectedVersion\":"
                                                                + value
                                                                + "}")));
        Stream<Arguments> dates =
                Stream.of(
                        Arguments.of(
                                "admin/more/maintenance/facilities",
                                "invalid date",
                                "{\"name\":\"시설\",\"checklist\":\"확인\",\"inspectionIntervalDays\":30,\"firstInspectionDueDate\":\"2026-02-30\",\"active\":true}"),
                        Arguments.of(
                                "admin/more/maintenance/facilities/1/inspections",
                                "invalid date",
                                "{"
                                        + operation
                                        + ",\"resultCode\":\"PASS\",\"note\":\"확인\",\"expectedDueDate\":\"not-a-date\",\"expectedVersion\":0}"),
                        Arguments.of(
                                "admin/more/maintenance/facilities",
                                "too large interval",
                                "{\"name\":\"시설\",\"checklist\":\"확인\",\"inspectionIntervalDays\":366,\"firstInspectionDueDate\":\"2026-09-08\",\"active\":true}"));

        return Stream.concat(numbers, dates);
    }
}
