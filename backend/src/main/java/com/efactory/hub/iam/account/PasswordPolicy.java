package com.efactory.hub.iam.account;

import com.efactory.hub.iam.internal.IamProperties;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.core.io.ClassPathResource;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Password rule (D-14): 12 to 128 characters, no forced character mix, not a common password, and
 * not containing the name part of the user's email.
 */
@Component
public class PasswordPolicy {

    private final int minLength;
    private final int maxLength;
    private final Set<String> common;

    PasswordPolicy(IamProperties properties) throws IOException {
        this.minLength = properties.password().minLength();
        this.maxLength = properties.password().maxLength();
        try (InputStream in = new ClassPathResource("iam/common-passwords.txt").getInputStream()) {
            this.common = new String(in.readAllBytes(), StandardCharsets.UTF_8).lines()
                    .map(String::trim)
                    .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                    .map(line -> line.toLowerCase(Locale.ROOT))
                    .collect(Collectors.toUnmodifiableSet());
        }
    }

    /** @throws BusinessException PASSWORD_TOO_SHORT, PASSWORD_TOO_LONG, PASSWORD_TOO_COMMON or PASSWORD_CONTAINS_EMAIL */
    public void check(String password, String email) {
        if (password == null || password.codePointCount(0, password.length()) < minLength) {
            throw new BusinessException("PASSWORD_TOO_SHORT", HttpStatus.BAD_REQUEST,
                    "Use at least " + minLength + " characters");
        }
        if (password.length() > maxLength) {
            throw new BusinessException("PASSWORD_TOO_LONG", HttpStatus.BAD_REQUEST,
                    "Use at most " + maxLength + " characters");
        }
        String lower = password.toLowerCase(Locale.ROOT);
        if (common.contains(lower) || lower.chars().distinct().count() <= 2) {
            throw new BusinessException("PASSWORD_TOO_COMMON", HttpStatus.BAD_REQUEST,
                    "This password is too common. Choose another");
        }
        String emailName = email == null ? "" : email.toLowerCase(Locale.ROOT).split("@")[0];
        if (emailName.length() >= 4 && lower.contains(emailName)) {
            throw new BusinessException("PASSWORD_CONTAINS_EMAIL", HttpStatus.BAD_REQUEST,
                    "Don't use your email address in your password");
        }
    }
}
