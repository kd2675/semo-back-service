package semo.back.service.feature.qualification.act;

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
class QualificationInputContractIntegrationTest {
    private static final String TYPES = "admin/more/qualifications/types";
    private static final String CLAIMS = "more/qualifications/claims";
    private static final String EVENTS = CLAIMS + "/1/events";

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
        // Coercion would proceed to this nonexistent membership and incorrectly return404.
        mvc.perform(
                        request(HttpMethod.valueOf(method), "/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "qualifications-input-contract-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest(name = "{0} {1}: {2}")
    @MethodSource("acceptedBodies")
    void input_validBoundariesAndNullableFields_reachesMembershipLookup(
            String method, String endpoint, String label, String body) throws Exception {
        mvc.perform(
                        request(HttpMethod.valueOf(method), "/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "qualifications-input-contract-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "more/qualifications",
                "admin/more/qualifications",
                "more/qualifications/recognitions",
                "admin/more/qualifications/recognitions",
                "more/qualifications/types",
                "admin/more/qualifications/types",
                "more/qualifications/types/1",
                "admin/more/qualifications/types/1",
                "more/qualifications/claims/1",
                "admin/more/qualifications/claims/1"
            })
    void privateGet_accessDenied_preservesNoStoreHeader(String endpoint) throws Exception {
        mvc.perform(
                        get("/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "qualifications-input-contract-user")
                                .header("X-User-Role", "USER"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    @ParameterizedTest
    @ValueSource(longs = {0, -1})
    void clubIdentifier_nonpositive_returns400BeforeLookup(long clubId) throws Exception {
        mvc.perform(
                        get("/api/semo/v1/clubs/" + clubId + "/more/qualifications/recognitions")
                                .header("X-User-Key", "qualifications-input-contract-user")
                                .header("X-User-Role", "USER"))
                .andExpect(status().isBadRequest())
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
                                                        "PUT",
                                                        TYPES + "/1",
                                                        "version=" + token,
                                                        type(token, "true", "30")),
                                                Arguments.of(
                                                        "PUT",
                                                        CLAIMS + "/1",
                                                        "version=" + token,
                                                        claim("1", "1", "null", token)),
                                                Arguments.of(
                                                        "POST",
                                                        EVENTS,
                                                        "version=" + token,
                                                        event(token, "null")),
                                                Arguments.of(
                                                        "POST",
                                                        TYPES,
                                                        "validity=" + token,
                                                        type("null", "true", token))));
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
                                                        CLAIMS,
                                                        "type=" + token,
                                                        claim(token, "1", "null", "null")),
                                                Arguments.of(
                                                        "POST",
                                                        CLAIMS,
                                                        "criterion=" + token,
                                                        claim("1", token, "null", "null")),
                                                Arguments.of(
                                                        "POST",
                                                        CLAIMS,
                                                        "previous=" + token,
                                                        claim("1", "1", token, "null")),
                                                Arguments.of(
                                                        "POST",
                                                        "admin/" + EVENTS,
                                                        "source=" + token,
                                                        event("0", token))));
        var booleans =
                List.of("1", "0", "1.0", "\"true\"", "\"false\"", "[]", "{}", "null").stream()
                        .map(
                                token ->
                                        Arguments.of(
                                                "POST",
                                                TYPES,
                                                "accepting=" + token,
                                                type("null", token, "null")));
        var required =
                Stream.of("title", "criteriaText")
                        .flatMap(
                                field ->
                                        Stream.of("\"\"", "null")
                                                .map(
                                                        token ->
                                                                Arguments.of(
                                                                        "POST",
                                                                        TYPES,
                                                                        field + "=" + token,
                                                                        replaceText(
                                                                                type(
                                                                                        "null",
                                                                                        "true",
                                                                                        "30"),
                                                                                field,
                                                                                token))));
        var evidence =
                Stream.of("evidenceText", "completedOn")
                        .flatMap(
                                field ->
                                        Stream.of("\"\"", "null")
                                                .map(
                                                        token ->
                                                                Arguments.of(
                                                                        "POST",
                                                                        CLAIMS,
                                                                        field + "=" + token,
                                                                        replaceText(
                                                                                claim(
                                                                                        "1", "1",
                                                                                        "null",
                                                                                        "null"),
                                                                                field,
                                                                                token))));
        var boundaries =
                Stream.of(
                        Arguments.of("POST", TYPES, "duration zero", type("null", "true", "0")),
                        Arguments.of("POST", TYPES, "duration max+1", type("null", "true", "3661")),
                        Arguments.of(
                                "POST", CLAIMS, "type null", claim("null", "1", "null", "null")),
                        Arguments.of(
                                "POST",
                                CLAIMS,
                                "criterion null",
                                claim("1", "null", "null", "null")),
                        Arguments.of("POST", EVENTS, "version null", event("null", "null")),
                        Arguments.of(
                                "POST",
                                EVENTS,
                                "operation missing",
                                replaceText(event("0", "null"), "operationKey", "null")),
                        Arguments.of(
                                "POST",
                                EVENTS,
                                "action blank",
                                replaceText(event("0", "null"), "actionCode", "\"\"")),
                        Arguments.of(
                                "POST",
                                EVENTS,
                                "note too long",
                                replaceText(
                                        event("0", "null"),
                                        "note",
                                        "\"" + "가".repeat(1001) + "\"")),
                        Arguments.of(
                                "POST",
                                TYPES,
                                "title too long",
                                replaceText(
                                        type("null", "true", "30"),
                                        "title",
                                        "\"" + "가".repeat(121) + "\"")),
                        Arguments.of(
                                "POST",
                                TYPES,
                                "description too long",
                                replaceText(
                                        type("null", "true", "30"),
                                        "description",
                                        "\"" + "가".repeat(2001) + "\"")),
                        Arguments.of(
                                "POST",
                                TYPES,
                                "criteria too long",
                                replaceText(
                                        type("null", "true", "30"),
                                        "criteriaText",
                                        "\"" + "가".repeat(4001) + "\"")),
                        Arguments.of(
                                "POST",
                                CLAIMS,
                                "evidence too long",
                                replaceText(
                                        claim("1", "1", "null", "null"),
                                        "evidenceText",
                                        "\"" + "가".repeat(2001) + "\"")),
                        Arguments.of(
                                "POST",
                                CLAIMS,
                                "URL too long",
                                replaceText(
                                        claim("1", "1", "null", "null"),
                                        "evidenceUrl",
                                        "\"https://example.com/" + "a".repeat(2000) + "\"")));

        return Stream.of(integers, identifiers, booleans, required, evidence, boundaries)
                .flatMap(stream -> stream);
    }

    static Stream<Arguments> acceptedBodies() {
        return Stream.of(
                Arguments.of("POST", TYPES, "permanent", type("null", "true", "null")),
                Arguments.of("POST", TYPES, "minimum duration", type("null", "true", "1")),
                Arguments.of(
                        "POST", TYPES, "maximum duration paused", type("null", "false", "3660")),
                Arguments.of(
                        "PUT", TYPES + "/1", "maximum version", type("2147483647", "true", "30")),
                Arguments.of(
                        "POST", CLAIMS, "new claim no parent", claim("1", "1", "null", "null")),
                Arguments.of(
                        "POST",
                        "admin/" + CLAIMS,
                        "own admin claim",
                        claim("1", "1", "null", "null")),
                Arguments.of(
                        "PUT",
                        CLAIMS + "/1",
                        "large identifiers",
                        claim(
                                "9223372036854775807",
                                "9223372036854775807",
                                "9223372036854775807",
                                "2147483647")),
                Arguments.of("POST", EVENTS, "source nullable", event("0", "null")),
                Arguments.of("POST", "admin/" + EVENTS, "source positive", event("0", "1")),
                Arguments.of(
                        "POST",
                        EVENTS,
                        "optional submit note null",
                        replaceText(event("0", "null"), "note", "null")),
                Arguments.of(
                        "POST",
                        TYPES,
                        "optional description null",
                        replaceText(type("null", "true", "null"), "description", "null")),
                Arguments.of(
                        "POST",
                        CLAIMS,
                        "optional URL null",
                        replaceText(claim("1", "1", "null", "null"), "evidenceUrl", "null")));
    }

    private static String type(String version, String accepting, String duration) {
        return "{\"title\":\"활동 준비 교육\",\"description\":\"모임 내부 수료\",\"criteriaText\":\"교육 내용과 실습 이수를 확인합니다.\","
                + "\"validityDays\":"
                + duration
                + ",\"acceptingApplications\":"
                + accepting
                + ",\"expectedVersion\":"
                + version
                + "}";
    }

    private static String claim(String typeId, String criterion, String previous, String version) {
        return "{\"typeId\":"
                + typeId
                + ",\"criterionId\":"
                + criterion
                + ",\"previousClaimId\":"
                + previous
                + ",\"expectedVersion\":"
                + version
                + ",\"completedOn\":\"2026-09-01\",\"evidenceText\":\"교육과 실습을 이수했습니다.\",\"evidenceUrl\":\"https://example.com/proof\"}";
    }

    private static String event(String version, String source) {
        return "{\"operationKey\":\"03d281fb-5b3f-4fa7-bcc6-e7442f8a49f6\",\"actionCode\":\"SUBMIT\",\"expectedVersion\":"
                + version
                + ",\"sourceEventId\":"
                + source
                + ",\"note\":\"제출 확인\"}";
    }

    private static String replaceText(String body, String field, String token) {
        return body.replaceFirst("\"" + field + "\":\"[^\"]*\"", "\"" + field + "\":" + token);
    }
}
