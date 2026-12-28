package com.efactory.hub.iam;

import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;
import java.util.UUID;

/**
 * What the user must do next after the password (or sign-up) step.
 *
 * @param challengeId       identifies this sign-in attempt in the next call
 * @param step              {@code OTP}: enter the code sent to {@code destination};
 *                          {@code TOTP}: enter the authenticator code or a recovery code;
 *                          {@code TOTP_ENROLMENT}: set up an authenticator app first (mandatory roles);
 *                          {@code NONE}: no code needed (second factor switched off, D-75): exchange the
 *                          challenge for a session with POST /auth/continue
 * @param channel           channel the OTP went to (OTP step only)
 * @param destination       masked email or mobile the OTP went to (OTP step only)
 * @param availableChannels channels the user may switch to (OTP step only)
 */
@Schema(requiredProperties = {"challengeId", "step", "availableChannels"})
public record SignInStep(UUID challengeId, Step step, OtpChannel channel, String destination,
        List<OtpChannel> availableChannels) {

    public enum Step {
        OTP,
        TOTP,
        TOTP_ENROLMENT,
        NONE
    }
}
