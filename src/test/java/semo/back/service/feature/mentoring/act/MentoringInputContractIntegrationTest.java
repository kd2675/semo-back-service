package semo.back.service.feature.mentoring.act;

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
class MentoringInputContractIntegrationTest {
    private static final String CREATE = "admin/more/mentoring/programs";
    private static final String UPDATE = "admin/more/mentoring/programs/1";
    private static final String MEMBER_EVENT = "more/mentoring/programs/1/events";
    private static final String ADMIN_EVENT = "admin/more/mentoring/programs/1/events";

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
    void input_invalidNumericTokenOrRequiredField_returns400BeforeMembershipLookup(
            String method, String endpoint, String label, String body) throws Exception {
        // No membership: coerced malformed tokens would reach access lookup and return404.
        mvc.perform(
                        request(HttpMethod.valueOf(method), "/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "mentoring-input-contract-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isBadRequest());
    }

    @ParameterizedTest(name = "{0} {1}: {2}")
    @MethodSource("acceptedBodies")
    void input_validBoundariesAndUnusedNullTargets_reachesMembershipLookup(
            String method, String endpoint, String label, String body) throws Exception {
        mvc.perform(
                        request(HttpMethod.valueOf(method), "/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "mentoring-input-contract-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "more/mentoring/programs/1",
                "admin/more/mentoring/programs/1",
                "admin/more/mentoring/programs/1/candidates"
            })
    void privateGet_accessDenied_preservesNoStoreHeader(String endpoint) throws Exception {
        mvc.perform(
                        get("/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "mentoring-input-contract-user")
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
                                                        "pairCapacity=" + token,
                                                        program(token, "1", "null")),
                                                Arguments.of(
                                                        "POST",
                                                        CREATE,
                                                        "mentorCapacity=" + token,
                                                        program("10", token, "null")),
                                                Arguments.of(
                                                        "PUT",
                                                        UPDATE,
                                                        "expectedVersion=" + token,
                                                        program("10", "1", token)),
                                                Arguments.of(
                                                        "POST",
                                                        MEMBER_EVENT,
                                                        "expectedVersion=" + token,
                                                        event(
                                                                "ENROLL_MENTOR",
                                                                token,
                                                                "null",
                                                                "null",
                                                                "null",
                                                                "null"))));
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
                                                        MEMBER_EVENT,
                                                        "enrollmentId=" + token,
                                                        event(
                                                                "WITHDRAW",
                                                                "0",
                                                                token,
                                                                "null",
                                                                "null",
                                                                "null")),
                                                Arguments.of(
                                                        "POST",
                                                        ADMIN_EVENT,
                                                        "mentorEnrollmentId=" + token,
                                                        event(
                                                                "PROPOSE_MATCH",
                                                                "0",
                                                                "null",
                                                                token,
                                                                "2",
                                                                "null")),
                                                Arguments.of(
                                                        "POST",
                                                        ADMIN_EVENT,
                                                        "menteeEnrollmentId=" + token,
                                                        event(
                                                                "PROPOSE_MATCH",
                                                                "0",
                                                                "null",
                                                                "1",
                                                                token,
                                                                "null")),
                                                Arguments.of(
                                                        "POST",
                                                        MEMBER_EVENT,
                                                        "matchId=" + token,
                                                        event(
                                                                "ACCEPT_MATCH",
                                                                "0",
                                                                "null",
                                                                "null",
                                                                "null",
                                                                token))));
        var required =
                Stream.of("title", "description")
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
                                                                                program(
                                                                                        "1", "1",
                                                                                        "null"),
                                                                                field,
                                                                                token))));
        var boundaries =
                Stream.of(
                        Arguments.of("POST", CREATE, "pairCapacity=0", program("0", "1", "null")),
                        Arguments.of(
                                "POST", CREATE, "pairCapacity=101", program("101", "1", "null")),
                        Arguments.of(
                                "POST", CREATE, "pairCapacity=null", program("null", "1", "null")),
                        Arguments.of(
                                "POST", CREATE, "mentorCapacity=0", program("10", "0", "null")),
                        Arguments.of(
                                "POST", CREATE, "mentorCapacity=11", program("20", "11", "null")),
                        Arguments.of(
                                "POST",
                                CREATE,
                                "mentorCapacity=null",
                                program("10", "null", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "expectedVersion=null",
                                event("ENROLL_MENTOR", "null", "null", "null", "null", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "note blank",
                                replaceText(
                                        event("ENROLL_MENTOR", "0", "null", "null", "null", "null"),
                                        "note",
                                        "\"   \"")),
                        Arguments.of(
                                "POST",
                                ADMIN_EVENT,
                                "note null",
                                replaceText(
                                        event("CLOSE_PROGRAM", "0", "null", "null", "null", "null"),
                                        "note",
                                        "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "action blank",
                                replaceText(
                                        event("ENROLL_MENTEE", "0", "null", "null", "null", "null"),
                                        "actionCode",
                                        "\"\"")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "operation missing",
                                replaceText(
                                        event("ENROLL_MENTEE", "0", "null", "null", "null", "null"),
                                        "operationKey",
                                        "null")));

        return Stream.of(integers, identifiers, required, boundaries).flatMap(stream -> stream);
    }

    static Stream<Arguments> acceptedBodies() {
        return Stream.of(
                Arguments.of("POST", CREATE, "minimum capacity", program("1", "1", "null")),
                Arguments.of("POST", CREATE, "maximum capacity", program("100", "10", "null")),
                Arguments.of("PUT", UPDATE, "maximum version", program("2", "1", "2147483647")),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "unused nullable targets",
                        event("ENROLL_MENTOR", "0", "null", "null", "null", "null")),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "long enrollment",
                        event("WITHDRAW", "0", "2147483648", "null", "null", "null")),
                Arguments.of(
                        "POST",
                        ADMIN_EVENT,
                        "long mentor and mentee",
                        event(
                                "PROPOSE_MATCH",
                                "0",
                                "null",
                                "2147483648",
                                "9223372036854775807",
                                "null")),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "maximum long match",
                        event(
                                "ACCEPT_MATCH",
                                "2147483647",
                                "null",
                                "null",
                                "null",
                                "9223372036854775807")));
    }

    private static String program(String pairs, String mentors, String version) {
        return "{\"title\":\"새 회원 멘토링\",\"description\":\"함께 배우는 활동 안내\",\"pairCapacity\":"
                + pairs
                + ",\"mentorCapacity\":"
                + mentors
                + ",\"expectedVersion\":"
                + version
                + "}";
    }

    private static String event(
            String action,
            String version,
            String enrollment,
            String mentor,
            String mentee,
            String match) {
        return "{\"operationKey\":\"03d281fb-5b3f-4fa7-bcc6-e7442f8a49f6\",\"actionCode\":\""
                + action
                + "\",\"expectedVersion\":"
                + version
                + ",\"enrollmentId\":"
                + enrollment
                + ",\"mentorEnrollmentId\":"
                + mentor
                + ",\"menteeEnrollmentId\":"
                + mentee
                + ",\"matchId\":"
                + match
                + ",\"note\":\"처리 사유\"}";
    }

    private static String replaceText(String body, String field, String token) {
        return body.replaceFirst("\"" + field + "\":\"[^\"]*\"", "\"" + field + "\":" + token);
    }
}
