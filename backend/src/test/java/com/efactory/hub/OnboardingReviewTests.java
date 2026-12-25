package com.efactory.hub;

import com.efactory.hub.notification.internal.EmailChannel;
import com.efactory.hub.notification.internal.FakeChannels.FakeEmailChannel;
import com.efactory.hub.notification.internal.FakeChannels.FakeSmsChannel;
import com.efactory.hub.notification.internal.OutgoingEmail;
import com.efactory.hub.notification.internal.OutgoingSms;
import com.efactory.hub.notification.internal.SmsChannel;
import com.efactory.hub.workflow.WorkflowEngine;
import com.jayway.jsonpath.JsonPath;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.request.RequestPostProcessor;
import tools.jackson.databind.json.JsonMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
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
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Second increment (D-22) end to end through the HTTP API, with real sign-ups, storage, database and the
 * fake email, SMS and GSTIN/PAN services: customer KYC review, vendor application and desk screening,
 * the task inbox, workflow gates and team management.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"local", "test"})
class OnboardingReviewTests {

    private static final String PASSWORD = "copper lathe morning 42";
    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");
    private static final Pattern CODE = Pattern.compile("code is (\\d{6})");
    private static final String BASE36 = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ";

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
    SmsChannel smsChannel;

    @Autowired
    WorkflowEngine workflow;

    @BeforeEach
    void resetRateLimits() {
        Set<String> keys = redis.keys("iam:*link:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    // ---- Customer KYC (ST-06.3 to ST-06.5) -------------------------------------------------------------

    @Test
    void customerKycIsCheckedReturnedForCorrectionAndVerified() throws Exception {
        Session customer = signUpCustomer();
        RequestPostProcessor reviewer = staff("FACTORY_HUB_SALES", "kyc:review", "customer:view");

        call(customer, get("/api/v1/customers/me/kyc"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LEAD"))
                .andExpect(jsonPath("$.editable").value(true))
                .andExpect(jsonPath("$.checklist", hasSize(4)))
                .andExpect(jsonPath("$.missing", hasItem("GSTIN")));

        // Submitting before the checklist is complete is refused with the list of what is missing.
        call(customer, post("/api/v1/customers/me/kyc/submit"), null)
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KYC_INCOMPLETE"))
                .andExpect(jsonPath("$.missing", hasItem("Cancelled cheque or bank letter")));

        String gstin = gstin();
        String pan = gstin.substring(2, 12);
        call(customer, put("/api/v1/customers/me/kyc/profile"), Map.of("legalName", "Test Company " + pan,
                "gstin", gstin, "pan", pan, "cin", "U29100MH2010PTC123456",
                "addresses", List.of(Map.of("kind", "FACTORY", "addressLine", "Plot 12, MIDC Bhosari", "city", "Pune",
                        "state", "Maharashtra", "pincode", "411026")),
                "bankAccountName", "Test Company", "bankAccountNumber", "50100123456789", "bankIfsc", "HDFC0001234",
                "bankName", "HDFC Bank"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.addresses", hasSize(1)));
        Map<String, String> documentIds = new java.util.HashMap<>();
        for (String code : List.of("GST_CERTIFICATE", "PAN_CARD", "INCORPORATION_CERTIFICATE", "BANK_PROOF")) {
            String fileId = upload(customer, "CUSTOMER_KYC", code.toLowerCase() + ".pdf");
            MvcResult attached = call(customer, put("/api/v1/customers/me/kyc/documents/" + code),
                    Map.of("fileId", fileId)).andExpect(status().isOk()).andReturn();
            documentIds.put(code, JsonPath.read(attached.getResponse().getContentAsString(),
                    "$.checklist[?(@.code == '" + code + "')].document.id").toString().replaceAll("[\\[\\]\"]", ""));
        }

        call(customer, post("/api/v1/customers/me/kyc/submit"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("KYC_SUBMITTED"))
                .andExpect(jsonPath("$.editable").value(false));
        call(customer, put("/api/v1/customers/me/kyc/profile"), Map.of("legalName", "Changed"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KYC_LOCKED"));

        // A review task opened for staff who review KYC, and nobody else.
        mvc.perform(get("/api/v1/tasks").with(reviewer))
                .andExpect(jsonPath("$[?(@.recordId == '" + customer.tenantId + "')].title", hasItem("Review KYC")));
        mvc.perform(get("/api/v1/tasks").with(staff("FACTORY_HUB_VENDOR_MANAGER", "vendor:screen")))
                .andExpect(jsonPath("$[?(@.recordId == '" + customer.tenantId + "')]", hasSize(0)));
        // Customers cannot see the back office.
        call(customer, get("/api/v1/customers"), null).andExpect(status().isForbidden());
        call(customer, get("/api/v1/tasks"), null).andExpect(status().isForbidden());

        // GSTIN and PAN were checked on submission, with the legal names compared.
        String detail = "/api/v1/customers/" + customer.tenantId;
        mvc.perform(get(detail).with(reviewer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taxCheck.gstinStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.taxCheck.panStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.taxCheck.nameMatchScore").value(100))
                .andExpect(jsonPath("$.actions", hasItem("verify-kyc")));

        // Every document needs a decision; a rejection needs a reason.
        decision(reviewer, "VERIFY", customer).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KYC_REVIEW_INCOMPLETE"));
        decide(reviewer, customer, documentIds.get("BANK_PROOF"), false, null)
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("REASON_REQUIRED"));
        decide(reviewer, customer, documentIds.get("BANK_PROOF"), false, "Cheque is not cancelled")
                .andExpect(status().isOk());
        for (String code : List.of("GST_CERTIFICATE", "PAN_CARD", "INCORPORATION_CERTIFICATE")) {
            decide(reviewer, customer, documentIds.get(code), true, null).andExpect(status().isOk());
        }
        decision(reviewer, "VERIFY", customer).andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KYC_DOCUMENT_REJECTED"));
        decision(reviewer, "RETURN", customer)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.status").value("KYC_REJECTED"));
        assertThat(lastEmailTo(customer.email).body()).contains("Cheque is not cancelled");
        assertThat(count("select count(*) from wf.task where record_id = ? and status = 'OPEN'",
                UUID.fromString(customer.tenantId))).isZero();

        // The customer replaces only the rejected document, then submits again.
        call(customer, get("/api/v1/customers/me/kyc"), null)
                .andExpect(jsonPath("$.missing", hasItem("Cancelled cheque or bank letter (upload a corrected file)")))
                .andExpect(jsonPath("$.rejectionReason", startsWith("- Cancelled cheque or bank letter")));
        call(customer, put("/api/v1/customers/me/kyc/documents/PAN_CARD"),
                Map.of("fileId", upload(customer, "CUSTOMER_KYC", "pan2.pdf")))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("KYC_DOCUMENT_APPROVED"));
        call(customer, put("/api/v1/customers/me/kyc/documents/BANK_PROOF"),
                Map.of("fileId", upload(customer, "CUSTOMER_KYC", "cheque.pdf"))).andExpect(status().isOk());
        call(customer, post("/api/v1/customers/me/kyc/submit"), null)
                .andExpect(jsonPath("$.status").value("KYC_SUBMITTED"));

        decide(reviewer, customer, documentIds.get("BANK_PROOF"), true, null).andExpect(status().isOk());
        decision(reviewer, "VERIFY", customer)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.customer.status").value("KYC_VERIFIED"))
                .andExpect(jsonPath("$.history[0].toStatus").value("KYC_VERIFIED"));
        assertThat(lastEmailTo(customer.email).subject()).isEqualTo("Your KYC is verified");

        // Every action was logged by the workflow engine, and every change audited.
        assertThat(count("select count(*) from wf.transition_log where record_id = ?",
                UUID.fromString(customer.tenantId))).isEqualTo(4);
        assertThat(count("select count(*) from audit_log.audit_entry where record_id = ? and action like 'KYC_%'",
                customer.tenantId)).isGreaterThanOrEqualTo(10);

        // Hard gate (FR-WF-02): KYC alone does not open RFQs; NDA and MSA are still needed.
        assertThat(workflow.checkGate("customer-may-raise-rfq", UUID.fromString(customer.tenantId)).code())
                .isEqualTo("AGREEMENTS_NOT_SIGNED");
    }

    @Test
    void theKycChecklistIsMaintainedByAdmins() throws Exception {
        mvc.perform(post("/api/v1/settings/kyc-requirements").with(staff("FACTORY_HUB_SALES", "kyc:review"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "MSME certificate", "mandatory", false,
                                "active", true, "sortOrder", 50))))
                .andExpect(status().isForbidden());
        String name = "Factory licence " + UUID.randomUUID().toString().substring(0, 6);
        MvcResult created = mvc.perform(post("/api/v1/settings/kyc-requirements")
                        .with(staff("FACTORY_HUB_ADMIN", "masters:manage"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", name, "mandatory", false, "active", true,
                                "sortOrder", 50))))
                .andExpect(status().isCreated()).andReturn();
        String id = JsonPath.read(created.getResponse().getContentAsString(), "$.id");
        mvc.perform(put("/api/v1/settings/kyc-requirements/" + id).with(staff("FACTORY_HUB_ADMIN", "masters:manage"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", name, "mandatory", false, "active", false,
                                "sortOrder", 50))))
                .andExpect(status().isOk()).andExpect(jsonPath("$.active").value(false));
    }

    // ---- Vendor application and desk screening (ST-09.2 to ST-09.6) -----------------------------------

    @Test
    void vendorApplicationIsCheckedForCompletenessThenDeskScreened() throws Exception {
        String gstin = gstin();
        Session vendor = signUpVendor(gstin);
        RequestPostProcessor screener = staff("FACTORY_HUB_VENDOR_MANAGER", "vendor:screen", "vendor:view");
        String base = "/api/v1/vendors/me/application";

        // Submitting an empty application moves it to Documents Incomplete and tells the vendor what is missing.
        call(vendor, post(base + "/submit"), null)
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DOCUMENTS_INCOMPLETE"))
                .andExpect(jsonPath("$.missing", hasItem("At least one machine")))
                .andExpect(jsonPath("$.editable").value(true));
        assertThat(lastEmailTo(vendor.email).body()).contains("- At least one machine");

        call(vendor, put(base), fields("legalName", "Test Company " + gstin.substring(2, 12),
                "pan", gstin.substring(2, 12), "udyamNumber", "UDYAM-MH-26-0012345",
                "factoryAddress", "Gat 45, Chakan MIDC Phase II", "factoryCity", "Pune", "factoryState", "Maharashtra",
                "factoryPincode", "410501", "bankAccountName", "Deccan Machining", "bankAccountNumber", "000123456789",
                "bankIfsc", "SBIN0001234", "bankName", "State Bank of India"))
                .andExpect(status().isOk());
        call(vendor, put(base + "/contacts"), Map.of("contacts", List.of(Map.of("name", "Anita Kulkarni",
                "designation", "Quality head", "email", "anita@example.com", "mobile", uniqueMobile()))))
                .andExpect(jsonPath("$.contacts", hasSize(2)));
        MvcResult withMachines = call(vendor, post(base + "/machines"), Map.of("machines", List.of(
                Map.of("machineType", "VMC", "make", "BFW", "model", "BMV 45", "quantity", 2,
                        "bedSize", "800 x 450 mm", "precision", "±0.01 mm"),
                Map.of("machineType", "CNC lathe", "make", "Ace Micromatic", "model", "LT-20", "quantity", 3,
                        "bedSize", "Ø 400 x 600 mm", "precision", "±0.02 mm"))))
                .andExpect(jsonPath("$.machines", hasSize(2))).andReturn();
        List<String> machineIds = JsonPath.read(withMachines.getResponse().getContentAsString(), "$.machines[*].id");
        for (String code : List.of("GST_CERTIFICATE", "PAN_CARD", "BANK_PROOF")) {
            call(vendor, put(base + "/documents/" + code), Map.of("fileId", upload(vendor, "VENDOR_DOCUMENT",
                    code.toLowerCase() + ".pdf"))).andExpect(status().isOk());
        }
        call(vendor, post(base + "/submit"), null)
                .andExpect(jsonPath("$.status").value("APPLIED"))
                .andExpect(jsonPath("$.submittedAt").isNotEmpty())
                .andExpect(jsonPath("$.missing", hasSize(0)));
        call(vendor, put(base), Map.of("legalName", "Changed"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("APPLICATION_LOCKED"));

        // Screening cannot complete until tax IDs, machines, skills and tier are settled.
        String staffBase = "/api/v1/vendors/" + vendor.tenantId;
        mvc.perform(post(staffBase + "/screening/complete").with(screener))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SCREENING_INCOMPLETE"))
                .andExpect(jsonPath("$.missing", hasItem("Preliminary machining tier")));
        mvc.perform(post(staffBase + "/screening/tax-id-check").with(screener))
                .andExpect(jsonPath("$.screening.gstinStatus").value("ACTIVE"))
                .andExpect(jsonPath("$.screening.nameMatchScore").value(100));
        claim(screener, staffBase, machineIds.get(0), false, null).andExpect(status().isBadRequest());
        claim(screener, staffBase, machineIds.get(0), false, "Share a photo of the BMV 45 nameplate")
                .andExpect(status().isOk());
        claim(screener, staffBase, machineIds.get(1), true, null).andExpect(status().isOk());

        // Returned to the vendor, who answers and submits again.
        mvc.perform(post(staffBase + "/return").with(screener).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("reason", "Please answer the query on the VMC"))))
                .andExpect(jsonPath("$.vendor.status").value("DOCUMENTS_INCOMPLETE"));
        call(vendor, get(base), null)
                .andExpect(jsonPath("$.returnReason").value("Please answer the query on the VMC"))
                .andExpect(jsonPath("$.machines[0].claimStatus").value("QUERIED"));
        call(vendor, put(base + "/machines/" + machineIds.get(0)), Map.of("machineType", "VMC", "make", "BFW",
                "model", "BMV 45 TC20", "quantity", 2, "bedSize", "800 x 450 mm", "precision", "±0.01 mm"))
                .andExpect(jsonPath("$.machines[0].claimStatus").value("PENDING"));
        call(vendor, post(base + "/submit"), null).andExpect(jsonPath("$.status").value("APPLIED"));

        // Tiers are admin-maintained (none preset, O-09); screeners cannot create them.
        mvc.perform(post("/api/v1/settings/tiers").with(screener).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "Tier X", "active", true, "sortOrder", 1))))
                .andExpect(status().isForbidden());
        MvcResult tier = mvc.perform(post("/api/v1/settings/tiers").with(staff("FACTORY_HUB_ADMIN", "masters:manage"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("name", "Precision " + UUID.randomUUID()
                                .toString().substring(0, 6), "description", "±0.01 mm and better", "active", true,
                                "sortOrder", 1))))
                .andExpect(status().isCreated()).andReturn();
        String tierId = JsonPath.read(tier.getResponse().getContentAsString(), "$.id");
        String cnc = jdbc.queryForObject("select id::text from vendor.skill_tag where code = 'CNC'", String.class);

        claim(screener, staffBase, machineIds.get(0), true, null).andExpect(status().isOk());
        mvc.perform(put(staffBase + "/screening").with(screener).contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("skillIds", List.of(cnc), "tierId", tierId,
                                "note", "Strong VMC capacity"))))
                .andExpect(jsonPath("$.screening.open", hasSize(0)));
        mvc.perform(post(staffBase + "/screening/complete").with(screener))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vendor.status").value("DESK_SCREENED"))
                .andExpect(jsonPath("$.vendor.tierName", startsWith("Precision")));
        assertThat(lastEmailTo(vendor.email).subject()).contains("passed desk screening");

        // Hard gate (FR-WF-02): no live job for a vendor that is not approved.
        assertThat(workflow.checkGate("vendor-approved-for-jobs", UUID.fromString(vendor.tenantId)).code())
                .isEqualTo("VENDOR_NOT_APPROVED");
        // Vendors never reach the back office.
        call(vendor, get("/api/v1/vendors"), null).andExpect(status().isForbidden());
    }

    @Test
    void backOfficeListsCanBeSearchedByFreeText() throws Exception {
        // FR-SR-01: one box matches name, IDs, tax numbers, location and contacts, case-insensitively.
        String gstin = gstin();
        Session vendor = signUpVendor(gstin);
        RequestPostProcessor vendorStaff = staff("FACTORY_HUB_VENDOR_MANAGER", "vendor:view");
        String vendorName = JsonPath.read(mvc.perform(get("/api/v1/vendors/" + vendor.tenantId).with(vendorStaff))
                .andReturn().getResponse().getContentAsString(), "$.vendor.companyName");
        String vendorRow = "$[?(@.id == '" + vendor.tenantId + "')]";
        String suffix = vendorName.substring(vendorName.lastIndexOf(' ') + 1);
        for (String text : new String[] {suffix.toUpperCase(), gstin.toLowerCase(), vendor.email, "  chakan   midc "}) {
            mvc.perform(get("/api/v1/vendors").param("q", text).with(vendorStaff))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(vendorRow, hasSize(1)));
        }
        // Text and status combine; wildcard characters are matched literally.
        mvc.perform(get("/api/v1/vendors").param("q", suffix).param("status", "APPLIED").with(vendorStaff))
                .andExpect(jsonPath("$", hasSize(1)));
        mvc.perform(get("/api/v1/vendors").param("q", suffix).param("status", "ACTIVE").with(vendorStaff))
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/v1/vendors").param("q", suffix + "%").with(vendorStaff))
                .andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/v1/vendors").param("q", "_").with(vendorStaff))
                .andExpect(jsonPath(vendorRow, hasSize(0)));

        Session customer = signUpCustomer();
        RequestPostProcessor sales = staff("FACTORY_HUB_SALES", "customer:view");
        String detail = mvc.perform(get("/api/v1/customers/" + customer.tenantId).with(sales))
                .andReturn().getResponse().getContentAsString();
        String leadNumber = JsonPath.read(detail, "$.customer.leadNumber");
        String mobile = JsonPath.read(detail, "$.contacts[0].mobile");
        String spacedMobile = mobile.substring(mobile.length() - 10, mobile.length() - 5) + " "
                + mobile.substring(mobile.length() - 5);
        String customerRow = "$[?(@.id == '" + customer.tenantId + "')]";
        for (String text : new String[] {leadNumber.toLowerCase(), customer.email.toUpperCase(), spacedMobile}) {
            mvc.perform(get("/api/v1/customers").param("q", text).with(sales))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath(customerRow, hasSize(1)));
        }
        mvc.perform(get("/api/v1/customers").param("q", "no such company " + UUID.randomUUID()).with(sales))
                .andExpect(jsonPath("$", hasSize(0)));
    }

    @Test
    void aVendorApplicationCanBeRejectedWithAReason() throws Exception {
        Session vendor = signUpVendor(gstin());
        call(vendor, post("/api/v1/vendors/me/application/submit"), null)
                .andExpect(jsonPath("$.status").value("DOCUMENTS_INCOMPLETE"));
        RequestPostProcessor screener = staff("FACTORY_HUB_VENDOR_MANAGER", "vendor:screen", "vendor:view");
        mvc.perform(post("/api/v1/vendors/" + vendor.tenantId + "/reject").with(screener)
                        .contentType(MediaType.APPLICATION_JSON).content("{\"reason\":\" \"}"))
                .andExpect(status().isBadRequest());
        mvc.perform(post("/api/v1/vendors/" + vendor.tenantId + "/reject").with(screener)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(json.writeValueAsString(Map.of("reason", "Outside our service area"))))
                .andExpect(jsonPath("$.vendor.status").value("REJECTED"));
        call(vendor, get("/api/v1/vendors/me/application"), null)
                .andExpect(jsonPath("$.editable").value(false))
                .andExpect(jsonPath("$.rejectionReason").value("Outside our service area"));
    }

    // ---- Workflow (ST-02.1, ST-02.3) -------------------------------------------------------------------

    @Test
    void staffCanReadTheStatusMachinesAndTakeTasks() throws Exception {
        mvc.perform(get("/api/v1/workflows").with(staff("FACTORY_HUB_ADMIN", "masters:manage")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", hasItem("customer-onboarding")))
                .andExpect(jsonPath("$[?(@.code == 'customer-onboarding')].actions[*].code", hasItem("verify-kyc")));

        Session vendor = signUpVendor(gstin());
        completeVendorApplication(vendor);
        UUID me = staffUser("Meera Joshi");
        RequestPostProcessor screener = staff(me, "FACTORY_HUB_VENDOR_MANAGER", "vendor:screen");
        MvcResult inbox = mvc.perform(get("/api/v1/tasks").with(screener)).andReturn();
        List<String> ids = JsonPath.read(inbox.getResponse().getContentAsString(),
                "$[?(@.recordId == '" + vendor.tenantId + "')].id");
        assertThat(ids).hasSize(1);
        mvc.perform(post("/api/v1/tasks/" + ids.get(0) + "/take").with(screener))
                .andExpect(jsonPath("$.assigneeName").value("Meera Joshi"));
        mvc.perform(get("/api/v1/tasks?view=mine").with(screener))
                .andExpect(jsonPath("$[*].id", hasItem(ids.get(0))));
        mvc.perform(post("/api/v1/tasks/" + ids.get(0) + "/take").with(staff("FACTORY_HUB_SALES", "kyc:review")))
                .andExpect(status().isNotFound());
    }

    @Test
    void staffCanReadTheNumberFormatsButCustomersAndVendorsCannot() throws Exception {
        mvc.perform(get("/api/v1/settings/number-formats").with(staff("FACTORY_HUB_SALES", "kyc:review")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.type == 'LEAD_ENQUIRY')].format", hasItem("LEAD-ENQ-%06d")))
                .andExpect(jsonPath("$[?(@.type == 'LEAD_ENQUIRY')].example", hasItem("LEAD-ENQ-000001")))
                .andExpect(jsonPath("$[?(@.type == 'REF')].sequence", hasItem("anon.ref_number_seq")))
                .andExpect(jsonPath("$[?(@.type == 'VENDOR')].next", hasItem(org.hamcrest.Matchers.startsWith("EFG-VND-"))));

        // Signing up issues a LEAD-SGN number; the list shows it as the last one issued.
        Session vendor = signUpVendor(gstin());
        signUpCustomer();
        MvcResult formats = mvc.perform(get("/api/v1/settings/number-formats")
                .with(staff("FACTORY_HUB_ADMIN", "masters:manage"))).andReturn();
        List<String> last = JsonPath.read(formats.getResponse().getContentAsString(),
                "$[?(@.type == 'LEAD_SIGNUP')].lastIssued");
        assertThat(last).singleElement().asString().startsWith("LEAD-SGN-");

        call(vendor, get("/api/v1/settings/number-formats"), null).andExpect(status().isForbidden());
    }

    // ---- Team (ST-01.4) --------------------------------------------------------------------------------

    @Test
    void companyAdminsManageTheirOwnTeamOnly() throws Exception {
        Session owner = signUpCustomer();
        call(owner, get("/api/v1/team/roles"), null)
                .andExpect(jsonPath("$[*].code", hasItem("CUSTOMER_ADMIN")))
                .andExpect(jsonPath("$[*].code", not(hasItem("VENDOR_ADMIN"))));

        // The owner adds an admin, who sets a password from the emailed link and gets the code by SMS.
        String adminEmail = uniqueEmail();
        String adminMobile = uniqueMobile();
        MvcResult invited = call(owner, post("/api/v1/team"), Map.of("email", adminEmail, "displayName", "Rahul Mehta",
                "role", "CUSTOMER_ADMIN"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("INVITED")).andReturn();
        String adminId = JsonPath.read(invited.getResponse().getContentAsString(), "$.id");
        String token = tokenIn(lastEmailTo(adminEmail));
        anonymous(post("/api/v1/auth/links/open"), Map.of("token", token))
                .andExpect(jsonPath("$.purpose").value("TEAM_INVITATION"))
                .andExpect(jsonPath("$.displayName").value("Rahul Mehta"));
        MvcResult step = anonymous(post("/api/v1/auth/signup/member"), Map.of("token", token, "password", PASSWORD,
                "mobile", adminMobile, "otpChannel", "MOBILE"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.channel").value("MOBILE")).andReturn();
        String challengeId = JsonPath.read(step.getResponse().getContentAsString(), "$.challengeId");
        MvcResult session = anonymous(post("/api/v1/auth/otp/verify"), Map.of("challengeId", challengeId,
                "code", lastSmsCode("+91" + adminMobile))).andExpect(status().isOk()).andReturn();
        Session admin = new Session(adminEmail, JsonPath.read(session.getResponse().getContentAsString(),
                "$.accessToken"), owner.tenantId);

        // An admin may add users but not other admins or owners.
        call(admin, post("/api/v1/team"), Map.of("email", uniqueEmail(), "displayName", "Sunil Rao",
                "role", "CUSTOMER_ADMIN"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("ROLE_NOT_GRANTABLE"));
        call(admin, post("/api/v1/team"), Map.of("email", uniqueEmail(), "displayName", "Sunil Rao",
                "role", "CUSTOMER_USER"))
                .andExpect(status().isCreated());
        call(admin, get("/api/v1/team"), null).andExpect(jsonPath("$", hasSize(3)));

        // Nobody changes their own role or deactivates themselves.
        String ownerId = JsonPath.read(call(owner, get("/api/v1/me"), null).andReturn().getResponse()
                .getContentAsString(), "$.id");
        call(owner, post("/api/v1/team/" + ownerId + "/deactivate"), null)
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CANNOT_DEACTIVATE_SELF"));

        // Another company's users are invisible.
        Session otherCompany = signUpCustomer();
        call(otherCompany, post("/api/v1/team/" + adminId + "/deactivate"), null).andExpect(status().isNotFound());

        // Deactivation ends the admin's sessions at once.
        call(owner, post("/api/v1/team/" + adminId + "/deactivate"), null)
                .andExpect(jsonPath("$.status").value("DEACTIVATED"));
        call(admin, get("/api/v1/team"), null).andExpect(status().isUnauthorized());
        assertThat(count("select count(*) from audit_log.audit_entry where record_id = ? and action = 'USER_DEACTIVATED'",
                adminId)).isEqualTo(1);
    }

    // ---- Helpers -----------------------------------------------------------------------------------

    record Session(String email, String accessToken, String tenantId) {
    }

    private Session signUpCustomer() throws Exception {
        String email = uniqueEmail();
        String token = registrationLink(email, "CUSTOMER");
        MvcResult step = anonymous(post("/api/v1/auth/signup/customer"), Map.of("token", token,
                "companyName", "Acme Gears " + UUID.randomUUID().toString().substring(0, 8), "contactName", "Priya Shah",
                "mobile", uniqueMobile(), "location", "Pune", "primaryIndustry", "Automotive", "password", PASSWORD,
                "otpChannel", "EMAIL")).andExpect(status().isCreated()).andReturn();
        return finishSignUp(email, JsonPath.read(step.getResponse().getContentAsString(), "$.nextStep.challengeId"));
    }

    private Session signUpVendor(String gstin) throws Exception {
        String email = uniqueEmail();
        String token = registrationLink(email, "VENDOR");
        MvcResult step = anonymous(post("/api/v1/auth/signup/vendor"), Map.of("token", token,
                "companyName", "Deccan Machining " + UUID.randomUUID().toString().substring(0, 8),
                "contactName", "Vikram Patil", "mobile", uniqueMobile(), "gstin", gstin,
                "factoryLocation", "Chakan MIDC, Pune", "password", PASSWORD, "otpChannel", "EMAIL"))
                .andExpect(status().isCreated()).andReturn();
        return finishSignUp(email, JsonPath.read(step.getResponse().getContentAsString(), "$.nextStep.challengeId"));
    }

    private Session finishSignUp(String email, String challengeId) throws Exception {
        Matcher code = CODE.matcher(lastEmailTo(email).body());
        assertThat(code.find()).isTrue();
        MvcResult session = anonymous(post("/api/v1/auth/otp/verify"), Map.of("challengeId", challengeId,
                "code", code.group(1))).andExpect(status().isOk()).andReturn();
        String body = session.getResponse().getContentAsString();
        return new Session(email, JsonPath.read(body, "$.accessToken"), JsonPath.read(body, "$.user.tenantId"));
    }

    private void completeVendorApplication(Session vendor) throws Exception {
        String base = "/api/v1/vendors/me/application";
        String gstin = jdbc.queryForObject("select gstin from vendor.vendor where id = ?::uuid", String.class,
                vendor.tenantId);
        call(vendor, put(base), Map.of("legalName", "Test Company " + gstin.substring(2, 12),
                "pan", gstin.substring(2, 12), "factoryAddress", "Gat 45, Chakan", "factoryCity", "Pune",
                "factoryState", "Maharashtra", "factoryPincode", "410501", "bankAccountName", "Deccan",
                "bankAccountNumber", "000123456789", "bankIfsc", "SBIN0001234", "bankName", "SBI"))
                .andExpect(status().isOk());
        call(vendor, post(base + "/machines"), Map.of("machines", List.of(Map.of("machineType", "VMC", "make", "BFW",
                "quantity", 1)))).andExpect(status().isOk());
        for (String code : List.of("GST_CERTIFICATE", "PAN_CARD", "BANK_PROOF")) {
            call(vendor, put(base + "/documents/" + code), Map.of("fileId", upload(vendor, "VENDOR_DOCUMENT",
                    code + ".pdf"))).andExpect(status().isOk());
        }
        call(vendor, post(base + "/submit"), null).andExpect(jsonPath("$.status").value("APPLIED"));
    }

    /** Uploads a small PDF the way the web app does and returns its file ID. */
    private String upload(Session user, String purpose, String fileName) throws Exception {
        byte[] content = ("%PDF-1.7\n" + fileName + "\n%%EOF").getBytes();
        MvcResult started = call(user, post("/api/v1/files/uploads"), Map.of("purpose", purpose, "fileName", fileName,
                "contentType", "application/pdf", "sizeBytes", content.length))
                .andExpect(status().isCreated()).andReturn();
        String fileId = JsonPath.read(started.getResponse().getContentAsString(), "$.fileId");
        MvcResult part = call(user, post("/api/v1/files/uploads/" + fileId + "/parts"), Map.of("partNumber", 1,
                "sha256", FileUploadTests.sha256(content))).andExpect(status().isOk()).andReturn();
        String body = part.getResponse().getContentAsString();
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(JsonPath.read(body, "$.url")))
                .PUT(HttpRequest.BodyPublishers.ofByteArray(content));
        Map<String, String> headers = JsonPath.read(body, "$.headers");
        headers.forEach(request::header);
        assertThat(http.send(request.build(), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
        call(user, post("/api/v1/files/uploads/" + fileId + "/complete"), null).andExpect(status().isOk());
        return fileId;
    }

    private ResultActions decide(RequestPostProcessor reviewer, Session customer, String documentId, boolean approve,
            String reason) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("approve", approve);
        body.put("reason", reason);
        return mvc.perform(post("/api/v1/customers/" + customer.tenantId + "/kyc/documents/" + documentId
                + "/decision").with(reviewer).contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(body)));
    }

    private ResultActions decision(RequestPostProcessor reviewer, String decision, Session customer)
            throws Exception {
        return mvc.perform(post("/api/v1/customers/" + customer.tenantId + "/kyc/decision").with(reviewer)
                .contentType(MediaType.APPLICATION_JSON)
                .content(json.writeValueAsString(Map.of("decision", decision))));
    }

    private ResultActions claim(RequestPostProcessor screener, String staffBase, String machineId, boolean accept,
            String note) throws Exception {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("accept", accept);
        body.put("note", note);
        return mvc.perform(post(staffBase + "/machines/" + machineId + "/claim").with(screener)
                .contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private String registrationLink(String email, String audience) throws Exception {
        anonymous(post("/api/v1/auth/registration-links"), Map.of("email", email, "audience", audience))
                .andExpect(status().isAccepted());
        return tokenIn(lastEmailTo(email));
    }

    private ResultActions call(Session user, MockHttpServletRequestBuilder request, Map<String, ?> body)
            throws Exception {
        request.header(HttpHeaders.AUTHORIZATION, "Bearer " + user.accessToken);
        if (body != null) {
            request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
        }
        return mvc.perform(request);
    }

    private ResultActions anonymous(MockHttpServletRequestBuilder request, Map<String, ?> body) throws Exception {
        return mvc.perform(request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body)));
    }

    private RequestPostProcessor staff(String role, String... permissions) {
        return staff(UUID.randomUUID(), role, permissions);
    }

    private static RequestPostProcessor staff(UUID userId, String role, String... permissions) {
        return FileUploadTests.TestUsers.staff(userId, role, permissions);
    }

    /** An active staff account, for tests that show the user's name. */
    private UUID staffUser(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into iam.user_account (id, email, display_name, audience, status, created_at, updated_at, version)
                values (?, ?, ?, 'FACTORY_HUB', 'ACTIVE', now(), now(), 0)""", id, uniqueEmail(), name);
        return id;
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

    private int count(String sql, Object... args) {
        Integer value = jdbc.queryForObject(sql, Integer.class, args);
        return value == null ? 0 : value;
    }

    /** A random GSTIN with a correct check character; the fake verifier reports it ACTIVE. */
    private static String gstin() {
        ThreadLocalRandom random = ThreadLocalRandom.current();
        StringBuilder pan = new StringBuilder();
        for (int i = 0; i < 3; i++) {
            pan.append((char) ('A' + random.nextInt(26)));
        }
        pan.append('C').append((char) ('A' + random.nextInt(26)));
        pan.append(String.format("%04d", 1 + random.nextInt(9998)));
        pan.append((char) ('A' + random.nextInt(26)));
        String first14 = "27" + pan + "1Z";
        int sum = 0;
        for (int i = 0; i < 14; i++) {
            int product = BASE36.indexOf(first14.charAt(i)) * (i % 2 == 0 ? 1 : 2);
            sum += product / 36 + product % 36;
        }
        return first14 + BASE36.charAt((36 - sum % 36) % 36);
    }

    private static Map<String, Object> fields(Object... pairs) {
        Map<String, Object> map = new java.util.LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            map.put((String) pairs[i], pairs[i + 1]);
        }
        return map;
    }

    private static String uniqueEmail() {
        return "user" + UUID.randomUUID().toString().substring(0, 8) + "@example.com";
    }

    private static String uniqueMobile() {
        return "9" + String.format("%09d", ThreadLocalRandom.current().nextInt(1_000_000_000));
    }
}
