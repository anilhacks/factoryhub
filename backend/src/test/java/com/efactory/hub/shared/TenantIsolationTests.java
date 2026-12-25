package com.efactory.hub.shared;

import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.ConnectionCallback;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;

import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Tenant isolation in the database (ST-28.3, D-63): the API connects as factoryhub_app, and a customer's or a
 * vendor's connection sees only its own company's rows, whatever the application code asks for.
 */
@SpringBootTest
@ActiveProfiles({"local", "test"})
class TenantIsolationTests {

    @Autowired
    JdbcTemplate jdbc;

    @BeforeAll
    static void resetTestDatabase(@Autowired Flyway flyway) {
        flyway.clean();
        flyway.migrate();
    }

    @Test
    void theApiRunsAsTheApplicationRoleWithEveryTenantForStaffAndSystemWork() {
        assertThat(jdbc.queryForObject("select current_user", String.class)).isEqualTo("factoryhub_app");
        assertThat(jdbc.queryForObject("select current_setting('app.all_tenants')", String.class)).isEqualTo("on");
    }

    @Test
    void aCompanySeesOnlyItsOwnRowsAndCannotWriteForAnother() {
        UUID customerA = customer("Isolation A");
        UUID customerB = customer("Isolation B");
        UUID rfqA = rfq(customerA);
        rfq(customerB);
        UUID vendor = vendor();

        assertThat(countAs(customerA, "select count(*) from customer.customer")).isEqualTo(1);
        assertThat(countAs(customerA, "select count(*) from rfq.rfq where customer_id = '" + customerB + "'"))
                .isZero();
        assertThat(countAs(customerA, "select count(*) from rfq.rfq where id = '" + rfqA + "'")).isEqualTo(1);
        assertThat(countAs(customerB, "select count(*) from rfq.rfq where id = '" + rfqA + "'")).isZero();
        assertThat(countAs(vendor, "select count(*) from rfq.rfq where id = '" + rfqA + "'"))
                .as("a vendor not invited to the RFQ").isZero();
        assertThat(countAs(vendor, "select count(*) from customer.customer")).isZero();
        assertThat(countAs(customerA, "select count(*) from vendor.vendor")).isZero();

        assertThatThrownBy(() -> runAs(customerA, "update customer.customer set location = 'x' where id = '"
                + customerB + "'", true))
                .as("an update of another company's row touches nothing").isInstanceOf(AssertionError.class);
        assertThatThrownBy(() -> runAs(customerA, "insert into rfq.rfq (id, source, status, title, company_name,"
                + " customer_id, created_at, updated_at, version) values (gen_random_uuid(), 'PORTAL', 'DRAFT',"
                + " 't', 'c', '" + customerB + "', now(), now(), 0)", false))
                .hasRootCauseInstanceOf(SQLException.class)
                .rootCause().hasMessageContaining("row-level security");
    }

    private long countAs(UUID tenant, String sql) {
        return jdbc.execute((ConnectionCallback<Long>) connection -> {
            scope(connection, tenant);
            try (ResultSet rows = connection.createStatement().executeQuery(sql)) {
                rows.next();
                return rows.getLong(1);
            }
        });
    }

    private void runAs(UUID tenant, String sql, boolean expectRows) {
        jdbc.execute((ConnectionCallback<Void>) connection -> {
            scope(connection, tenant);
            int changed = connection.createStatement().executeUpdate(sql);
            if (expectRows && changed == 0) {
                throw new AssertionError("no rows changed");
            }
            return null;
        });
    }

    private static void scope(java.sql.Connection connection, UUID tenant) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(
                "select set_config('app.tenant_id', ?, false), set_config('app.all_tenants', 'off', false)")) {
            statement.setString(1, tenant.toString());
            statement.execute();
        }
    }

    private UUID customer(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into customer.customer (id, lead_number, company_name, company_name_key, primary_industry,
                    location, status, source, created_at, updated_at, version)
                values (?, ?, ?, lower(?), 'Machinery', 'Pune', 'ACTIVE', 'SELF_REGISTERED', now(), now(), 0)""",
                id, "LEAD-T-" + id.toString().substring(0, 8), name, name);
        return id;
    }

    private UUID rfq(UUID customer) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into rfq.rfq (id, source, status, title, company_name, customer_id, created_at, updated_at,
                    version)
                values (?, 'PORTAL', 'DRAFT', 'Bracket', 'Company', ?, now(), now(), 0)""", id, customer);
        return id;
    }

    private UUID vendor() {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into vendor.vendor (id, company_name, company_name_key, gstin, factory_location, status,
                    source, created_at, updated_at, version)
                values (?, 'Isolation Works', 'isolation works', '27AAAAA0000A1Z5', 'Pune', 'APPROVED', 'SELF_REGISTERED',
                    now(), now(), 0)""", id);
        return id;
    }
}
