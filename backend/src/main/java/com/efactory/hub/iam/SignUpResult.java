package com.efactory.hub.iam;

import java.util.UUID;

/** The account created at sign-up and the verification step that follows. */
public record SignUpResult(UUID userId, SignInStep nextStep) {
}
