package semo.back.service.feature.sponsorship.act;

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
class SponsorshipInputContractIntegrationTest {
    private static final String CREATE = "admin/more/sponsorships/agreements";
    private static final String UPDATE = CREATE + "/1";
    private static final String OBLIGATION = UPDATE + "/obligations";
    private static final String MEMBER_EVENT = "more/sponsorships/agreements/1/events";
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
                                .header("X-User-Key", "sponsorship-input-contract-user")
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
                                .header("X-User-Key", "sponsorship-input-contract-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "more/sponsorships",
                "admin/more/sponsorships",
                "more/sponsorships/agreements/1",
                "admin/more/sponsorships/agreements/1",
                "admin/more/sponsorships/members"
            })
    void privateGet_accessDenied_preservesNoStoreHeader(String endpoint) throws Exception {
        mvc.perform(
                        get("/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "sponsorship-input-contract-user")
                                .header("X-User-Role", "USER"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", "no-store"));
    }

    static Stream<Arguments> invalidBodies() {
        var versions =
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
                                                        UPDATE,
                                                        "version=" + token,
                                                        agreement("false", "null", token)),
                                                Arguments.of(
                                                        "POST",
                                                        OBLIGATION,
                                                        "version=" + token,
                                                        obligation("1", token)),
                                                Arguments.of(
                                                        "POST",
                                                        MEMBER_EVENT,
                                                        "version=" + token,
                                                        event(token, "1", "null", "null"))));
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
                                                        agreement("true", token, "null")),
                                                Arguments.of(
                                                        "POST",
                                                        OBLIGATION,
                                                        "assignee=" + token,
                                                        obligation(token, "0")),
                                                Arguments.of(
                                                        "POST",
                                                        MEMBER_EVENT,
                                                        "obligation=" + token,
                                                        event("0", token, "null", "null")),
                                                Arguments.of(
                                                        "POST",
                                                        ADMIN_EVENT,
                                                        "assignee=" + token,
                                                        event("0", "1", token, "null")),
                                                Arguments.of(
                                                        "POST",
                                                        ADMIN_EVENT,
                                                        "source=" + token,
                                                        event("0", "1", "null", token))));
        var booleans =
                Stream.of("\"true\"", "\"false\"", "1", "0", "[]", "{}", "null")
                        .map(
                                token ->
                                        Arguments.of(
                                                "POST",
                                                CREATE,
                                                "exclusive=" + token,
                                                agreement(token, "null", "null")));
        var requiredAgreement =
                Stream.of(
                                "partnerName",
                                "title",
                                "publicSummary",
                                "terms",
                                "startsOn",
                                "endsOn",
                                "scopeCode")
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
                                                                                agreement(
                                                                                        "false",
                                                                                        "null",
                                                                                        "null"),
                                                                                field,
                                                                                token))));
        var requiredObligation =
                Stream.of("partyCode", "title", "description", "dueOn")
                        .map(
                                field ->
                                        Arguments.of(
                                                "POST",
                                                OBLIGATION,
                                                field + "=null",
                                                replaceText(obligation("1", "0"), field, "null")));
        var boundaries =
                Stream.of(
                        Arguments.of("POST", OBLIGATION, "assignee null", obligation("null", "0")),
                        Arguments.of("POST", OBLIGATION, "version null", obligation("1", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "version null",
                                event("null", "1", "null", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "operation missing",
                                replaceText(
                                        event("0", "1", "null", "null"), "operationKey", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "action blank",
                                replaceText(event("0", "1", "null", "null"), "actionCode", "\"\"")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "proof too long",
                                replaceText(
                                        event("0", "1", "null", "null"),
                                        "evidenceText",
                                        "\"" + "가".repeat(2001) + "\"")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "url too long",
                                replaceText(
                                        event("0", "1", "null", "null"),
                                        "evidenceUrl",
                                        "\"https://example.com/" + "a".repeat(2000) + "\"")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "note too long",
                                replaceText(
                                        event("0", "1", "null", "null"),
                                        "note",
                                        "\"" + "가".repeat(1001) + "\"")));

        return Stream.of(
                        versions,
                        identifiers,
                        booleans,
                        requiredAgreement,
                        requiredObligation,
                        boundaries)
                .flatMap(stream -> stream);
    }

    static Stream<Arguments> acceptedBodies() {
        return Stream.of(
                Arguments.of(
                        "POST", CREATE, "nonexclusive draft", agreement("false", "null", "null")),
                Arguments.of(
                        "POST",
                        CREATE,
                        "exclusive renewal large id",
                        agreement("true", "2147483648", "null")),
                Arguments.of(
                        "PUT",
                        UPDATE,
                        "maximum version and id",
                        agreement("false", "9223372036854775807", "2147483647")),
                Arguments.of("POST", OBLIGATION, "positive assignee", obligation("1", "0")),
                Arguments.of(
                        "PUT",
                        OBLIGATION + "/1",
                        "maximum assignee",
                        obligation("9223372036854775807", "2147483647")),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "unused nullable targets",
                        event("0", "1", "null", "null")),
                Arguments.of(
                        "POST",
                        ADMIN_EVENT,
                        "large source",
                        event("2147483647", "2147483648", "null", "9223372036854775807")),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "optional note",
                        replaceText(event("0", "1", "null", "null"), "note", "null")));
    }

    private static String agreement(String exclusive, String previous, String version) {
        return "{\"partnerName\":\"지역 파트너\",\"title\":\"장비 협력\",\"publicSummary\":\"장비를 함께 지원합니다.\",\"terms\":\"내부 협력 조건\","
                + "\"startsOn\":\"2099-09-01\",\"endsOn\":\"2099-09-30\",\"scopeCode\":\"EQUIPMENT\",\"exclusive\":"
                + exclusive
                + ",\"previousAgreementId\":"
                + previous
                + ",\"expectedVersion\":"
                + version
                + "}";
    }

    private static String obligation(String assignee, String version) {
        return "{\"partyCode\":\"CLUB\",\"title\":\"협력 안내\",\"description\":\"담당자 운영 내용\",\"dueOn\":\"2099-09-15\",\"assigneeProfileId\":"
                + assignee
                + ",\"expectedVersion\":"
                + version
                + "}";
    }

    private static String event(String version, String obligation, String assignee, String source) {
        return "{\"operationKey\":\"03d281fb-5b3f-4fa7-bcc6-e7442f8a49f6\",\"actionCode\":\"SUBMIT_PROOF\",\"expectedVersion\":"
                + version
                + ",\"obligationId\":"
                + obligation
                + ",\"assigneeProfileId\":"
                + assignee
                + ",\"sourceEventId\":"
                + source
                + ",\"evidenceText\":\"안내 완료 증빙\",\"evidenceUrl\":\"https://example.com/proof\",\"note\":\"처리 사유\"}";
    }

    private static String replaceText(String body, String field, String token) {
        return body.replaceFirst("\"" + field + "\":\"[^\"]*\"", "\"" + field + "\":" + token);
    }
}
