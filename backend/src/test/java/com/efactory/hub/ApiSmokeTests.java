package com.efactory.hub;

import com.efactory.hub.iam.RoleCatalogue;
import com.efactory.hub.notification.internal.EmailChannel;
import com.efactory.hub.notification.internal.SmsChannel;
import com.efactory.hub.shared.verification.TaxIdVerifier;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Starts the whole application against the local factoryhub_test database and Redis, and checks
 * migrations, public and protected endpoints, the role catalogue and the developer token round trip.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"local", "test"})
class ApiSmokeTests {

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    RoleCatalogue catalogue;

    @Autowired
    TaxIdVerifier taxIdVerifier;

    @Autowired
    EmailChannel emailChannel;

    @Autowired
    SmsChannel smsChannel;

    @BeforeAll
    static void resetTestDatabase(@Autowired Flyway flyway) {
        flyway.clean();
        flyway.migrate();
    }

    @Test
    void migrationsCreateOneSchemaPerModuleAndTheOutbox() {
        List<String> schemas = jdbc.queryForList(
                "select schema_name from information_schema.schemata", String.class);
        assertThat(schemas).contains("iam", "customer", "vendor", "field_audit", "rfq", "anon", "quote", "orders",
                "prod", "quality", "logistics", "finance", "docs", "wf", "notify", "report", "audit_log");
        Integer outbox = jdbc.queryForObject(
                "select count(*) from information_schema.tables where table_schema = 'wf' and table_name = 'event_publication'",
                Integer.class);
        assertThat(outbox).isEqualTo(1);
    }

    @Test
    void localProfileUsesFakeProviders() {
        assertThat(taxIdVerifier.getClass().getSimpleName()).isEqualTo("FakeTaxIdVerifier");
        assertThat(emailChannel.getClass().getSimpleName()).isEqualTo("FakeEmailChannel");
        assertThat(smsChannel.getClass().getSimpleName()).isEqualTo("FakeSmsChannel");
    }

    @Test
    void healthAndApiDocsArePublic() throws Exception {
        mvc.perform(get("/actuator/health")).andExpect(status().isOk());
        mvc.perform(get("/v3/api-docs")).andExpect(status().isOk());
    }

    @Test
    void rolesNeedAToken() throws Exception {
        mvc.perform(get("/api/v1/roles")).andExpect(status().isUnauthorized());
    }

    @Test
    void staffSeeTheWholeCatalogueAndWhatTheyMayGrant() throws Exception {
        mvc.perform(get("/api/v1/roles").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_FACTORY_HUB_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(catalogue.all().size())))
                .andExpect(jsonPath("$[?(@.code == 'FACTORY_HUB_SALES')].grantable").value(hasItem(true)))
                .andExpect(jsonPath("$[?(@.code == 'FACTORY_HUB_ADMIN')].grantable").value(hasItem(false)));
    }

    @Test
    void customersSeeOnlyCustomerRoles() throws Exception {
        mvc.perform(get("/api/v1/roles").with(jwt().authorities(new SimpleGrantedAuthority("ROLE_CUSTOMER_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].audience").value(not(hasItem("FACTORY_HUB"))))
                .andExpect(jsonPath("$[*].audience").value(not(hasItem("VENDOR"))))
                .andExpect(jsonPath("$[?(@.code == 'CUSTOMER_USER')].grantable").value(hasItem(true)));
    }

    @Test
    void developerTokenIsAcceptedByTheApi() throws Exception {
        MvcResult result = mvc.perform(post("/api/v1/auth/dev-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"VENDOR_SUPER_ADMIN\"],\"tenantId\":\"EFG-VND-0001\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.tenantId").value("EFG-VND-0001"))
                .andReturn();
        String token = com.jayway.jsonpath.JsonPath.read(result.getResponse().getContentAsString(), "$.accessToken");

        mvc.perform(get("/api/v1/roles").header("Authorization", "Bearer " + token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].audience").value(not(hasItem("CUSTOMER"))));
    }

    @Test
    void developerTokenRejectsBadRequestsWithProblemCodes() throws Exception {
        mvc.perform(post("/api/v1/auth/dev-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"CUSTOMER_ADMIN\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TENANT_REQUIRED"));
        mvc.perform(post("/api/v1/auth/dev-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"roles\":[\"NOPE\"]}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ROLE_UNKNOWN"));
    }
}
