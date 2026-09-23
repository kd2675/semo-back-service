package semo.back.service.feature.duty.act;

import java.util.List;
import java.util.stream.Stream;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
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

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class DutyInputContractIntegrationTest {
    private static final String CREATE = "admin/more/duties/shifts";
    private static final String UPDATE = "admin/more/duties/shifts/1";
    private static final String MEMBER_EVENT = "more/duties/shifts/1/events";
    private static final String ADMIN_EVENT = "admin/more/duties/shifts/1/events";
    private static final String OPERATION_KEY = "07bf447e-069b-49e9-ac52-3cd7be033095";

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
            String method, String endpoint, String description, String body) throws Exception {
        // This user has no membership. A silently coerced body would reach service access and
        // return404.
        mvc.perform(
                        request(HttpMethod.valueOf(method), "/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "duty-input-contract-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    @ParameterizedTest(name = "{0} {1}: {2}")
    @MethodSource("acceptedBindingBodies")
    void input_validIntegerBoundariesAndNullableTargets_reachesMembershipLookup(
            String method, String endpoint, String description, String body) throws Exception {
        // The404 proves parsing/bean validation accepted the body; no club/member fixture is
        // created.
        mvc.perform(
                        request(HttpMethod.valueOf(method), "/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "duty-input-contract-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isNotFound());
    }

    static Stream<Arguments> invalidBodies() {
        Stream<Arguments> integerTokens =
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
                                                        "capacity=" + token,
                                                        shiftBody(token, "null")),
                                                Arguments.of(
                                                        "PUT",
                                                        UPDATE,
                                                        "expectedVersion=" + token,
                                                        shiftBody("2", token)),
                                                Arguments.of(
                                                        "POST",
                                                        MEMBER_EVENT,
                                                        "expectedVersion=" + token,
                                                        eventBody(
                                                                "APPLY", token, "null", "null"))));

        // Identifiers are Long:2147483648 is valid and only values beyond signed64-bit range
        // overflow.
        Stream<Arguments> identifierTokens =
                List.of(
                                "1.5",
                                "1.0",
                                "1e2",
                                "\"2\"",
                                "true",
                                "[]",
                                "{}",
                                "9223372036854775808",
                                "-9223372036854775809")
                        .stream()
                        .flatMap(
                                token ->
                                        Stream.of(
                                                Arguments.of(
                                                        "POST",
                                                        ADMIN_EVENT,
                                                        "requestId=" + token,
                                                        eventBody("APPROVE", "0", token, "null")),
                                                Arguments.of(
                                                        "POST",
                                                        MEMBER_EVENT,
                                                        "assignmentId=" + token,
                                                        eventBody(
                                                                "REQUEST_REPLACEMENT",
                                                                "0",
                                                                "null",
                                                                token))));

        Stream<Arguments> requiredMetadata =
                Stream.of("title", "instructions", "startsAt", "endsAt")
                        .flatMap(
                                field ->
                                        Stream.of("\"\"", "null")
                                                .map(
                                                        token ->
                                                                Arguments.of(
                                                                        "POST",
                                                                        CREATE,
                                                                        field + "=" + token,
                                                                        replaceField(
                                                                                shiftBody(
                                                                                        "2",
                                                                                        "null"),
                                                                                field,
                                                                                token))));

        Stream<Arguments> boundariesAndRequiredEvent =
                Stream.of(
                        Arguments.of("POST", CREATE, "capacity=0", shiftBody("0", "null")),
                        Arguments.of("POST", CREATE, "capacity=51", shiftBody("51", "null")),
                        Arguments.of("POST", CREATE, "capacity=null", shiftBody("null", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "expectedVersion=null",
                                eventBody("APPLY", "null", "null", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "blank note",
                                replaceField(
                                        eventBody("APPLY", "0", "null", "null"),
                                        "note",
                                        "\"   \"")),
                        Arguments.of(
                                "POST",
                                ADMIN_EVENT,
                                "null note",
                                replaceField(
                                        eventBody("CANCEL_SHIFT", "0", "null", "null"),
                                        "note",
                                        "null")));

        return Stream.of(
                        integerTokens,
                        identifierTokens,
                        requiredMetadata,
                        boundariesAndRequiredEvent)
                .flatMap(stream -> stream);
    }

    static Stream<Arguments> acceptedBindingBodies() {
        return Stream.of(
                Arguments.of(
                        "POST",
                        CREATE,
                        "minimum capacity and nullable create version",
                        shiftBody("1", "null")),
                Arguments.of("POST", CREATE, "maximum capacity", shiftBody("50", "null")),
                Arguments.of(
                        "PUT", UPDATE, "maximum integer version", shiftBody("2", "2147483647")),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "nullable unused target IDs",
                        eventBody("APPLY", "0", "null", "null")),
                Arguments.of(
                        "POST",
                        ADMIN_EVENT,
                        "maximum integer event version",
                        eventBody("COMPLETE_SHIFT", "2147483647", "null", "null")),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "request ID above integer range",
                        eventBody("OFFER_REPLACEMENT", "0", "2147483648", "null")),
                Arguments.of(
                        "POST",
                        ADMIN_EVENT,
                        "maximum long request ID",
                        eventBody("APPROVE", "0", "9223372036854775807", "null")),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "maximum long assignment ID",
                        eventBody("REQUEST_REPLACEMENT", "0", "null", "9223372036854775807")));
    }

    private static String shiftBody(String capacity, String expectedVersion) {
        return "{\"title\":\"청소 당번\",\"location\":\"동아리방\",\"instructions\":\"문 잠금 확인\","
                + "\"startsAt\":\"2099-09-10T10:00\",\"endsAt\":\"2099-09-10T12:00\","
                + "\"capacity\":"
                + capacity
                + ",\"expectedVersion\":"
                + expectedVersion
                + "}";
    }

    private static String eventBody(
            String action, String expectedVersion, String requestId, String assignmentId) {
        return "{\"operationKey\":\""
                + OPERATION_KEY
                + "\",\"actionCode\":\""
                + action
                + "\","
                + "\"expectedVersion\":"
                + expectedVersion
                + ",\"requestId\":"
                + requestId
                + ",\"assignmentId\":"
                + assignmentId
                + ",\"note\":\"처리 사유\"}";
    }

    private static String replaceField(String body, String field, String token) {
        return body.replaceFirst("\"" + field + "\":\"[^\"]*\"", "\"" + field + "\":" + token);
    }
}
