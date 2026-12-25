package com.efactory.hub.shared.persistence;

import com.efactory.hub.shared.security.CurrentActor;
import org.springframework.beans.factory.config.BeanPostProcessor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.jdbc.datasource.DelegatingDataSource;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.SQLException;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Tenant isolation in the database (ST-28.3, D-63). Every connection the API takes from the pool switches to the
 * role {@code factoryhub.database.app-role} (default factoryhub_app), to which the row-level security policies
 * apply, and is tagged with who is asking:
 * <ul>
 * <li>a customer or vendor user: {@code app.tenant_id} = their company, {@code app.all_tenants} = off, so the
 * database returns only their company's rows (and of the other side only what the process needs);</li>
 * <li>staff, sign-in and registration, scheduled jobs and event listeners: {@code app.all_tenants} = on; the
 * application's own permission checks apply as before.</li>
 * </ul>
 * Flyway resets the role on its connections ({@code spring.flyway.init-sqls}) so migrations run as the owner.
 * A blank app-role turns the switch off (tags are still set).
 */
@Configuration(proxyBeanMethods = false)
class TenantConnections {

    private static final Set<String> COMPANY_AUDIENCES = Set.of("CUSTOMER", "VENDOR", "EXTERNAL");

    @Bean
    static BeanPostProcessor tenantAwareDataSource(Environment environment) {
        String role = environment.getProperty("factoryhub.database.app-role", "factoryhub_app").trim();
        return new BeanPostProcessor() {
            @Override
            public Object postProcessAfterInitialization(Object bean, String beanName) {
                if (bean instanceof DataSource dataSource && !(bean instanceof TenantAwareDataSource)) {
                    return new TenantAwareDataSource(dataSource, role);
                }
                return bean;
            }
        };
    }

    /** Who is asking, as the database sees it: a company, or every company (staff and system). */
    record Scope(UUID tenantId, boolean allTenants) {

        static Scope current() {
            Optional<String> audience = CurrentActor.audience();
            if (audience.isPresent() && COMPANY_AUDIENCES.contains(audience.get())) {
                return new Scope(CurrentActor.tenantId().orElse(null), false);
            }
            return new Scope(null, true);
        }
    }

    static final class TenantAwareDataSource extends DelegatingDataSource {

        private final String role;

        TenantAwareDataSource(DataSource target, String role) {
            super(target);
            this.role = role;
        }

        @Override
        public Connection getConnection() throws SQLException {
            return tag(super.getConnection());
        }

        @Override
        public Connection getConnection(String username, String password) throws SQLException {
            return tag(super.getConnection(username, password));
        }

        private Connection tag(Connection connection) throws SQLException {
            Scope scope = Scope.current();
            String sql = role.isEmpty()
                    ? "select set_config('app.tenant_id', ?, false), set_config('app.all_tenants', ?, false)"
                    : "select set_config('app.tenant_id', ?, false), set_config('app.all_tenants', ?, false), "
                            + "set_config('role', ?, false)";
            try (PreparedStatement statement = connection.prepareStatement(sql)) {
                statement.setString(1, scope.tenantId() == null ? "" : scope.tenantId().toString());
                statement.setString(2, scope.allTenants() ? "on" : "off");
                if (!role.isEmpty()) {
                    statement.setString(3, role);
                }
                statement.execute();
            } catch (SQLException | RuntimeException failure) {
                connection.close();
                throw failure;
            }
            return connection;
        }
    }
}
