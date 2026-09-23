package semo.back.service.feature.benefit.act;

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
class BenefitInputContractIntegrationTest {
    private static final String CREATE = "admin/more/benefits/benefits";
    private static final String UPDATE = "admin/more/benefits/benefits/1";
    private static final String MEMBER_EVENT = "more/benefits/benefits/1/events";
    private static final String ADMIN_EVENT = "admin/more/benefits/benefits/1/events";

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
                                .header("X-User-Key", "benefit-input-contract-user")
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
                                .header("X-User-Key", "benefit-input-contract-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isNotFound());
    }

    @ParameterizedTest
    @ValueSource(
            strings = {
                "more/benefits",
                "admin/more/benefits",
                "more/benefits/benefits/1",
                "admin/more/benefits/benefits/1"
            })
    void privateGet_accessDenied_preservesNoStoreHeader(String endpoint) throws Exception {
        mvc.perform(
                        get("/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "benefit-input-contract-user")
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
                                                        "totalQuantity=" + token,
                                                        benefit(token, "1", "null")),
                                                Arguments.of(
                                                        "POST",
                                                        CREATE,
                                                        "perMemberLimit=" + token,
                                                        benefit("10", token, "null")),
                                                Arguments.of(
                                                        "PUT",
                                                        UPDATE,
                                                        "expectedVersion=" + token,
                                                        benefit("10", "1", token)),
                                                Arguments.of(
                                                        "POST",
                                                        MEMBER_EVENT,
                                                        "expectedVersion=" + token,
                                                        event("ISSUE", token, "null", "null"))));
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
                                                        "issuanceId=" + token,
                                                        event(
                                                                "CANCEL_ISSUANCE",
                                                                "0",
                                                                token,
                                                                "null")),
                                                Arguments.of(
                                                        "POST",
                                                        ADMIN_EVENT,
                                                        "redemptionEventId=" + token,
                                                        event(
                                                                "REVERSE_REDEMPTION",
                                                                "0",
                                                                "1",
                                                                token))));
        var required =
                Stream.of("title", "description", "redemptionInstructions", "startsOn", "endsOn")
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
                                                                                benefit(
                                                                                        "1", "1",
                                                                                        "null"),
                                                                                field,
                                                                                token))));
        var boundaries =
                Stream.of(
                        Arguments.of("POST", CREATE, "totalQuantity=0", benefit("0", "1", "null")),
                        Arguments.of(
                                "POST",
                                CREATE,
                                "totalQuantity=1000001",
                                benefit("1000001", "1", "null")),
                        Arguments.of(
                                "POST", CREATE, "totalQuantity=null", benefit("null", "1", "null")),
                        Arguments.of(
                                "POST", CREATE, "perMemberLimit=0", benefit("10", "0", "null")),
                        Arguments.of(
                                "POST",
                                CREATE,
                                "perMemberLimit=101",
                                benefit("200", "101", "null")),
                        Arguments.of(
                                "POST",
                                CREATE,
                                "perMemberLimit=null",
                                benefit("10", "null", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "version null",
                                event("ISSUE", "null", "null", "null")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "note too long",
                                replaceText(
                                        event("ISSUE", "0", "null", "null"),
                                        "note",
                                        "\"" + "가".repeat(1001) + "\"")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "action blank",
                                replaceText(
                                        event("ISSUE", "0", "null", "null"), "actionCode", "\"\"")),
                        Arguments.of(
                                "POST",
                                MEMBER_EVENT,
                                "operation missing",
                                replaceText(
                                        event("ISSUE", "0", "null", "null"),
                                        "operationKey",
                                        "null")));

        return Stream.of(integers, identifiers, required, boundaries).flatMap(stream -> stream);
    }

    static Stream<Arguments> acceptedBodies() {
        return Stream.of(
                Arguments.of("POST", CREATE, "minimum quantity", benefit("1", "1", "null")),
                Arguments.of("POST", CREATE, "maximum quantity", benefit("1000000", "100", "null")),
                Arguments.of("PUT", UPDATE, "maximum version", benefit("2", "1", "2147483647")),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "unused nullable targets",
                        event("ISSUE", "0", "null", "null")),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "optional issue note",
                        replaceText(event("ISSUE", "0", "null", "null"), "note", "null")),
                Arguments.of(
                        "POST",
                        ADMIN_EVENT,
                        "optional redeem note",
                        replaceText(event("REDEEM", "0", "1", "null"), "note", "\"\"")),
                Arguments.of(
                        "POST",
                        MEMBER_EVENT,
                        "long issuance",
                        event("CANCEL_ISSUANCE", "0", "2147483648", "null")),
                Arguments.of(
                        "POST",
                        ADMIN_EVENT,
                        "maximum long event",
                        event(
                                "REVERSE_REDEMPTION",
                                "2147483647",
                                "2147483648",
                                "9223372036854775807")));
    }

    private static String benefit(String total, String member, String version) {
        return "{\"title\":\"회원 장비 점검 혜택\",\"description\":\"회원에게 무료 점검을 제공합니다.\",\"redemptionInstructions\":\"운영자에게 발급 내역을 보여주세요.\","
                + "\"startsOn\":\"2099-09-01\",\"endsOn\":\"2099-09-30\",\"totalQuantity\":"
                + total
                + ",\"perMemberLimit\":"
                + member
                + ",\"expectedVersion\":"
                + version
                + "}";
    }

    private static String event(String action, String version, String issuance, String redemption) {
        return "{\"operationKey\":\"03d281fb-5b3f-4fa7-bcc6-e7442f8a49f6\",\"actionCode\":\""
                + action
                + "\",\"expectedVersion\":"
                + version
                + ",\"issuanceId\":"
                + issuance
                + ",\"redemptionEventId\":"
                + redemption
                + ",\"note\":\"처리 사유\"}";
    }

    private static String replaceText(String body, String field, String token) {
        return body.replaceFirst("\"" + field + "\":\"[^\"]*\"", "\"" + field + "\":" + token);
    }
}
