package com.efactory.hub.notification.internal;

import jakarta.mail.Message;
import jakarta.mail.Session;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import com.efactory.hub.shared.persistence.AfterCommit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mail.MailSendException;
import org.springframework.mail.SimpleMailMessage;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessagePreparator;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.io.InputStream;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SmtpEmailChannelTest {

    private final RecordingMailSender mail = new RecordingMailSender();

    @AfterEach
    void clearSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    private SmtpEmailChannel channel(String redirectTo) {
        return new SmtpEmailChannel(mail, "noreply@factoryhub.in", "factoryHub", "support@factoryhub.in", redirectTo,
                Runnable::run, Duration.ZERO);
    }

    @Test
    void sendsWithSenderReplyToSubjectAndBody() throws Exception {
        channel(null).send(new OutgoingEmail("buyer@acme.in", "Your registration link", "Open https://x/register"));

        MimeMessage sent = mail.sent.getFirst();
        assertThat(((InternetAddress) sent.getFrom()[0]).getAddress()).isEqualTo("noreply@factoryhub.in");
        assertThat(((InternetAddress) sent.getFrom()[0]).getPersonal()).isEqualTo("factoryHub");
        assertThat(sent.getRecipients(Message.RecipientType.TO)[0].toString()).isEqualTo("buyer@acme.in");
        assertThat(sent.getReplyTo()[0].toString()).isEqualTo("support@factoryhub.in");
        assertThat(sent.getSubject()).isEqualTo("Your registration link");
        assertThat(sent.getContent()).isEqualTo("Open https://x/register");
    }

    @Test
    void neverSendsToReservedTestDomains() {
        var channel = channel(null);
        for (String to : List.of("sales@staff.example", "admin@factoryhub.local", "a@b.test", "x@example")) {
            channel.send(new OutgoingEmail(to, "Hello", "Body"));
        }
        assertThat(mail.sent).isEmpty();
        assertThat(SmtpEmailChannel.reserved("someone@example.com")).isFalse();
    }

    @Test
    void redirectSendsEverythingToOneInboxNamingTheRecipient() throws Exception {
        channel("qa@factoryhub.in").send(new OutgoingEmail("sales@staff.example", "Task assigned", "Body"));

        MimeMessage sent = mail.sent.getFirst();
        assertThat(sent.getRecipients(Message.RecipientType.TO)[0].toString()).isEqualTo("qa@factoryhub.in");
        assertThat(sent.getSubject()).isEqualTo("[to sales@staff.example] Task assigned");
    }

    @Test
    void sendsWhenCalledFromAnAfterCommitCallback() {
        // As AuthMessages does: AfterCommit runs the send while synchronization is still active.
        TransactionSynchronizationManager.initSynchronization();
        AfterCommit.run(() -> channel(null).send(new OutgoingEmail("buyer@acme.in", "Invitation", "Link")));
        assertThat(mail.sent).isEmpty();

        TransactionSynchronizationManager.getSynchronizations().forEach(TransactionSynchronization::afterCommit);
        assertThat(mail.sent).hasSize(1);
    }

    @Test
    void retriesAndNeverThrowsWhenTheRelayFails() {
        mail.failuresLeft = 10;
        channel(null).send(new OutgoingEmail("buyer@acme.in", "Code", "123456"));
        assertThat(mail.attempts).isEqualTo(SmtpEmailChannel.ATTEMPTS);

        mail.failuresLeft = 1;
        mail.attempts = 0;
        channel(null).send(new OutgoingEmail("buyer@acme.in", "Code", "123456"));
        assertThat(mail.attempts).isEqualTo(2);
        assertThat(mail.sent).hasSize(1);
    }

    @Test
    void requiresASenderAddress() {
        assertThatThrownBy(() -> new SmtpEmailChannel(mail, " ", null, null, null, Runnable::run, Duration.ZERO))
                .isInstanceOf(IllegalStateException.class);
    }

    /** Keeps the messages instead of talking to a relay; can fail the first few sends. */
    static final class RecordingMailSender implements JavaMailSender {
        final List<MimeMessage> sent = new ArrayList<>();
        int failuresLeft;
        int attempts;

        @Override
        public MimeMessage createMimeMessage() {
            return new MimeMessage(Session.getInstance(new Properties()));
        }

        @Override
        public MimeMessage createMimeMessage(InputStream contentStream) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void send(MimeMessage... mimeMessages) {
            attempts++;
            if (failuresLeft > 0) {
                failuresLeft--;
                throw new MailSendException("relay down");
            }
            for (MimeMessage message : mimeMessages) {
                try {
                    message.saveChanges();
                } catch (Exception e) {
                    throw new IllegalStateException(e);
                }
                sent.add(message);
            }
        }

        @Override
        public void send(MimeMessagePreparator... mimeMessagePreparators) {
            throw new UnsupportedOperationException();
        }

        @Override
        public void send(SimpleMailMessage... simpleMessages) {
            throw new UnsupportedOperationException();
        }
    }
}
