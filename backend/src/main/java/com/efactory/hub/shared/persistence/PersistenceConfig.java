package com.efactory.hub.shared.persistence;

import com.efactory.hub.shared.security.CurrentActor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.domain.AuditorAware;
import org.springframework.data.jpa.repository.config.EnableJpaAuditing;

import java.util.UUID;

/** Fills created_by / updated_by from the signed-in user (empty for anonymous sign-up and system jobs). */
@Configuration(proxyBeanMethods = false)
@EnableJpaAuditing(auditorAwareRef = "currentAuditor")
class PersistenceConfig {

    @Bean
    AuditorAware<UUID> currentAuditor() {
        return CurrentActor::userId;
    }
}
