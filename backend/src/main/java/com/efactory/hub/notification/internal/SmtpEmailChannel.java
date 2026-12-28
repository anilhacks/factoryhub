package com.efactory.hub.notification.internal;

import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.Executor;

/**
 * Sends email through an SMTP relay (D-76, Brevo for the demo). Callers hand messages over after their transaction
 * commits ({@code AfterCommit}); this channel queues them on a background thread, so a slow or failing relay never
 * fails or slows the business action. Failed sends are retried a few times and then logged.
 * <p>
 * Addresses at reserved test domains ({@code .example}, {@code .test}, {@code .invalid}, {@code .localhost},
 * {@code .local}), used by test and demo accounts, are never handed to the relay: they cannot receive mail and bounces
 * hurt the sender's reputation. They are logged like the fake channel does. With {@code redirectTo} set, every email
 * goes to that one inbox instead, with the real recipient named in the subject (for demos and testing).
 */
public final class SmtpEmailChannel implements EmailChannel {

    private static final Logger log = LoggerFactory.getLogger(SmtpEmailChannel.class);
    private static final Set<String> RESERVED_SUFFIXES = Set.of(".example", ".test", ".invalid", ".localhost", ".local");
    static final int ATTEMPTS = 3;

    private final JavaMailSender mail;
    private final InternetAddress from;
    private final String replyTo;
    private final String redirectTo;
    private final Executor executor;
    private final Duration retryDelay;

    SmtpEmailChannel(JavaMailSender mail, String fromAddress, String fromName, String replyTo, String redirectTo,
            Executor executor, Duration retryDelay) {
        if (fromAddress == null || fromAddress.isBlank()) {
            throw new IllegalStateException("factoryhub.notification.email.from is required for the smtp provider");
        }
        try {
            this.from = new InternetAddress(fromAddress.trim(), blankToNull(fromName), StandardCharsets.UTF_8.name());
        } catch (java.io.UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
        this.mail = mail;
        this.replyTo = blankToNull(replyTo);
        this.redirectTo = blankToNull(redirectTo);
        this.executor = executor;
        this.retryDelay = retryDelay;
    }

    @Override
    public void send(OutgoingEmail email) {
        String to = redirectTo != null ? redirectTo : email.to();
        if (reserved(to)) {
            log.info("EMAIL NOT SENT (test address) to={} subject=\"{}\"\n{}", email.to(), email.subject(), email.body());
            return;
        }
        String subject = redirectTo != null ? "[to " + email.to() + "] " + email.subject() : email.subject();
        // Queued, never deferred again: callers already send after their commit (AfterCommit), and a synchronization
        // registered from inside an afterCommit callback is never run, which silently dropped every email.
        executor.execute(() -> deliver(to, subject, email.body()));
    }

    private void deliver(String to, String subject, String body) {
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                MimeMessage message = mail.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(message, false, StandardCharsets.UTF_8.name());
                helper.setFrom(from);
                helper.setTo(to);
                if (replyTo != null) {
                    helper.setReplyTo(replyTo);
                }
                helper.setSubject(subject);
                helper.setText(body, false);
                mail.send(message);
                log.info("Email sent to={} subject=\"{}\"", to, subject);
                return;
            } catch (Exception e) {
                if (attempt == ATTEMPTS) {
                    log.error("Email to {} failed after {} attempts (subject \"{}\"): {}", to, ATTEMPTS, subject,
                            e.getMessage());
                    return;
                }
                log.warn("Email to {} failed (attempt {}), retrying: {}", to, attempt, e.getMessage());
                sleep(retryDelay.multipliedBy(attempt));
            }
        }
    }

    static boolean reserved(String address) {
        int at = address.lastIndexOf('@');
        String domain = (at < 0 ? address : address.substring(at + 1)).trim().toLowerCase(Locale.ROOT);
        return RESERVED_SUFFIXES.stream().anyMatch(s -> domain.endsWith(s) || domain.equals(s.substring(1)));
    }

    private static String blankToNull(String value) {
        return value == null || value.isBlank() ? null : value.trim();
    }

    private static void sleep(Duration duration) {
        try {
            Thread.sleep(duration);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
