package com.efactory.hub.notification.internal;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class FakeChannelsTest {

    @Test
    void fakeEmailKeepsMessagesInsteadOfSending() {
        var channel = new FakeChannels.FakeEmailChannel();
        channel.send(new OutgoingEmail("buyer@example.com", "Your registration link", "https://localhost/register?t=x"));

        assertThat(channel.sent()).singleElement()
                .extracting(OutgoingEmail::to).isEqualTo("buyer@example.com");
    }

    @Test
    void fakeSmsKeepsOnlyTheMostRecentMessages() {
        var channel = new FakeChannels.FakeSmsChannel();
        for (int i = 0; i < FakeChannels.KEEP + 5; i++) {
            channel.send(new OutgoingSms("+919800000000", "OTP " + i));
        }

        assertThat(channel.sent()).hasSize(FakeChannels.KEEP);
        assertThat(channel.sent().getFirst().text()).isEqualTo("OTP 5");
    }
}
