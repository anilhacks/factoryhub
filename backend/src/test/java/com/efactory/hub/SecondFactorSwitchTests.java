package com.efactory.hub;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.hamcrest.Matchers.containsString;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** With the second factor switched off, the password alone starts the session, for every role (D-75). */
@SpringBootTest(properties = "factoryhub.iam.policy.second-factor-enabled=false")
@AutoConfigureMockMvc
@ActiveProfiles({"local", "test"})
class SecondFactorSwitchTests {

    private static final String PASSWORD = "copper lathe morning 42";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    PasswordEncoder passwords;

    @Test
    void thePasswordAloneStartsTheSessionEvenForAnAdminWhoWouldNeedAnAuthenticator() throws Exception {
        String email = "admin" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into iam.user_account (id, email, display_name, audience, status, password_hash, email_verified_at,
                  preferred_otp_channel, failed_login_count, created_at, updated_at, version)
                values (?, ?, 'Switch Admin', 'FACTORY_HUB', 'ACTIVE', ?, now(), 'EMAIL', 0, now(), now(), 0)""",
                id, email, passwords.encode(PASSWORD));
        jdbc.update("insert into iam.user_role (user_id, role_code, granted_at) values (?, 'FACTORY_HUB_ADMIN', now())",
                id);

        String body = mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"" + PASSWORD + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("NONE"))
                .andReturn().getResponse().getContentAsString();
        String challenge = com.jayway.jsonpath.JsonPath.read(body, "$.challengeId");

        mvc.perform(post("/api/v1/auth/continue").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"challengeId\":\"" + challenge + "\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andExpect(jsonPath("$.user.email").value(email))
                .andExpect(header().string("Set-Cookie", containsString("fh_refresh=")));

        // The challenge works once.
        mvc.perform(post("/api/v1/auth/continue").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"challengeId\":\"" + challenge + "\"}"))
                .andExpect(status().is4xxClientError());
        // A wrong password is still refused.
        mvc.perform(post("/api/v1/auth/login").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"" + email + "\",\"password\":\"wrong password here\"}"))
                .andExpect(status().isUnauthorized());
    }
}
