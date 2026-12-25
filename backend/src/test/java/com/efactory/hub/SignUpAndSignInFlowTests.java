package com.efactory.hub;

import com.efactory.hub.notification.internal.EmailChannel;
import com.efactory.hub.notification.internal.FakeChannels.FakeEmailChannel;
import com.efactory.hub.notification.internal.FakeChannels.FakeSmsChannel;
import com.efactory.hub.notification.internal.OutgoingEmail;
import com.efactory.hub.notification.internal.OutgoingSms;
import com.efactory.hub.notification.internal.SmsChannel;
import com.jayway.jsonpath.JsonPath;
import jakarta.servlet.http.Cookie;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * End-to-end flows of the first increment (D-19) through the HTTP API, with the real database and
 * Redis and the fake email and SMS senders: registration links, customer and vendor sign-up, OTP,
 * sessions, lockout, password reset, invitations and staff accounts with TOTP.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"local", "test"})
class SignUpAndSignInFlowTests {

    private static final String PASSWORD = "copper lathe morning 42";
    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");
    private static final Pattern CODE = Pattern.compile("code is (\\d{6})");
    private static final String GOOD_GSTIN = "27AAACE1234F1Z6";

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    StringRedisTemplate redis;

    @Autowired
    EmailChannel emailChannel;

    @Autowired
    SmsChannel smsChannel;

    @BeforeAll
    static void resetTestDatabase(@Autowired Flyway flyway) {
        flyway.clean();
        flyway.migrate();
    }

    @BeforeEach
    void resetRateLimits() {
        Set<String> keys = redis.keys("iam:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    // ---- Customers ---------------------------------------------------------------------------------

    @Test
    void customerSelfRegistersWithMobileOtpAndGetsASession() throws Exception {
        String email = uniqueEmail();
        String mobile = uniqueMobile();
        String token = requestRegistrationLink(email, "CUSTOMER");

        call(post("/api/v1/auth/links/open"), Map.of("token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purpose").value("SELF_REGISTRATION"))
                .andExpect(jsonPath("$.email").value(email));

        MvcResult signUp = call(post("/api/v1/auth/signup/customer"), customerForm(token, "Acme Gears " + mobile, mobile,
                "MOBILE"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.leadNumber").value(org.hamcrest.Matchers.startsWith("LEAD-SGN-")))
                .andExpect(jsonPath("$.nextStep.step").value("OTP"))
                .andExpect(jsonPath("$.nextStep.channel").value("MOBILE"))
                .andReturn();
        String challengeId = read(signUp, "$.nextStep.challengeId");

        // A wrong code does not sign in.
        call(post("/api/v1/auth/otp/verify"), Map.of("challengeId", challengeId, "code", "000000"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CODE_INVALID"));

        MvcResult session = call(post("/api/v1/auth/otp/verify"),
                Map.of("challengeId", challengeId, "code", lastSmsCode("+91" + mobile)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.user.roles[0]").value("CUSTOMER_SUPER_ADMIN"))
                .andExpect(jsonPath("$.user.status").value("ACTIVE"))
                .andExpect(jsonPath("$.user.mobileVerified").value(true))
                .andReturn();
        assertThat(session.getResponse().getHeader(HttpHeaders.SET_COOKIE))
                .contains("fh_refresh=").contains("HttpOnly").contains("SameSite=Strict");

        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + read(session, "$.accessToken")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.email").value(email))
                .andExpect(jsonPath("$.audience").value("CUSTOMER"));

        // The lead, its contact, history and audit entries exist.
        Map<String, Object> customer = jdbc.queryForMap(
                "select c.* from customer.customer c join customer.customer_contact k on k.customer_id = c.id "
                        + "where lower(k.email) = ?", email);
        assertThat(customer.get("status")).isEqualTo("LEAD");
        assertThat(customer.get("source")).isEqualTo("SELF_REGISTERED");
        assertThat(count("select count(*) from audit_log.audit_entry where record_id = ? and action = 'CUSTOMER_REGISTERED'",
                customer.get("id").toString())).isEqualTo(1);

        // The link is single-use.
        call(post("/api/v1/auth/signup/customer"), customerForm(token, "Other Co", uniqueMobile(), "EMAIL"))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("LINK_USED"));
    }

    @Test
    void sameMobileIsADuplicateCustomerAndSimilarNameIsFlagged() throws Exception {
        String mobile = uniqueMobile();
        String first = requestRegistrationLink(uniqueEmail(), "CUSTOMER");
        signUpCustomer(first, "Bharat Precision Pvt Ltd " + mobile, mobile);

        String second = requestRegistrationLink(uniqueEmail(), "CUSTOMER");
        call(post("/api/v1/auth/signup/customer"), customerForm(second, "Someone Else", mobile, "EMAIL"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_CUSTOMER"));

        // Nothing was created by the refused sign-up and the link still works.
        String otherMobile = uniqueMobile();
        signUpCustomer(second, "BHARAT precision " + mobile, otherMobile);
        Boolean flagged = jdbc.queryForObject("""
                select c.duplicate_flag from customer.customer c join customer.customer_contact k on k.customer_id = c.id
                where k.mobile = ?""", Boolean.class, "+91" + otherMobile);
        assertThat(flagged).isTrue();
    }

    @Test
    void registrationLinkRequestDoesNotRevealExistingAccounts() throws Exception {
        String email = uniqueEmail();
        signUpCustomer(requestRegistrationLink(email, "CUSTOMER"), "Known Co " + email, uniqueMobile());

        call(post("/api/v1/auth/registration-links"), Map.of("email", email, "audience", "CUSTOMER"))
                .andExpect(status().isAccepted());
        assertThat(lastEmailTo(email).subject()).isEqualTo("You already have an factoryHub account");
    }

    @Test
    void weakPasswordIsRefusedBeforeAnythingIsCreated() throws Exception {
        String token = requestRegistrationLink(uniqueEmail(), "CUSTOMER");
        Map<String, Object> form = new java.util.HashMap<>(customerForm(token, "Weak Co", uniqueMobile(), "EMAIL"));
        form.put("password", "short");
        call(post("/api/v1/auth/signup/customer"), form)
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PASSWORD_TOO_SHORT"));
        assertThat(count("select count(*) from customer.customer where company_name = 'Weak Co'")).isZero();
    }

    // ---- Sign-in -----------------------------------------------------------------------------------

    @Test
    void loginWithEmailOtpThenRefreshRotatesAndLogoutEnds() throws Exception {
        String email = uniqueEmail();
        signUpCustomer(requestRegistrationLink(email, "CUSTOMER"), "Login Co " + email, uniqueMobile());

        MvcResult login = call(post("/api/v1/auth/login"), Map.of("email", email.toUpperCase(), "password", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("OTP"))
                .andExpect(jsonPath("$.channel").value("EMAIL"))
                .andExpect(jsonPath("$.availableChannels.length()").value(2))
                .andReturn();
        String challengeId = read(login, "$.challengeId");

        // Switch to SMS, then sign in with the SMS code.
        call(post("/api/v1/auth/otp/send"), Map.of("challengeId", challengeId, "channel", "MOBILE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.channel").value("MOBILE"));
        String mobile = jdbc.queryForObject("select mobile from iam.user_account where email = ?", String.class, email);
        MvcResult session = call(post("/api/v1/auth/otp/verify"),
                Map.of("challengeId", challengeId, "code", lastSmsCode(mobile)))
                .andExpect(status().isOk())
                .andReturn();
        Cookie first = session.getResponse().getCookie("fh_refresh");
        assertThat(first).isNotNull();

        MvcResult refreshed = mvc.perform(post("/api/v1/auth/token/refresh").cookie(first))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty())
                .andReturn();
        Cookie second = refreshed.getResponse().getCookie("fh_refresh");
        assertThat(second.getValue()).isNotEqualTo(first.getValue());

        // The rotated token no longer works.
        mvc.perform(post("/api/v1/auth/token/refresh").cookie(first))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("SESSION_ENDED"));

        String access = read(refreshed, "$.accessToken");
        mvc.perform(post("/api/v1/auth/logout").cookie(second)).andExpect(status().isNoContent());
        mvc.perform(post("/api/v1/auth/token/refresh").cookie(second)).andExpect(status().isUnauthorized());
        // Access tokens issued before logout stop working at once.
        mvc.perform(get("/api/v1/me").header(HttpHeaders.AUTHORIZATION, "Bearer " + access))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void fiveWrongPasswordsLockTheAccountAndAPasswordResetUnlocksIt() throws Exception {
        String email = uniqueEmail();
        signUpCustomer(requestRegistrationLink(email, "CUSTOMER"), "Lock Co " + email, uniqueMobile());

        for (int i = 0; i < 5; i++) {
            call(post("/api/v1/auth/login"), Map.of("email", email, "password", "wrong password " + i))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        }
        call(post("/api/v1/auth/login"), Map.of("email", email, "password", PASSWORD))
                .andExpect(status().isLocked())
                .andExpect(jsonPath("$.code").value("ACCOUNT_LOCKED"));

        call(post("/api/v1/auth/password-reset"), Map.of("email", email)).andExpect(status().isAccepted());
        String resetToken = tokenIn(lastEmailTo(email));
        String newPassword = "brass anvil evening 77";
        call(post("/api/v1/auth/password-reset/complete"), Map.of("token", resetToken, "password", newPassword))
                .andExpect(status().isNoContent());

        call(post("/api/v1/auth/login"), Map.of("email", email, "password", newPassword))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("OTP"));
        call(post("/api/v1/auth/password-reset/complete"), Map.of("token", resetToken, "password", newPassword))
                .andExpect(status().isGone());
    }

    @Test
    void unknownEmailGetsTheSameAnswerAsAWrongPassword() throws Exception {
        call(post("/api/v1/auth/login"), Map.of("email", uniqueEmail(), "password", PASSWORD))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.code").value("INVALID_CREDENTIALS"));
        call(post("/api/v1/auth/password-reset"), Map.of("email", uniqueEmail())).andExpect(status().isAccepted());
    }

    // ---- Vendors -----------------------------------------------------------------------------------

    @Test
    void vendorRegistersBasicDetailsAndSameGstinIsRefused() throws Exception {
        String token = requestRegistrationLink(uniqueEmail(), "VENDOR");
        call(post("/api/v1/auth/signup/vendor"), vendorForm(token, "27AAACE1234F1Z7", uniqueMobile()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("GSTIN_INVALID"));

        String mobile = uniqueMobile();
        call(post("/api/v1/auth/signup/vendor"), vendorForm(token, GOOD_GSTIN, mobile))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.nextStep.step").value("OTP"));
        assertThat(jdbc.queryForObject("select status from vendor.vendor where gstin = ?", String.class, GOOD_GSTIN))
                .isEqualTo("APPLIED");
        assertThat(lastEmailTo("vendors@factoryhub.local").subject()).startsWith("New vendor application");

        String again = requestRegistrationLink(uniqueEmail(), "VENDOR");
        call(post("/api/v1/auth/signup/vendor"), vendorForm(again, GOOD_GSTIN, uniqueMobile()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_VENDOR"));

        // A customer link cannot be used for vendor sign-up.
        String customerLink = requestRegistrationLink(uniqueEmail(), "CUSTOMER");
        call(post("/api/v1/auth/signup/vendor"), vendorForm(customerLink, "27AAACE0000F1ZK", uniqueMobile()))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.code").value("LINK_INVALID"));
    }

    // ---- Invitations -------------------------------------------------------------------------------

    @Test
    void salesInvitesACustomerWhoRegistersFromTheInvitation() throws Exception {
        UUID salesUser = staffUser("Sales Person");
        String email = uniqueEmail();
        String mobile = uniqueMobile();
        MvcResult created = call(post("/api/v1/invitations").with(staff(salesUser, "FACTORY_HUB_SALES",
                "invitation:customer")), Map.of("audience", "CUSTOMER", "companyName", "Invited Forge " + mobile,
                "contactName", "Asha Rao", "email", email, "mobile", mobile))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SENT"))
                .andReturn();
        String invitationId = read(created, "$.id");

        // Sales may not invite vendors, and a second invitation to the same email is refused.
        call(post("/api/v1/invitations").with(staff(salesUser, "FACTORY_HUB_SALES", "invitation:customer")),
                Map.of("audience", "VENDOR", "companyName", "X", "contactName", "Y", "email", uniqueEmail()))
                .andExpect(status().isForbidden());
        call(post("/api/v1/invitations").with(staff(salesUser, "FACTORY_HUB_SALES", "invitation:customer")),
                Map.of("audience", "CUSTOMER", "companyName", "Again", "contactName", "Y", "email", email))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVITATION_EXISTS"));

        OutgoingEmail invitationEmail = lastEmailTo(email);
        assertThat(invitationEmail.subject()).isEqualTo("Invitation to register with factoryHub");
        String token = tokenIn(invitationEmail);
        call(post("/api/v1/auth/links/open"), Map.of("token", token))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purpose").value("INVITATION"))
                .andExpect(jsonPath("$.prefill.contactName").value("Asha Rao"))
                .andExpect(jsonPath("$.prefill.mobile").value("+91" + mobile));

        signUpCustomer(token, "Invited Forge " + mobile, mobile);
        assertThat(jdbc.queryForObject("select source from customer.customer where company_name = ?", String.class,
                "Invited Forge " + mobile)).isEqualTo("INVITED");

        mvc.perform(get("/api/v1/invitations").with(staff(salesUser, "FACTORY_HUB_SALES", "invitation:customer")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.id == '" + invitationId + "')].status").value("REGISTERED"));

        // The same mobile can no longer be invited.
        call(post("/api/v1/invitations").with(staff(salesUser, "FACTORY_HUB_SALES", "invitation:customer")),
                Map.of("audience", "CUSTOMER", "companyName", "Copy Co", "contactName", "Z", "email", uniqueEmail(),
                        "mobile", mobile))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DUPLICATE_COMPANY"));
    }

    @Test
    void cancelledInvitationLinkStopsWorking() throws Exception {
        UUID vendorManager = staffUser("Vendor Manager");
        String email = uniqueEmail();
        MvcResult created = call(post("/api/v1/invitations").with(staff(vendorManager, "FACTORY_HUB_VENDOR_MANAGER",
                "invitation:vendor")), Map.of("audience", "VENDOR", "companyName", "Cancel Works", "contactName",
                "Ravi", "email", email))
                .andExpect(status().isCreated())
                .andReturn();
        String token = tokenIn(lastEmailTo(email));
        mvc.perform(post("/api/v1/invitations/" + read(created, "$.id") + "/cancel")
                        .with(staff(vendorManager, "FACTORY_HUB_VENDOR_MANAGER", "invitation:vendor")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));
        call(post("/api/v1/auth/links/open"), Map.of("token", token))
                .andExpect(status().isGone())
                .andExpect(jsonPath("$.code").value("LINK_REPLACED"));
    }

    // ---- Staff -------------------------------------------------------------------------------------

    @Test
    void adminCreatesStaffWhoSetsUpAnAuthenticatorAndSignsIn() throws Exception {
        UUID admin = UUID.randomUUID();
        String email = uniqueEmail();
        MvcResult created = call(post("/api/v1/staff-users").with(staff(admin, "FACTORY_HUB_SUPER_ADMIN",
                "staff-user:manage")), Map.of("email", email, "displayName", "Meera Iyer", "roles",
                List.of("FACTORY_HUB_ADMIN")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("INVITED"))
                .andReturn();
        String userId = read(created, "$.id");

        // An admin without the super admin role cannot grant the admin role.
        call(post("/api/v1/staff-users").with(staff(admin, "FACTORY_HUB_ADMIN", "staff-user:manage")),
                Map.of("email", uniqueEmail(), "displayName", "X", "roles", List.of("FACTORY_HUB_ADMIN")))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ROLE_NOT_GRANTABLE"));
        // Not signed in as staff: invited users cannot sign in yet.
        call(post("/api/v1/auth/login"), Map.of("email", email, "password", PASSWORD))
                .andExpect(status().isUnauthorized());

        String token = tokenIn(lastEmailTo(email));
        MvcResult setUp = call(post("/api/v1/auth/signup/staff"), Map.of("token", token, "password", PASSWORD))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.step").value("TOTP_ENROLMENT"))
                .andReturn();
        String challengeId = read(setUp, "$.challengeId");
        MvcResult enrolment = call(post("/api/v1/auth/totp/enrol"), Map.of("challengeId", challengeId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.otpauthUri").value(org.hamcrest.Matchers.startsWith("otpauth://totp/")))
                .andReturn();
        byte[] secret = base32Decode(read(enrolment, "$.secret"));

        MvcResult session = call(post("/api/v1/auth/totp/verify"),
                Map.of("challengeId", challengeId, "code", totp(secret, Instant.now())))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recoveryCodes.length()").value(8))
                .andExpect(jsonPath("$.user.status").value("ACTIVE"))
                .andExpect(jsonPath("$.user.twoFactorEnabled").value(true))
                .andReturn();
        String recoveryCode = read(session, "$.recoveryCodes[0]");

        // Next sign-in asks for the authenticator; a recovery code works once.
        String next = read(call(post("/api/v1/auth/login"), Map.of("email", email, "password", PASSWORD))
                .andExpect(jsonPath("$.step").value("TOTP")).andReturn(), "$.challengeId");
        call(post("/api/v1/auth/totp/verify"), Map.of("challengeId", next, "code", recoveryCode))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.recoveryCodes.length()").value(0));
        String again = read(call(post("/api/v1/auth/login"), Map.of("email", email, "password", PASSWORD))
                .andReturn(), "$.challengeId");
        call(post("/api/v1/auth/totp/verify"), Map.of("challengeId", again, "code", recoveryCode))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CODE_INVALID"));

        // Role change and deactivation are audited; deactivated users cannot sign in.
        call(put("/api/v1/staff-users/" + userId + "/roles").with(staff(admin, "FACTORY_HUB_SUPER_ADMIN",
                "staff-user:manage")), Map.of("roles", List.of("FACTORY_HUB_SALES")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.roles[0]").value("FACTORY_HUB_SALES"));
        mvc.perform(post("/api/v1/staff-users/" + userId + "/deactivate")
                        .with(staff(admin, "FACTORY_HUB_SUPER_ADMIN", "staff-user:manage")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DEACTIVATED"));
        call(post("/api/v1/auth/login"), Map.of("email", email, "password", PASSWORD))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("ACCOUNT_DISABLED"));
        assertThat(count("select count(*) from audit_log.audit_entry where record_id = ? and action in "
                + "('STAFF_USER_CREATED', 'TWO_FACTOR_ENABLED', 'ROLES_CHANGED', 'USER_DEACTIVATED')", userId))
                .isEqualTo(4);
    }

    @Test
    void theLastSystemAdminCannotBeDeactivated() throws Exception {
        UUID admin = UUID.randomUUID();
        jdbc.update("""
                update iam.user_account set status = 'DEACTIVATED'
                where id in (select user_id from iam.user_role where role_code = 'FACTORY_HUB_SUPER_ADMIN')""");
        String email = uniqueEmail();
        String userId = read(call(post("/api/v1/staff-users").with(staff(admin, "FACTORY_HUB_SUPER_ADMIN",
                "staff-user:manage")), Map.of("email", email, "displayName", "Only Admin", "roles",
                List.of("FACTORY_HUB_SUPER_ADMIN"))).andExpect(status().isCreated()).andReturn(), "$.id");
        mvc.perform(post("/api/v1/staff-users/" + userId + "/deactivate")
                        .with(staff(admin, "FACTORY_HUB_SUPER_ADMIN", "staff-user:manage")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("LAST_SUPER_ADMIN"));
    }

    @Test
    void auditEntriesCannotBeChangedOrDeleted() {
        // The API's role may only read and add (D-63); the trigger also refuses the owner.
        jdbc.update("""
                insert into audit_log.audit_entry (id, occurred_at, actor_type, action, record_type, record_id)
                values (gen_random_uuid(), now(), 'SYSTEM', 'TEST', 'test', 'x')""");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                "update audit_log.audit_entry set action = 'CHANGED' where action = 'TEST'"))
                .hasMessageMatching("(?s).*(append-only|permission denied).*");
        org.assertj.core.api.Assertions.assertThatThrownBy(() -> jdbc.update(
                "delete from audit_log.audit_entry where action = 'TEST'"))
                .hasMessageMatching("(?s).*(append-only|permission denied).*");
    }

    // ---- Helpers -----------------------------------------------------------------------------------

    private String requestRegistrationLink(String email, String audience) throws Exception {
        call(post("/api/v1/auth/registration-links"), Map.of("email", email, "audience", audience))
                .andExpect(status().isAccepted());
        return tokenIn(lastEmailTo(email));
    }

    private void signUpCustomer(String token, String companyName, String mobile) throws Exception {
        call(post("/api/v1/auth/signup/customer"), customerForm(token, companyName, mobile, "EMAIL"))
                .andExpect(status().isCreated());
    }

    private static Map<String, Object> customerForm(String token, String companyName, String mobile, String channel) {
        return Map.of("token", token, "companyName", companyName, "contactName", "Priya Shah", "mobile", mobile,
                "location", "Pune", "primaryIndustry", "Automotive", "password", PASSWORD, "otpChannel", channel);
    }

    private static Map<String, Object> vendorForm(String token, String gstin, String mobile) {
        return Map.of("token", token, "companyName", "Deccan Machining " + mobile, "contactName", "Vikram Patil",
                "mobile", mobile, "gstin", gstin, "factoryLocation", "Chakan MIDC, Pune", "password", PASSWORD,
                "otpChannel", "EMAIL");
    }

    private org.springframework.test.web.servlet.ResultActions call(MockHttpServletRequestBuilder request,
            Map<String, ?> body) throws Exception {
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(toJson(body)));
    }

    private static String toJson(Map<String, ?> body) {
        return tools.jackson.databind.json.JsonMapper.builder().build().writeValueAsString(body);
    }

    /** An active staff account to act as; the role in the token is what the API checks. */
    private UUID staffUser(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into iam.user_account (id, email, display_name, audience, status, created_at, updated_at, version)
                values (?, ?, ?, 'FACTORY_HUB', 'ACTIVE', now(), now(), 0)""", id, uniqueEmail(), name);
        return id;
    }

    private static RequestPostProcessor staff(UUID userId, String role, String permission) {
        return jwt().jwt(token -> token.subject(userId.toString()))
                .authorities(new SimpleGrantedAuthority("ROLE_" + role), new SimpleGrantedAuthority("PERM_" + permission));
    }

    private OutgoingEmail lastEmailTo(String to) {
        List<OutgoingEmail> sent = ((FakeEmailChannel) emailChannel).sent();
        for (int i = sent.size() - 1; i >= 0; i--) {
            if (sent.get(i).to().equalsIgnoreCase(to)) {
                return sent.get(i);
            }
        }
        throw new AssertionError("No email to " + to);
    }

    private String lastSmsCode(String toMobile) {
        List<OutgoingSms> sent = ((FakeSmsChannel) smsChannel).sent();
        for (int i = sent.size() - 1; i >= 0; i--) {
            if (sent.get(i).toMobile().equals(toMobile)) {
                Matcher matcher = CODE.matcher(sent.get(i).text());
                assertThat(matcher.find()).isTrue();
                return matcher.group(1);
            }
        }
        throw new AssertionError("No SMS to " + toMobile);
    }

    private static String tokenIn(OutgoingEmail email) {
        Matcher matcher = TOKEN.matcher(email.body());
        assertThat(matcher.find()).as("link in email body").isTrue();
        return matcher.group(1);
    }

    private static String read(MvcResult result, String path) throws Exception {
        Object value = JsonPath.read(result.getResponse().getContentAsString(), path);
        return String.valueOf(value);
    }

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    private static String uniqueEmail() {
        return "user" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private static String uniqueMobile() {
        return "9" + String.format("%09d", ThreadLocalRandom.current().nextInt(1_000_000_000));
    }

    private static byte[] base32Decode(String value) {
        String alphabet = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567";
        ByteBuffer out = ByteBuffer.allocate(value.length() * 5 / 8);
        int buffer = 0;
        int bits = 0;
        for (char c : value.toCharArray()) {
            buffer = (buffer << 5) | alphabet.indexOf(c);
            bits += 5;
            if (bits >= 8) {
                out.put((byte) (buffer >> (bits - 8)));
                bits -= 8;
            }
        }
        return out.array();
    }

    private static String totp(byte[] secret, Instant now) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA1");
        mac.init(new SecretKeySpec(secret, "HmacSHA1"));
        byte[] hash = mac.doFinal(ByteBuffer.allocate(8).putLong(now.getEpochSecond() / 30).array());
        int offset = hash[hash.length - 1] & 0x0f;
        int binary = ((hash[offset] & 0x7f) << 24) | ((hash[offset + 1] & 0xff) << 16)
                | ((hash[offset + 2] & 0xff) << 8) | (hash[offset + 3] & 0xff);
        return String.format("%06d", binary % 1_000_000);
    }
}
