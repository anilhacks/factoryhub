package com.efactory.hub.notification.internal;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.mail.javamail.JavaMailSender;

import java.time.Duration;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The SMTP email channel (D-76), used when {@code factoryhub.notification.email.provider} is {@code smtp}. The relay
 * itself (host, port, login, password) is Spring Boot's {@code spring.mail.*}; the password comes only from the
 * environment ({@code FACTORYHUB_SMTP_PASSWORD}).
 */
@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(name = "factoryhub.notification.email.provider", havingValue = "smtp")
class SmtpEmailConfig {

    /** One sender thread: emails go out in order and the relay's rate limit is respected. Waits for queued mail on stop. */
    @Bean(destroyMethod = "close")
    ExecutorService smtpEmailExecutor() {
        return Executors.newSingleThreadExecutor(Thread.ofPlatform().name("smtp-email").daemon().factory());
    }

    @Bean
    SmtpEmailChannel smtpEmailChannel(JavaMailSender mail, @Qualifier("smtpEmailExecutor") ExecutorService executor,
            @Value("${factoryhub.notification.email.from:}") String from,
            @Value("${factoryhub.notification.email.from-name:factoryHub}") String fromName,
            @Value("${factoryhub.notification.email.reply-to:}") String replyTo,
            @Value("${factoryhub.notification.email.redirect-to:}") String redirectTo) {
        return new SmtpEmailChannel(mail, from, fromName, replyTo, redirectTo, executor, Duration.ofSeconds(5));
    }
}
