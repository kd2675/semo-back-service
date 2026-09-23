package semo.back.service.feature.locker.act;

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
class LockerInputContractIntegrationTest {
    private static final String CREATE = "admin/more/lockers/resources";
    private static final String UPDATE = CREATE + "/1";
    private static final String MEMBER_REQUEST = "more/lockers/allocations";
    private static final String MEMBER_EVENT = MEMBER_REQUEST + "/1/events";
    private static final String ADMIN_EVENT = "admin/" + MEMBER_EVENT;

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
                                .header("X-User-Key", "lockers-input-contract-user")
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
                                .header("X-User-Key", "lockers-input-contract-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "more/lockers",
                "admin/more/lockers",
                "more/lockers/allocations/1",
                "admin/more/lockers/allocations/1",
                "admin/more/lockers/resources/1"
            })
    void privateGet_accessDenied_preservesNoStoreHeader(String endpoint) throws Exception {
        mvc.perform(
                        get("/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "lockers-input-contract-user")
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
                                                        "PUT",
                                                        UPDATE,
                                                        "version=" + token,
                                                        resource(token, "true")),
                                                Arguments.of(
                                                        "POST",
                                                        MEMBER_EVENT,
                                                        "version=" + token,
                                                        event(token, "1", "null", "null")),
                                                Arguments.of(
                                                        "POST",
                                                        ADMIN_EVENT,
                                                        "resourceVersion=" + token,
                                                        event("0", "1", "1", token))));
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
                                                        "source=" + token,
                                                        event("0", token, "null", "null")),
                                                Arguments.of(
                                                        "POST",
                                                        ADMIN_EVENT,
                                                        "resource=" + token,
                                                        event("0", "1", token, "0"))));
        var booleans =
                List.of("1", "0", "1.0", "\"true\"", "\"false\"", "[]", "{}", "null").stream()
                        .map(
                                token ->
                                        Arguments.of(
                                                "POST",
                                                CREATE,
                                                "active=" + token,
                                                resource("null", token)));
        var required =
                Stream.of("resourceLabel", "pickupInstructions")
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
                                                                                resource(
                                                                                        "null",
                                                                                        "true"),
                                                                                field,
                                                                                token))));
        var reasons =
                Stream.of("\"\"", "null", "\"" + "가".repeat(1001) + "\"")
                        .flatMap(
                                token ->
                                        Stream.of(
                                                Arguments.of(
                                                        "POST",
                                                        MEMBER_REQUEST,
                                                        "request note=" + token,
                                                        replaceText(requestBody(), "note", token)),
                                                Arguments.of(
                                                        "POST",
                                                        MEMBER_EVENT,
                                                        "command note=" + token,
                                                        replaceText(
                                                                event("0", "1", "null", "null"),
                                                                "note",
                                                                token))));
        var boundaries =
                Stream.of(
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "version null",
                                event("null", "1", "null", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "source null",
                                event("0", "null", "null", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_REQUEST,
                                "operation missing",
                                replaceText(requestBody(), "operationKey", "null")),
                        Arguments.of(
                                "POST",
                                ADMIN_EVENT,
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
                                CREATE,
                                "label too long",
                                replaceText(
                                        resource("null", "true"),
                                        "resourceLabel",
                                        "\"" + "가".repeat(81) + "\"")),
                        Arguments.of(
                                "POST",
                                CREATE,
                                "location too long",
                                replaceText(
                                        resource("null", "true"),
                                        "location",
                                        "\"" + "가".repeat(201) + "\"")),
                        Arguments.of(
                                "POST",
                                CREATE,
                                "description too long",
                                replaceText(
                                        resource("null", "true"),
                                        "description",
                                        "\"" + "가".repeat(2001) + "\"")),
                        Arguments.of(
                                "POST",
                                CREATE,
                                "instructions too long",
                                replaceText(
                                        resource("null", "true"),
                                        "pickupInstructions",
                                        "\"" + "가".repeat(2001) + "\"")));

        return Stream.of(integers, identifiers, booleans, required, reasons, boundaries)
                .flatMap(stream -> stream);
    }

    static Stream<Arguments> acceptedBodies() {
        return Stream.of(
                Arguments.of("POST", CREATE, "new active resource", resource("null", "true")),
                Arguments.of("POST", CREATE, "new inactive resource", resource("null", "false")),
                Arguments.of("PUT", UPDATE, "maximum version", resource("2147483647", "true")),
                Arguments.of("POST", MEMBER_REQUEST, "request note", requestBody()),
                Arguments.of(
                        "POST", "admin/" + MEMBER_REQUEST, "admin request note", requestBody()),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "unused resource nullable",
                        event("0", "1", "null", "null")),
                Arguments.of(
                        "POST",
                        ADMIN_EVENT,
                        "maximum source and version",
                        event("2147483647", "9223372036854775807", "null", "null")),
                Arguments.of(
                        "POST",
                        CREATE,
                        "optional text nullable",
                        replaceText(
                                replaceText(resource("null", "true"), "description", "null"),
                                "location",
                                "null")));
    }

    private static String resource(String version, String active) {
        return "{\"resourceLabel\":\"A-01\",\"location\":\"동아리실 입구\",\"description\":\"공용 사물함\","
                + "\"pickupInstructions\":\"운영자에게 열쇠를 받고 반환 시 비움을 확인받으세요.\",\"active\":"
                + active
                + ",\"expectedVersion\":"
                + version
                + "}";
    }

    private static String requestBody() {
        return "{\"operationKey\":\"03d281fb-5b3f-4fa7-bcc6-e7442f8a49f6\",\"note\":\"활동 물품 보관이 필요합니다.\"}";
    }

    private static String event(
            String version, String source, String resource, String resourceVersion) {
        return "{\"operationKey\":\"03d281fb-5b3f-4fa7-bcc6-e7442f8a49f6\",\"actionCode\":\"CANCEL_REQUEST\",\"expectedVersion\":"
                + version
                + ",\"sourceEventId\":"
                + source
                + ",\"resourceId\":"
                + resource
                + ",\"expectedResourceVersion\":"
                + resourceVersion
                + ",\"proposedEndsOn\":null,\"requestedEndsOn\":null,\"note\":\"처리 사유\"}";
    }

    private static String replaceText(String body, String field, String token) {
        return body.replaceFirst("\"" + field + "\":\"[^\"]*\"", "\"" + field + "\":" + token);
    }
}
