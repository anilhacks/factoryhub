package com.efactory.hub.shared.scheduling;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/**
 * Runs the platform's scheduled jobs (task escalation, expired uploads). Off with
 * {@code factoryhub.scheduling.enabled=false}, for example in tests that call the jobs directly.
 */
@Configuration(proxyBeanMethods = false)
@EnableScheduling
@ConditionalOnProperty(name = "factoryhub.scheduling.enabled", havingValue = "true", matchIfMissing = true)
class SchedulingConfig {
}
