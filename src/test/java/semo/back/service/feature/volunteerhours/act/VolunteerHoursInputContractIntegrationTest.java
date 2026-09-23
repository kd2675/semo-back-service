package semo.back.service.feature.volunteerhours.act;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

import auth.common.core.context.RequirePrincipalRoleFilter;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class VolunteerHoursInputContractIntegrationTest {
    private static final String CREATE = "admin/more/volunteer-hours/claims";
    private static final String UPDATE = CREATE + "/1";
    private static final String MEMBER_EVENT = "more/volunteer-hours/claims/1/events";
    private static final String ADMIN_EVENT = UPDATE + "/events";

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

    @ParameterizedTest(name = "{0} {1}: {2}")
    @MethodSource("invalidBodies")
    void input_invalidTokenOrRequiredField_returns400BeforeMembershipLookup(
            String method, String endpoint, String label, String body) throws Exception {
        // An incorrectly coerced input would proceed to this nonexistent membership and return404.
        mvc.perform(
                        request(HttpMethod.valueOf(method), "/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "volunteer-hours-input-contract-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest(name = "{0} {1}: {2}")
    @MethodSource("acceptedBodies")
    void input_validBoundariesAndNullableTargets_reachesMembershipLookup(
            String method, String endpoint, String label, String body) throws Exception {
        mvc.perform(
                        request(HttpMethod.valueOf(method), "/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "volunteer-hours-input-contract-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "more/volunteer-hours",
                "admin/more/volunteer-hours",
                "more/volunteer-hours/claims/1",
                "admin/more/volunteer-hours/claims/1"
            })
    void privateGet_accessDenied_preservesNoStoreHeader(String endpoint) throws Exception {
        mvc.perform(
                        get("/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "volunteer-hours-input-contract-user")
                                .header("X-User-Role", "USER"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    static Stream<Arguments> invalidBodies() {
        var integers =
                List.of(
                                "1.5",
                                "1.0",
                                "1e2",
                                "\"2\"",
                                "true",
                                "[]",
                                "{}",
                                "2147483648",
                                "-2147483649",
                                "-1")
                        .stream()
                        .flatMap(
                                token ->
                                        Stream.of(
                                                Arguments.of(
                                                        "POST",
                                                        CREATE,
                                                        "break=" + token,
                                                        claim(token, "null", "null")),
                                                Arguments.of(
                                                        "PUT",
                                                        UPDATE,
                                                        "version=" + token,
                                                        claim("0", "null", token)),
                                                Arguments.of(
                                                        "POST",
                                                        MEMBER_EVENT,
                                                        "version=" + token,
                                                        event(token, "null"))));
        var identifiers =
                List.of(
                                "1.5",
                                "1.0",
                                "1e2",
                                "\"2\"",
                                "true",
                                "[]",
                                "{}",
                                "9223372036854775808",
                                "-9223372036854775809",
                                "0",
                                "-1")
                        .stream()
                        .flatMap(
                                token ->
                                        Stream.of(
                                                Arguments.of(
                                                        "POST",
                                                        CREATE,
                                                        "previous=" + token,
                                                        claim("0", token, "null")),
                                                Arguments.of(
                                                        "POST",
                                                        ADMIN_EVENT,
                                                        "source=" + token,
                                                        event("0", token))));
        var required =
                Stream.of("activityTitle", "description", "startsAt", "endsAt", "evidenceText")
                        .flatMap(
                                field ->
                                        Stream.of("\"\"", "null")
                                                .map(
                                                        token ->
                                                                Arguments.of(
                                                                        "POST",
                                                                        CREATE,
                                                                        field + "=" + token,
                                                                        replaceText(
                                                                                claim(
                                                                                        "0", "null",
                                                                                        "null"),
                                                                                field,
                                                                                token))));
        var boundaries =
                Stream.of(
                        Arguments.of("POST", CREATE, "break null", claim("null", "null", "null")),
                        Arguments.of("POST", CREATE, "break 1440", claim("1440", "null", "null")),
                        Arguments.of("POST", MEMBER_EVENT, "version null", event("null", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "operation missing",
                                replaceText(event("0", "null"), "operationKey", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "action blank",
                                replaceText(event("0", "null"), "actionCode", "\"\"")),
                        Arguments.of(
                                "POST",
                                CREATE,
                                "proof too long",
                                replaceText(
                                        claim("0", "null", "null"),
                                        "evidenceText",
                                        "\"" + "가".repeat(2001) + "\"")),
                        Arguments.of(
                                "POST",
                                CREATE,
                                "url too long",
                                replaceText(
                                        claim("0", "null", "null"),
                                        "evidenceUrl",
                                        "\"https://example.com/" + "a".repeat(2000) + "\"")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "note too long",
                                replaceText(
                                        event("0", "null"),
                                        "note",
                                        "\"" + "가".repeat(1001) + "\"")));

        return Stream.of(integers, identifiers, required, boundaries).flatMap(stream -> stream);
    }

    static Stream<Arguments> acceptedBodies() {
        return Stream.of(
                Arguments.of("POST", CREATE, "zero break", claim("0", "null", "null")),
                Arguments.of("POST", CREATE, "maximum break", claim("1439", "null", "null")),
                Arguments.of(
                        "PUT",
                        UPDATE,
                        "maximum version and previous id",
                        claim("0", "9223372036854775807", "2147483647")),
                Arguments.of("POST", MEMBER_EVENT, "unused source null", event("0", "null")),
                Arguments.of(
                        "POST",
                        ADMIN_EVENT,
                        "large source",
                        event("2147483647", "9223372036854775807")),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "optional submit note",
                        replaceText(event("0", "null"), "note", "null")),
                Arguments.of(
                        "POST",
                        CREATE,
                        "optional URL",
                        replaceText(claim("0", "null", "null"), "evidenceUrl", "null")));
    }

    private static String claim(String rest, String previous, String version) {
        return "{\"activityTitle\":\"모임 환경 정비\",\"description\":\"활동 내용을 기록합니다.\",\"startsAt\":\"2001-09-01T09:00\",\"endsAt\":\"2001-09-02T09:00\","
                + "\"evidenceText\":\"참여 활동 증빙 내용\",\"evidenceUrl\":\"https://example.com/proof\",\"breakMinutes\":"
                + rest
                + ",\"previousClaimId\":"
                + previous
                + ",\"expectedVersion\":"
                + version
                + "}";
    }

    private static String event(String version, String source) {
        return "{\"operationKey\":\"03d281fb-5b3f-4fa7-bcc6-e7442f8a49f6\",\"actionCode\":\"SUBMIT\",\"expectedVersion\":"
                + version
                + ",\"sourceEventId\":"
                + source
                + ",\"note\":\"처리 사유\"}";
    }

    private static String replaceText(String body, String field, String token) {
        return body.replaceFirst("\"" + field + "\":\"[^\"]*\"", "\"" + field + "\":" + token);
    }
}
