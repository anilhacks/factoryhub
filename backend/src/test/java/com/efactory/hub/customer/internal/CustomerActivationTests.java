package com.efactory.hub.customer.internal;

import com.efactory.hub.notification.internal.EmailChannel;
import com.efactory.hub.notification.internal.FakeChannels.FakeEmailChannel;
import com.efactory.hub.notification.internal.OutgoingEmail;
import com.efactory.hub.workflow.WorkflowEngine;
import com.jayway.jsonpath.JsonPath;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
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
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.hamcrest.Matchers.hasSize;
import static org.hamcrest.Matchers.matchesPattern;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Third increment (D-28) end to end through the HTTP API: needs profile, RM and engineer assignment,
 * payment terms, NDA and MSA from templates, signed copies checked by Sales, activation with the Customer ID,
 * the RFQ gate, and renewal and expiry of agreements.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"local", "test"})
class CustomerActivationTests {

    private static final String PASSWORD = "copper lathe morning 42";
    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");
    private static final Pattern CODE = Pattern.compile("code is (\\d{6})");

    private final HttpClient http = HttpClient.newHttpClient();

    @Autowired
    MockMvc mvc;

    @Autowired
    JdbcTemplate jdbc;

    @Autowired
    JsonMapper json;

    @Autowired
    StringRedisTemplate redis;

    @Autowired
    EmailChannel emailChannel;

    @Autowired
    WorkflowEngine workflow;

    @Autowired
    AgreementService agreementService;

    @Autowired
    TransactionTemplate transactions;

    @BeforeEach
    void resetRateLimits() {
        Set<String> keys = redis.keys("iam:*link:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    @Test
    void aVerifiedCustomerIsProfiledSignsAgreementsAndIsActivated() throws Exception {
        Session customer = kycVerifiedCustomer();
        UUID customerId = UUID.fromString(customer.tenantId);
        UUID managerId = staffUser("Rhea Sales", "FACTORY_HUB_SALES");
        UUID engineerId = staffUser("Arjun Engineer", "FACTORY_HUB_TECH_SALES");
        RequestPostProcessor manager = staff(managerId, "FACTORY_HUB_SALES", "customer:manage", "customer:view");
        String base = "/api/v1/customers/" + customerId;

        // After KYC the customer sees the next steps; RFQs stay closed until the agreements are signed.
        call(customer, get("/api/v1/customers/me/account"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("KYC_VERIFIED"))
                .andExpect(jsonPath("$.paymentTerms.editable").value(true))
                .andExpect(jsonPath("$.rfq.allowed").value(false))
                .andExpect(jsonPath("$.rfq.code").value("AGREEMENTS_NOT_SIGNED"))
                .andExpect(jsonPath("$.steps[0].state").value("DONE"));
        // Customers cannot do the back office steps, and staff without customer:manage cannot either.
        call(customer, put(base + "/needs-profile"), Map.of("processes", List.of("CNC")))
                .andExpect(status().isForbidden());
        mvc.perform(json(put(base + "/needs-profile"), Map.of("processes", List.of("CNC")))
                        .with(staff(UUID.randomUUID(), "FACTORY_HUB_TECH_SALES", "customer:view")))
                .andExpect(status().isForbidden());

        // Agreements wait for the needs profile (ST-07.1).
        mvc.perform(post(base + "/agreements/send").with(manager)).andExpect(status().isConflict());
        mvc.perform(json(put(base + "/needs-profile"), Map.of("processes", List.of())).with(manager))
                .andExpect(status().isBadRequest());
        mvc.perform(json(put(base + "/needs-profile"), Map.of("processes", List.of("CNC", "OTHER"))).with(manager))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("OTHER_PROCESS_REQUIRED"));
        mvc.perform(json(put(base + "/needs-profile"), Map.of("processes", List.of("CNC", "VMC"),
                        "materials", "EN8, SS304", "monthlyVolume", "2,000 parts", "tolerances", "±0.02 mm"))
                        .with(manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROFILED"))
                .andExpect(jsonPath("$.needsProfile.processes", hasSize(2)));

        // RM chosen by hand, engineer by load (ST-07.2); the customer sees both.
        mvc.perform(post(base + "/activate").with(manager)).andExpect(status().isConflict());
        mvc.perform(get("/api/v1/customers/assignment-candidates").with(manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.relationshipManagers[*].userId", hasItem(managerId.toString())))
                .andExpect(jsonPath("$.engineers[*].userId", hasItem(engineerId.toString())));
        mvc.perform(json(put(base + "/assignment"), Map.of("rmUserId", engineerId.toString())).with(manager))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("ASSIGNEE_NOT_ELIGIBLE"));
        mvc.perform(json(put(base + "/assignment"), Map.of("rmUserId", managerId.toString())).with(manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.relationshipManager.name").value("Rhea Sales"));
        mvc.perform(post(base + "/assignment/auto").with(manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.engineer.userId").isNotEmpty());
        assertThat(count("select count(*) from customer.assignment_history where customer_id = ?", customerId))
                .isEqualTo(2);

        // The customer chooses the payment terms (ST-07.3).
        call(customer, put("/api/v1/customers/me/payment-terms"), Map.of("terms", "MILESTONE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.paymentTerms.terms").value("MILESTONE"));

        // NDA and MSA are generated from the templates and sent (ST-08.1).
        MvcResult sent = mvc.perform(post(base + "/agreements/send").with(manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("AGREEMENTS_PENDING"))
                .andExpect(jsonPath("$.agreements", hasSize(2)))
                .andExpect(jsonPath("$.agreements[0].status").value("SENT"))
                .andReturn();
        assertThat(lastEmailTo(customer.email).subject()).isEqualTo("Please sign your factoryHub NDA and MSA");
        String account = sent.getResponse().getContentAsString();
        String ndaId = agreementId(account, "NDA", 1);
        String msaId = agreementId(account, "MSA", 1);
        String ndaFile = JsonPath.read(account, "$.agreements[?(@.kind == 'NDA')].generatedFileId").toString()
                .replaceAll("[\\[\\]\"]", "");
        String pdfText = pdfText(customer, ndaFile);
        assertThat(pdfText).contains("Test Company").contains("Plot 7, Hinjewadi").contains("PLACEHOLDER");
        assertThat(pdfText).doesNotContain("{{");

        // The customer uploads signed copies; a check task opens.
        call(customer, get("/api/v1/customers/me/account"), null)
                .andExpect(jsonPath("$.agreements[?(@.kind == 'NDA')].canUploadSignedCopy", hasItem(true)));
        signedCopy(customer, ndaId).andExpect(status().isOk());
        signedCopy(customer, msaId).andExpect(status().isOk());
        assertThat(openTasks(customerId, "check-agreements")).isEqualTo(1);

        // A rejection needs a reason and goes back to the customer (ST-08.2).
        decide(manager, base, ndaId, Map.of("approve", false)).andExpect(status().isBadRequest());
        decide(manager, base, ndaId, Map.of("approve", false, "reason", "Page 2 is not signed"))
                .andExpect(status().isOk());
        assertThat(lastEmailTo(customer.email).body()).contains("Page 2 is not signed");
        signedCopy(customer, ndaId).andExpect(status().isOk());
        decide(manager, base, ndaId, Map.of("approve", true)).andExpect(status().isOk());
        LocalDate today = AccountRules.today();
        decide(manager, base, msaId, Map.of("approve", true, "validFrom", today.toString(),
                        "validUntil", today.plusYears(2).toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agreements[?(@.kind == 'NDA')].validUntil",
                        hasItem(today.plusYears(3).toString())))
                .andExpect(jsonPath("$.activationMissing", hasSize(0)));
        assertThat(openTasks(customerId, "check-agreements")).isZero();
        assertThat(openTasks(customerId, "activate-account")).isEqualTo(1);

        // Activation issues the Customer ID and opens RFQs (ST-08.3, ST-08.4).
        mvc.perform(post(base + "/activate").with(manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCOUNT_ACTIVE"))
                .andExpect(jsonPath("$.customerNumber", matchesPattern("EFG-CLT-\\d{4,}")))
                .andExpect(jsonPath("$.rfq.allowed").value(true));
        assertThat(lastEmailTo(customer.email).subject()).isEqualTo("Welcome to factoryHub");
        assertThat(lastEmailTo(customer.email).body()).contains("Rhea Sales");
        assertThat(openTasks(customerId, "activate-account")).isZero();
        assertThat(workflow.checkGate("customer-may-raise-rfq", customerId).passed()).isTrue();
        call(customer, put("/api/v1/customers/me/payment-terms"), Map.of("terms", "ADVANCE"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("TERMS_LOCKED"));
        mvc.perform(get(base).with(manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.account.customerNumber").isNotEmpty());
        assertThat(count("select count(*) from audit_log.audit_entry where record_id = ? and action in"
                + " ('CUSTOMER_NEEDS_PROFILE_SAVED', 'CUSTOMER_ASSIGNED', 'CUSTOMER_PAYMENT_TERMS_CHOSEN',"
                + " 'AGREEMENT_SENT', 'AGREEMENT_VERIFIED', 'AGREEMENT_REJECTED', 'CUSTOMER_ACTIVATED')",
                customer.tenantId)).isGreaterThanOrEqualTo(9);

        // 30 days before the NDA ends, a renewal task opens and the RM is told (ST-03.5).
        jdbc.update("update customer.agreement set valid_from = ?, valid_until = ? where id = ?::uuid",
                today.minusYears(3), today.plusDays(10), ndaId);
        transactions.executeWithoutResult(status -> agreementService.expire(today));
        assertThat(openTasks(customerId, "renew-nda")).isEqualTo(1);
        assertThat(lastEmailTo(email(managerId)).subject()).startsWith("Renew the Mutual NDA");

        // Once it ends, the NDA expires and RFQs are paused.
        jdbc.update("update customer.agreement set valid_until = ? where id = ?::uuid", today, ndaId);
        transactions.executeWithoutResult(status -> agreementService.expire(today));
        assertThat(workflow.checkGate("customer-may-raise-rfq", customerId).code()).isEqualTo("AGREEMENT_EXPIRED");
        call(customer, get("/api/v1/customers/me/account"), null)
                .andExpect(jsonPath("$.rfq.allowed").value(false))
                .andExpect(jsonPath("$.rfq.code").value("AGREEMENT_EXPIRED"));

        // The renewal is a new revision; once verified, the old one is superseded and RFQs reopen.
        MvcResult renewed = mvc.perform(post(base + "/agreements/NDA/renew").with(manager))
                .andExpect(status().isOk()).andReturn();
        mvc.perform(post(base + "/agreements/NDA/renew").with(manager))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RENEWAL_IN_PROGRESS"));
        String renewalId = agreementId(renewed.getResponse().getContentAsString(), "NDA", 2);
        signedCopy(customer, renewalId).andExpect(status().isOk());
        decide(manager, base, renewalId, Map.of("approve", true)).andExpect(status().isOk());
        assertThat(jdbc.queryForObject("select status from customer.agreement where id = ?::uuid", String.class,
                ndaId)).isEqualTo("SUPERSEDED");
        assertThat(openTasks(customerId, "renew-nda")).isZero();
        assertThat(workflow.checkGate("customer-may-raise-rfq", customerId).passed()).isTrue();
    }

    @Test
    void templatesAreVersionedAndOnlyUseKnownFields() throws Exception {
        RequestPostProcessor admin = staff(UUID.randomUUID(), "FACTORY_HUB_ADMIN", "template:manage");
        String url = "/api/v1/settings/templates/CUSTOMER_NDA";
        MvcResult current = mvc.perform(get(url).with(admin)).andExpect(status().isOk()).andReturn();
        String body = JsonPath.read(current.getResponse().getContentAsString(), "$.body");
        int version = JsonPath.read(current.getResponse().getContentAsString(), "$.currentVersion");

        mvc.perform(get(url).with(staff(UUID.randomUUID(), "FACTORY_HUB_SALES", "customer:manage")))
                .andExpect(status().isForbidden());
        mvc.perform(json(put(url), Map.of("body", body + "\n{{customer.creditLimit}}")).with(admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("TEMPLATE_FIELD_UNKNOWN"))
                .andExpect(jsonPath("$.missing", hasItem("customer.creditLimit")));
        mvc.perform(json(put(url), Map.of("body", body, "changeNote", "Saved again by a test")).with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentVersion").value(version + 1))
                .andExpect(jsonPath("$.versions[0].changeNote").value("Saved again by a test"));
        mvc.perform(get(url + "?version=" + version).with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shownVersion").value(version));
        mvc.perform(json(post(url + "/preview"), Map.of("body", "# Preview\n{{customer.legalName}}")).with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.purpose").value("TEMPLATE_PREVIEW"));
    }

    // ---- Helpers -----------------------------------------------------------------------------------

    record Session(String email, String accessToken, String tenantId) {
    }

    /** A customer signed up through the API, with KYC details and status set directly (tested elsewhere). */
    private Session kycVerifiedCustomer() throws Exception {
        String email = "user" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
        anonymous(post("/api/v1/auth/registration-links"), Map.of("email", email, "audience", "CUSTOMER"))
                .andExpect(status().isAccepted());
        Matcher token = TOKEN.matcher(lastEmailTo(email).body());
        assertThat(token.find()).isTrue();
        MvcResult step = anonymous(post("/api/v1/auth/signup/customer"), Map.of("token", token.group(1),
                "companyName", "Acme Gears " + UUID.randomUUID().toString().substring(0, 8), "contactName",
                "Priya Shah", "mobile", "9" + String.format("%09d", ThreadLocalRandom.current().nextInt(1_000_000_000)),
                "location", "Pune", "primaryIndustry", "Automotive", "password", PASSWORD, "otpChannel", "EMAIL"))
                .andExpect(status().isCreated()).andReturn();
        Matcher code = CODE.matcher(lastEmailTo(email).body());
        assertThat(code.find()).isTrue();
        MvcResult session = anonymous(post("/api/v1/auth/otp/verify"), Map.of("challengeId",
                JsonPath.read(step.getResponse().getContentAsString(), "$.nextStep.challengeId"),
                "code", code.group(1))).andExpect(status().isOk()).andReturn();
        String body = session.getResponse().getContentAsString();
        Session customer = new Session(email, JsonPath.read(body, "$.accessToken"),
                JsonPath.read(body, "$.user.tenantId"));
        UUID id = UUID.fromString(customer.tenantId);
        jdbc.update("""
                update customer.customer set status = 'KYC_VERIFIED', legal_name = 'Test Company Private Limited',
                  gstin = '27AAACT1234A1Z5', pan = 'AAACT1234A', kyc_verified_at = now() where id = ?""", id);
        jdbc.update("""
                insert into customer.customer_address (id, customer_id, kind, address_line, city, state, pincode,
                  sort_order, created_at, updated_at, version)
                values (?, ?, 'REGISTERED', 'Plot 7, Hinjewadi', 'Pune', 'Maharashtra', '411057', 0, now(), now(), 0)""",
                UUID.randomUUID(), id);
        return customer;
    }

    private UUID staffUser(String name, String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into iam.user_account (id, email, display_name, audience, status, created_at, updated_at, version)
                values (?, ?, ?, 'FACTORY_HUB', 'ACTIVE', now(), now(), 0)""", id,
                "staff" + id.toString().substring(0, 8) + "@example.com", name);
        jdbc.update("insert into iam.user_role (user_id, role_code, granted_at) values (?, ?, now())", id, role);
        return id;
    }

    private String email(UUID userId) {
        return jdbc.queryForObject("select email from iam.user_account where id = ?", String.class, userId);
    }

    private static String agreementId(String account, String kind, int revision) {
        List<String> ids = JsonPath.read(account, "$.agreements[?(@.kind == '" + kind + "' && @.revision == "
                + revision + ")].id");
        assertThat(ids).hasSize(1);
        return ids.getFirst();
    }

    private ResultActions signedCopy(Session customer, String agreementId) throws Exception {
        return call(customer, put("/api/v1/customers/me/agreements/" + agreementId + "/signed-copy"),
                Map.of("fileId", upload(customer, "CUSTOMER_AGREEMENT", "signed.pdf")));
    }

    private ResultActions decide(RequestPostProcessor manager, String base, String agreementId,
            Map<String, Object> body) throws Exception {
        return mvc.perform(json(post(base + "/agreements/" + agreementId + "/decision"), new HashMap<>(body))
                .with(manager));
    }

    private String pdfText(Session user, String fileId) throws Exception {
        MvcResult link = call(user, post("/api/v1/files/" + fileId + "/download-url"), null)
                .andExpect(status().isOk()).andReturn();
        String url = JsonPath.read(link.getResponse().getContentAsString(), "$.url");
        byte[] pdf = http.send(HttpRequest.newBuilder(URI.create(url)).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray()).body();
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(document);
        }
    }

    /** Uploads a small PDF the way the web app does and returns its file ID. */
    private String upload(Session user, String purpose, String fileName) throws Exception {
        byte[] content = ("%PDF-1.7\n" + fileName + "\n%%EOF").getBytes();
        MvcResult started = call(user, post("/api/v1/files/uploads"), Map.of("purpose", purpose, "fileName", fileName,
                "contentType", "application/pdf", "sizeBytes", content.length))
                .andExpect(status().isCreated()).andReturn();
        String fileId = JsonPath.read(started.getResponse().getContentAsString(), "$.fileId");
        String sha256 = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(content));
        MvcResult part = call(user, post("/api/v1/files/uploads/" + fileId + "/parts"), Map.of("partNumber", 1,
                "sha256", sha256)).andExpect(status().isOk()).andReturn();
        String body = part.getResponse().getContentAsString();
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(JsonPath.read(body, "$.url")))
                .PUT(HttpRequest.BodyPublishers.ofByteArray(content));
        Map<String, String> headers = JsonPath.read(body, "$.headers");
        headers.forEach(request::header);
        assertThat(http.send(request.build(), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
        call(user, post("/api/v1/files/uploads/" + fileId + "/complete"), null).andExpect(status().isOk());
        return fileId;
    }

    private int openTasks(UUID recordId, String taskCode) {
        return count("select count(*) from wf.task where record_id = ? and task_code = ? and status = 'OPEN'",
                recordId, taskCode);
    }

    private ResultActions call(Session user, MockHttpServletRequestBuilder request, Map<String, ?> body)
            throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, Map<String, ?> body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }

    private ResultActions anonymous(MockHttpServletRequestBuilder request, Map<String, ?> body) throws Exception {
        return mvc.perform(json(request, body));
    }

    private static RequestPostProcessor staff(UUID userId, String role, String... permissions) {
        List<SimpleGrantedAuthority> authorities = new java.util.ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
        for (String permission : permissions) {
            authorities.add(new SimpleGrantedAuthority("PERM_" + permission));
        }
        return jwt().jwt(token -> token.subject(userId.toString()).claim("aud_type", "FACTORY_HUB"))
                .authorities(authorities.toArray(new SimpleGrantedAuthority[0]));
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

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }
}
