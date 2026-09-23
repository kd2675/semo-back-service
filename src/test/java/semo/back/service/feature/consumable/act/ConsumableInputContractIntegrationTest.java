package semo.back.service.feature.consumable.act;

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
class ConsumableInputContractIntegrationTest {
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

    @ParameterizedTest(name = "{0} rejects quantity token {1}")
    @MethodSource("invalidQuantityBodies")
    void quantityInput_nonIntegerOrOutOfRange_returns400BeforeService(
            String endpoint, String value, String body) throws Exception {
        // No membership fixture: accidental JSON coercion reaches the service and returns 403/404,
        // failing this test.
        mvc.perform(
                        post("/api/semo/v1/clubs/1/" + endpoint)
                                .header("X-User-Key", "consumable-input-user")
                                .header("X-User-Role", "USER")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(body))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.success").value(false));
    }

    static Stream<Arguments> invalidQuantityBodies() {
        return List.of("1.5", "1.0", "1e2", "\"2\"", "true", "2147483648", "-1", "1000001").stream()
                .flatMap(
                        value ->
                                Stream.of(
                                        Arguments.of(
                                                "admin/more/consumables/items",
                                                value,
                                                "{\"name\":\"소모품\",\"unit\":\"개\",\"lowStockThreshold\":"
                                                        + value
                                                        + ",\"active\":true}"),
                                        Arguments.of(
                                                "more/consumables/requests",
                                                value,
                                                "{\"itemId\":1,\"quantity\":"
                                                        + value
                                                        + ",\"purpose\":\"행사\"}"),
                                        Arguments.of(
                                                "admin/more/consumables/items/1/movements",
                                                value,
                                                "{\"operationKey\":\"a743b7cd-c243-4e71-aeef-2f5d4861155d\",\"typeCode\":\"RECEIPT\",\"quantity\":"
                                                        + value
                                                        + ",\"reason\":\"입고\"}"),
                                        Arguments.of(
                                                "admin/more/consumables/items/1/movements",
                                                value,
                                                "{\"operationKey\":\"a743b7cd-c243-4e71-aeef-2f5d4861155d\",\"typeCode\":\"ADJUSTMENT\",\"quantity\":1,\"expectedQuantity\":"
                                                        + value
                                                        + ",\"reason\":\"실사\"}")));
    }
}
