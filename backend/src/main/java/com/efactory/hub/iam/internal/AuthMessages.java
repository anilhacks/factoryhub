package com.efactory.hub.iam.internal;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.notification.SmsMessage;
import com.efactory.hub.shared.persistence.AfterCommit;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Emails and SMS that carry links and codes. They are sent only after the transaction commits and
 * never through the event outbox, so one-time secrets are not stored anywhere in plain text.
 * Wording moves to editable templates with ST-04.1.
 */
@Component
public class AuthMessages {

    private final NotificationSender sender;
    private final IamProperties properties;

    AuthMessages(NotificationSender sender, IamProperties properties) {
        this.sender = sender;
        this.properties = properties;
    }

    public void registrationLink(String email, Audience audience, String token, Duration validFor) {
        String who = audience == Audience.VENDOR ? "vendor" : "customer";
        email(email, "Complete your factoryHub " + who + " registration", """
                Hello,

                Use this link to complete your factoryHub %s registration:
                %s

                The link works once and expires in %s. If you did not ask for it, ignore this email.
                """.formatted(who, link("/register", token), describe(validFor)));
    }

    public void alreadyRegistered(String email) {
        email(email, "You already have an factoryHub account", """
                Hello,

                Someone asked to register this email address with factoryHub, but it already has an account.
                Sign in at %s/sign-in, or use "Forgot password" there if you need a new password.
                """.formatted(properties.appBaseUrl()));
    }

    public void invitation(String email, Audience audience, String contactName, String companyName, String inviterName,
            String token, Duration validFor) {
        String who = audience == Audience.VENDOR ? "vendor" : "customer";
        email(email, "Invitation to register with factoryHub", """
                Hello %s,

                %s from factoryHub has invited %s to register as an factoryHub %s.
                Complete your registration here:
                %s

                The link works once and expires in %s.
                """.formatted(contactName, inviterName, companyName, who, link("/register", token), describe(validFor)));
    }

    public void staffInvitation(String email, String displayName, String token, Duration validFor) {
        email(email, "Your factoryHub back office account", """
                Hello %s,

                A factoryHub back office account has been created for you. Set your password here:
                %s

                The link works once and expires in %s.
                """.formatted(displayName, link("/register", token), describe(validFor)));
    }

    public void teamInvitation(String email, String displayName, String inviterName, String token,
            Duration validFor) {
        email(email, "You have been added to your company's factoryHub account", """
                Hello %s,

                %s has added you to your company's factoryHub account. Set your password here:
                %s

                The link works once and expires in %s.
                """.formatted(displayName, inviterName, link("/register", token), describe(validFor)));
    }

    public void passwordReset(String email, String token, Duration validFor) {
        email(email, "Reset your factoryHub password", """
                Hello,

                Use this link to choose a new factoryHub password:
                %s

                The link works once and expires in %s. If you did not ask for it, ignore this email.
                """.formatted(link("/reset-password", token), describe(validFor)));
    }

    public void otpByEmail(String email, String code, Duration validFor) {
        email(email, "Your factoryHub sign-in code", """
                Your factoryHub code is %s

                It expires in %s. factoryHub will never ask you for this code.
                """.formatted(code, describe(validFor)));
    }

    public void otpBySms(String mobile, String code, Duration validFor) {
        AfterCommit.run(() -> sender.send(new SmsMessage(mobile,
                "Your factoryHub code is " + code + ". It expires in " + describe(validFor) + ".",
                SmsMessage.Kind.OTP, false)));
    }

    private void email(String to, String subject, String body) {
        AfterCommit.run(() -> sender.send(new EmailMessage(to, subject, body)));
    }

    private String link(String path, String token) {
        return properties.appBaseUrl() + path + "?token=" + token;
    }

    private static String describe(Duration duration) {
        if (duration.toDays() >= 1 && duration.toHours() % 24 == 0) {
            long days = duration.toDays();
            return days + (days == 1 ? " day" : " days");
        }
        if (duration.toHours() >= 1 && duration.toMinutes() % 60 == 0) {
            long hours = duration.toHours();
            return hours + (hours == 1 ? " hour" : " hours");
        }
        return duration.toMinutes() + " minutes";
    }
}
