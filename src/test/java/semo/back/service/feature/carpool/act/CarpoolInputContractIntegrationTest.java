package semo.back.service.feature.carpool.act;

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
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest
@ActiveProfiles("test")
class CarpoolInputContractIntegrationTest {
    private static final String CREATE = "more/carpool/rides";
    private static final String UPDATE = "more/carpool/rides/1";
    private static final String MEMBER_EVENT = "more/carpool/rides/1/events";
    private static final String ADMIN_EVENT = "admin/more/carpool/rides/1/events";
    private static final String OPERATION_KEY = "07678fe7-28d3-4f2d-829d-646f79c0caa1";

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
        // This identity has no membership. Silent coercion would reach access lookup and return404.
        mvc.perform(
                        request(HttpMethod.valueOf(method), "/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "carpool-input-contract-user")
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
        mvc.perform(
                        request(HttpMethod.valueOf(method), "/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "carpool-input-contract-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(strings = {"more/carpool/rides/1/meeting", "admin/more/carpool/rides/1/meeting"})
    void meeting_membershipLookupDenied_preservesNoStoreHeader(String endpoint) throws Exception {
        mvc.perform(
                        get("/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "carpool-input-contract-user")
                                .header("X-User-Role", "USER"))
                .andExpect(status().isNotFound())
                .andExpect(header().string("Cache-Control", "no-store"));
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
                                                        "passengerSeats=" + token,
                                                        rideBody(token, "null")),
                                                Arguments.of(
                                                        "PUT",
                                                        UPDATE,
                                                        "expectedVersion=" + token,
                                                        rideBody("2", token)),
                                                Arguments.of(
                                                        "POST",
                                                        MEMBER_EVENT,
                                                        "expectedVersion=" + token,
                                                        eventBody("APPLY", token, "null"))));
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
                                "-9223372036854775809",
                                "0",
                                "-1")
                        .stream()
                        .flatMap(
                                token ->
                                        Stream.of(
                                                Arguments.of(
                                                        "POST",
                                                        ADMIN_EVENT,
                                                        "requestId=" + token,
                                                        eventBody("REJECT", "0", token)),
                                                Arguments.of(
                                                        "POST",
                                                        MEMBER_EVENT,
                                                        "requestId=" + token,
                                                        eventBody("APPROVE", "0", token))));
        Stream<Arguments> requiredMetadata =
                Stream.of(
                                "title",
                                "originArea",
                                "destinationArea",
                                "instructions",
                                "meetingDetails",
                                "departsAt",
                                "arrivesAt")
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
                                                                                rideBody(
                                                                                        "2",
                                                                                        "null"),
                                                                                field,
                                                                                token))));
        Stream<Arguments> boundariesAndRequiredEvent =
                Stream.of(
                        Arguments.of("POST", CREATE, "passengerSeats=0", rideBody("0", "null")),
                        Arguments.of("POST", CREATE, "passengerSeats=9", rideBody("9", "null")),
                        Arguments.of(
                                "POST", CREATE, "passengerSeats=null", rideBody("null", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "expectedVersion=null",
                                eventBody("APPLY", "null", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "blank note",
                                replaceField(eventBody("APPLY", "0", "null"), "note", "\"   \"")),
                        Arguments.of(
                                "POST",
                                ADMIN_EVENT,
                                "null note",
                                replaceField(
                                        eventBody("CANCEL_RIDE", "0", "null"), "note", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "blank action",
                                replaceField(
                                        eventBody("APPLY", "0", "null"), "actionCode", "\"\"")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "missing operation key",
                                replaceField(
                                        eventBody("APPLY", "0", "null"), "operationKey", "null")));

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
                        "minimum seats and nullable create version",
                        rideBody("1", "null")),
                Arguments.of("POST", CREATE, "maximum seats", rideBody("8", "null")),
                Arguments.of("PUT", UPDATE, "maximum integer version", rideBody("2", "2147483647")),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "nullable unused request ID",
                        eventBody("APPLY", "0", "null")),
                Arguments.of(
                        "POST",
                        ADMIN_EVENT,
                        "maximum integer event version",
                        eventBody("CANCEL_RIDE", "2147483647", "null")),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "request ID above integer range",
                        eventBody("APPROVE", "0", "2147483648")),
                Arguments.of(
                        "POST",
                        ADMIN_EVENT,
                        "maximum long request ID",
                        eventBody("REJECT", "0", "9223372036854775807")));
    }

    private static String rideBody(String seats, String expectedVersion) {
        return "{\"title\":\"주말 운동장 편도 이동\",\"originArea\":\"서울 서쪽\",\"destinationArea\":\"공원 근처\","
                + "\"instructions\":\"편도 이동 안내\",\"meetingDetails\":\"승인자만 확인할 집결 안내\","
                + "\"departsAt\":\"2099-09-10T10:00\",\"arrivesAt\":\"2099-09-10T12:00\","
                + "\"passengerSeats\":"
                + seats
                + ",\"expectedVersion\":"
                + expectedVersion
                + "}";
    }

    private static String eventBody(String action, String expectedVersion, String requestId) {
        return "{\"operationKey\":\""
                + OPERATION_KEY
                + "\",\"actionCode\":\""
                + action
                + "\","
                + "\"expectedVersion\":"
                + expectedVersion
                + ",\"requestId\":"
                + requestId
                + ",\"note\":\"처리 사유\"}";
    }

    private static String replaceField(String body, String field, String token) {
        return body.replaceFirst("\"" + field + "\":\"[^\"]*\"", "\"" + field + "\":" + token);
    }
}
