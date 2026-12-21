package com.efactory.hub.notification.internal;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;

/**
 * Fake email and SMS senders used until factoryHub names the providers. Nothing leaves the machine:
 * each message is written to the log (so developers can read OTPs and registration links) and the
 * last {@value #KEEP} messages are kept in memory for tests.
 */
@Configuration(proxyBeanMethods = false)
public class FakeChannels {

    static final int KEEP = 50;

    @Bean
    @ConditionalOnProperty(name = "factoryhub.notification.email.provider", havingValue = "fake")
    FakeEmailChannel fakeEmailChannel() {
        return new FakeEmailChannel();
    }

    @Bean
    @ConditionalOnProperty(name = "factoryhub.notification.sms.provider", havingValue = "fake")
    FakeSmsChannel fakeSmsChannel() {
        return new FakeSmsChannel();
    }

    /** Keeps the most recent messages, oldest dropped first. */
    static final class Recent<T> {
        private final Deque<T> items = new ArrayDeque<>();

        synchronized void add(T item) {
            if (items.size() == KEEP) {
                items.removeFirst();
            }
            items.addLast(item);
        }

        synchronized List<T> all() {
            return List.copyOf(items);
        }
    }

    public static final class FakeEmailChannel implements EmailChannel {
        private static final Logger log = LoggerFactory.getLogger(FakeEmailChannel.class);
        private final Recent<OutgoingEmail> sent = new Recent<>();

        @Override
        public void send(OutgoingEmail email) {
            sent.add(email);
            log.info("FAKE EMAIL (not sent) to={} subject=\"{}\"\n{}", email.to(), email.subject(), email.body());
        }

        public List<OutgoingEmail> sent() {
            return sent.all();
        }
    }

    public static final class FakeSmsChannel implements SmsChannel {
        private static final Logger log = LoggerFactory.getLogger(FakeSmsChannel.class);
        private final Recent<OutgoingSms> sent = new Recent<>();

        @Override
        public void send(OutgoingSms sms) {
            sent.add(sms);
            log.info("FAKE SMS (not sent) to={} text=\"{}\"", sms.toMobile(), sms.text());
        }

        public List<OutgoingSms> sent() {
            return sent.all();
        }
    }
}
