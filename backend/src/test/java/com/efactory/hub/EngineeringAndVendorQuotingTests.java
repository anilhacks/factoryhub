package com.efactory.hub;

import com.efactory.hub.notification.internal.EmailChannel;
import com.efactory.hub.notification.internal.FakeChannels.FakeEmailChannel;
import com.efactory.hub.notification.internal.OutgoingEmail;
import com.jayway.jsonpath.JsonPath;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.text.PDFTextStripper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.BeforeAll;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.ApplicationContext;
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
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.lang.reflect.Method;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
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
import static org.hamcrest.Matchers.not;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Sixth increment (EP-16, EP-17, ST-15.5; D-45 to D-50) end to end through the HTTP API: engineering review and
 * queries with mark-ups, vendor shortlist and invites behind the hard gates, the vendor's inbox by Ref No. with
 * watermarked and logged downloads, quotes, the comparison, reminders, and closing the RFQ as not quoted; then
 * the customer quotation (EP-18, D-52 to D-56): costing, approval, PDF, revision, follow-up, acceptance and loss.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"local", "test"})
class EngineeringAndVendorQuotingTests {

    private static final String PASSWORD = "copper lathe morning 42";
    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");
    private static final Pattern CODE = Pattern.compile("code is (\\d{6})");
    private static final String SECRET = "ACME GEARS CONFIDENTIAL";
    private static final List<String> CHECKLIST = List.of("NAME_LOGO", "ADDRESS_CONTACT", "PART_NUMBERS",
            "TITLE_BLOCK", "METADATA");
    private static final String[] ENGINEER = {"rfq:view", "rfq:engineer", "rfq:assign", "rfq:compare"};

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
    ApplicationContext context;

    /** Starts from an empty database, as the other integration test classes do: the audit counts below are global. */
    @BeforeAll
    static void resetTestDatabase(@Autowired Flyway flyway) {
        flyway.clean();
        flyway.migrate();
    }

    @BeforeEach
    void resetRateLimits() {
        Set<String> keys = redis.keys("iam:*link:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    @Test
    void anRfqIsReviewedQueriedSentToVendorsQuotedAndClosed() throws Exception {
        UUID salesId = staffUser("Tara Sales", "FACTORY_HUB_SALES");
        UUID engineerAId = staffUser("Dev Engineer", "FACTORY_HUB_ENGINEER");
        UUID engineerBId = staffUser("Nila Engineer", "FACTORY_HUB_ENGINEER");
        RequestPostProcessor engineerA = staff(engineerAId, "FACTORY_HUB_ENGINEER", ENGINEER);
        RequestPostProcessor engineerB = staff(engineerBId, "FACTORY_HUB_ENGINEER", ENGINEER);
        RequestPostProcessor reviewerOnly = staff(engineerBId, "FACTORY_HUB_ENGINEER", "rfq:view", "rfq:engineer");
        Registered client = registerCustomer("buyer" + shortId() + "@example.com");
        RequestPostProcessor customer = bearer(client.accessToken);
        activate(client.customerId, salesId);

        // A two-part RFQ in review, assigned to engineer A.
        String rfqId = id(mvc.perform(post("/api/v1/rfqs").with(customer)).andExpect(status().isCreated())
                .andReturn());
        String rfq = "/api/v1/rfqs/" + rfqId;
        mvc.perform(json(put(rfq + "/details"), Map.of("title", "Gearbox parts")).with(customer))
                .andExpect(status().isOk());
        String drawing = upload(customer, "RFQ_FILE", "acme-housing.pdf", "application/pdf", drawingPdf());
        String model = upload(customer, "RFQ_FILE", "acme-housing.step", "model/step",
                "ISO-10303-21;\nHEADER;\nENDSEC;\nEND-ISO-10303-21;\n".getBytes());
        String bracketDrawing = upload(customer, "RFQ_FILE", "acme-bracket.pdf", "application/pdf", drawingPdf());
        mvc.perform(json(post(rfq + "/parts"), part("Housing", 120, drawing, model)).with(customer))
                .andExpect(status().isOk());
        MvcResult parts = mvc.perform(json(post(rfq + "/parts"), part("Bracket", 40, bracketDrawing, null))
                        .with(customer))
                .andExpect(status().isOk()).andReturn();
        String housing = JsonPath.read(parts.getResponse().getContentAsString(), "$.parts[0].id");
        String bracket = JsonPath.read(parts.getResponse().getContentAsString(), "$.parts[1].id");
        mvc.perform(json(post(rfq + "/actions"), Map.of("action", "submit")).with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_REVIEW"));
        mvc.perform(json(put(rfq + "/engineer"), Map.of("userId", engineerAId.toString())).with(engineerA))
                .andExpect(status().isOk());
        String leadNumber = JsonPath.read(mvc.perform(get(rfq).with(engineerA)).andReturn().getResponse()
                .getContentAsString(), "$.leadNumber");

        // ---- Engineering review (ST-16.1) -------------------------------------------------------------

        String vendors = rfq + "/vendors";
        mvc.perform(get(vendors).with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sendMissing", hasItem("P-01: engineering review")))
                .andExpect(jsonPath("$.canInvite").value(true));
        mvc.perform(json(put(rfq + "/parts/" + housing + "/review"), review("FEASIBLE", List.of("CNC"),
                        "Machined gearbox casing, bores H7")).with(customer))
                .andExpect(status().isForbidden());
        mvc.perform(json(put(rfq + "/parts/" + housing + "/review"), review("FEASIBLE", List.of("WELDING_X"),
                        "Machined casing")).with(engineerA))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("SKILL_UNKNOWN"));
        mvc.perform(json(put(rfq + "/parts/" + housing + "/review"), review("FEASIBLE", List.of("cnc", "VMC"),
                        "Machined gearbox casing, bores H7")).with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parts[0].review.feasibility").value("FEASIBLE"))
                .andExpect(jsonPath("$.parts[0].review.requiredSkills", hasItem("CNC")))
                .andExpect(jsonPath("$.parts[0].review.current").value(true))
                .andExpect(jsonPath("$.reviewMissing", hasItem("P-02: engineering review")));
        mvc.perform(json(put(rfq + "/parts/" + bracket + "/review"), review("NOT_FEASIBLE", List.of(),
                        null)).with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reviewMissing", hasSize(0)));
        // The customer sees neither the review nor anything about vendors (ST-15.6).
        String customerView = mvc.perform(get(rfq).with(customer)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        assertThat(customerView).doesNotContain("Machined gearbox casing").doesNotContain("vendor");
        mvc.perform(get(vendors).with(customer)).andExpect(status().isForbidden());

        // ---- Queries with mark-ups (ST-16.2, ST-16.3) -------------------------------------------------

        String queries = rfq + "/queries";
        mvc.perform(get(rfq + "/files/" + drawing + "/pages").with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
        byte[] page = mvc.perform(get(rfq + "/files/" + drawing + "/pages/1/image").with(customer))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(page).startsWith(0x89, 'P', 'N', 'G');
        mvc.perform(json(post(queries), Map.of("partId", housing, "subject", "Bore tolerance", "message",
                        Map.of("body", "Bad area", "markup", Map.of("fileId", drawing, "page", 1, "areas",
                                List.of(Map.of("x", 0.9, "y", 0.1, "width", 0.3, "height", 0.1)))))).with(engineerA))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("AREA_INVALID"));
        MvcResult raised = mvc.perform(json(post(queries), Map.of("partId", housing, "subject", "Bore tolerance",
                        "message", Map.of("body", "Is H7 needed on both bores marked here?", "markup",
                                Map.of("fileId", drawing, "page", 1, "areas",
                                        List.of(Map.of("x", 0.1, "y", 0.3, "width", 0.2, "height", 0.15))))))
                        .with(engineerA))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.open").value(1))
                .andExpect(jsonPath("$.queries[0].partLabel").value("P-01"))
                .andExpect(jsonPath("$.queries[0].awaiting").value("CUSTOMER"))
                .andExpect(jsonPath("$.queries[0].messages[0].markup.areas", hasSize(1)))
                .andReturn();
        String queryId = JsonPath.read(raised.getResponse().getContentAsString(), "$.queries[0].id");
        mvc.perform(get(rfq).with(engineerA)).andExpect(jsonPath("$.status").value("QUERIES_OPEN"));
        assertThat(lastEmailTo(client.email).body()).contains("Is H7 needed on both bores");
        mvc.perform(json(post(queries + "/" + queryId + "/messages"), Map.of("body",
                        "Only the left bore; the right one can be H8.", "markup", Map.of("fileId", drawing, "page", 1,
                                "areas", List.of(Map.of("x", 0.1, "y", 0.3, "width", 0.1, "height", 0.15)))))
                        .with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.queries[0].messages", hasSize(2)))
                .andExpect(jsonPath("$.queries[0].answeredAt").isNotEmpty())
                .andExpect(jsonPath("$.queries[0].awaiting").value("STAFF"))
                .andExpect(jsonPath("$.queries[0].mayClose").value(false));
        assertThat(lastEmailTo(email(engineerAId)).body()).contains("right one can be H8");
        mvc.perform(post(queries + "/" + queryId + "/close").with(customer)).andExpect(status().isForbidden());
        mvc.perform(post(queries + "/" + queryId + "/close").with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.open").value(0))
                .andExpect(jsonPath("$.closed").value(1))
                .andExpect(jsonPath("$.averageResponseHours").isNumber());
        mvc.perform(get(rfq).with(engineerA)).andExpect(jsonPath("$.status").value("IN_REVIEW"));
        assertThat(openTasks(UUID.fromString(rfqId), "review-rfq")).isEqualTo(1);
        mvc.perform(get("/api/v1/rfqs/query-metrics").with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.engineer.id == '" + engineerAId + "')].closed", hasItem(1)));
        mvc.perform(get("/api/v1/rfqs/query-metrics").with(customer)).andExpect(status().isForbidden());

        // ---- Hard gate: no vendor RFQ before the release (FR-WF-02) -----------------------------------

        UUID cnc = vendor("Shree CNC " + shortId(), "ACTIVE", List.of("CNC", "VMC"), true);
        UUID fabricator = vendor("Rana Fabricators " + shortId(), "ACTIVE", List.of("HEAVY_FABRICATION"), false);
        UUID applicant = vendor("New Tools " + shortId(), "APPLIED", List.of("CNC", "VMC"), false);
        UUID outsider = vendor("Other Works " + shortId(), "ACTIVE", List.of("CNC"), false);
        String dueDate = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(7).toString();
        String invites = rfq + "/vendor-invites";
        mvc.perform(json(post(invites), Map.of("vendorIds", List.of(cnc), "dueDate", dueDate)).with(engineerA))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DRAWINGS_NOT_RELEASED"));
        String refNo = release(rfq, drawing, model, bracketDrawing, engineerA, engineerB);

        // ---- Shortlist and invites (ST-17.1, ST-17.2) -------------------------------------------------

        mvc.perform(get(vendors).with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.released").value(true))
                .andExpect(jsonPath("$.sendMissing", hasSize(0)))
                .andExpect(jsonPath("$.parts", hasSize(1)))
                .andExpect(jsonPath("$.requiredSkills", hasItem("CNC")))
                .andExpect(jsonPath("$.candidates[?(@.vendor.id == '" + cnc + "')].matches", hasItem(true)))
                .andExpect(jsonPath("$.candidates[?(@.vendor.id == '" + cnc + "')].vendor.machines[0].make",
                        hasItem("Haas")))
                .andExpect(jsonPath("$.candidates[?(@.vendor.id == '" + fabricator + "')].matches", hasItem(false)))
                .andExpect(jsonPath("$.candidates[*].vendor.id", not(hasItem(applicant.toString()))));
        mvc.perform(json(post(invites), Map.of("vendorIds", List.of(applicant), "dueDate", dueDate)).with(engineerA))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"));
        mvc.perform(json(post(invites), Map.of("vendorIds", List.of(cnc), "dueDate",
                        LocalDate.now(ZoneId.of("Asia/Kolkata")).toString())).with(engineerA))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("DUE_DATE_TOO_EARLY"));
        mvc.perform(json(post(invites), Map.of("vendorIds", List.of(cnc, fabricator), "dueDate", dueDate,
                        "instructions", "Quote with material")).with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("SENT_TO_VENDORS"))
                .andExpect(jsonPath("$.invites", hasSize(2)))
                .andExpect(jsonPath("$.canCompare").value(true));
        assertThat(openTasks(UUID.fromString(rfqId), "compare-quotes")).isEqualTo(1);
        OutgoingEmail invitation = lastEmailTo(vendorEmail(cnc));
        assertThat(invitation.subject()).contains(refNo);
        assertThat(invitation.body()).doesNotContain("Acme").doesNotContain(leadNumber);

        // ---- The vendor's inbox: Ref No. only, no client data (ST-17.3) -------------------------------

        RequestPostProcessor cncUser = vendorUser(cnc);
        String inbox = mvc.perform(get("/api/v1/vendor-rfqs").with(cncUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].refNo").value(refNo))
                .andExpect(jsonPath("$[0].partCount").value(1))
                .andExpect(jsonPath("$[0].editable").value(true))
                .andReturn().getResponse().getContentAsString();
        String vendorRfq = "/api/v1/vendor-rfqs/" + refNo;
        MvcResult detail = mvc.perform(get(vendorRfq).with(cncUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parts", hasSize(1)))
                .andExpect(jsonPath("$.parts[0].label").value("P-01"))
                .andExpect(jsonPath("$.parts[0].description").value("Machined gearbox casing, bores H7"))
                .andExpect(jsonPath("$.parts[0].files", hasSize(1)))
                .andExpect(jsonPath("$.parts[0].files[0].watermarked").value(true))
                .andExpect(jsonPath("$.instructions").value("Quote with material"))
                .andReturn();
        String vendorJson = detail.getResponse().getContentAsString();
        for (String identity : List.of(inbox, vendorJson)) {
            assertThat(identity).doesNotContain("Acme").doesNotContain("AG-7731").doesNotContain(leadNumber)
                    .doesNotContain(client.email).doesNotContain(rfqId).doesNotContain("Housing")
                    .doesNotContain("Bracket");
        }
        String vendorFile = JsonPath.read(vendorJson, "$.parts[0].files[0].fileId");
        mvc.perform(get("/api/v1/vendor-rfqs").with(customer)).andExpect(status().isForbidden());
        mvc.perform(get(vendorRfq).with(vendorUser(applicant)))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"));
        mvc.perform(get(vendorRfq).with(vendorUser(outsider)))
                .andExpect(status().isNotFound());
        mvc.perform(get(vendorRfq + "/files/" + drawing).with(cncUser)).andExpect(status().isNotFound());

        // Downloads are watermarked with the Vendor ID and logged (ST-15.5).
        byte[] stamped = mvc.perform(get(vendorRfq + "/files/" + vendorFile).with(cncUser))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        String vendorNumber = jdbc.queryForObject("select vendor_number from vendor.vendor where id = ?",
                String.class, cnc);
        try (PDDocument document = Loader.loadPDF(stamped)) {
            assertThat(new PDFTextStripper().getText(document)).contains(vendorNumber).doesNotContain(SECRET);
        }
        assertThat(count("select count(*) from quote.vendor_download where vendor_id = ? and watermarked", cnc))
                .isEqualTo(1);
        mvc.perform(get(vendors).with(engineerA))
                .andExpect(jsonPath("$.invites[?(@.vendorId == '" + cnc + "')].downloads", hasItem(1)));

        // ---- Quotes (ST-17.4) -------------------------------------------------------------------------

        mvc.perform(json(put(vendorRfq + "/quote"), Map.of("lines", List.of(line(UUID.randomUUID().toString(),
                        "CAN_MAKE", 100, 10)))).with(cncUser))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("QUOTE_PART_UNKNOWN"));
        mvc.perform(json(put(vendorRfq + "/quote"), Map.of("lines", List.of(Map.of("partId", housing,
                        "feasibility", "CAN_MAKE")))).with(cncUser))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("QUOTE_LINE_INCOMPLETE"));
        mvc.perform(json(put(vendorRfq + "/quote"), Map.of("remarks", "Ex works Pune", "lines",
                        List.of(line(housing, "CAN_MAKE", 1450.5, 21)))).with(cncUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QUOTED"))
                .andExpect(jsonPath("$.quote.edition").value(1))
                .andExpect(jsonPath("$.quote.lines[0].unitPrice").value(1450.5));
        mvc.perform(json(put(vendorRfq + "/quote"), Map.of("remarks", "Ex works Pune", "lines",
                        List.of(line(housing, "CAN_MAKE_WITH_CHANGES", 1395, 18)))).with(cncUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quote.edition").value(2));
        assertThat(lastEmailTo(email(engineerAId)).subject()).startsWith("Vendor quote on " + refNo);
        RequestPostProcessor fabricatorUser = vendorUser(fabricator);
        mvc.perform(json(post(vendorRfq + "/decline"), Map.of("reason", "No CNC capacity this month"))
                        .with(fabricatorUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DECLINED"));

        // ---- Comparison and choice (ST-17.5) ----------------------------------------------------------

        MvcResult panel = mvc.perform(get(vendors).with(engineerA))
                .andExpect(jsonPath("$.invites[?(@.vendorId == '" + cnc + "')].quote.lines[0].unitPrice",
                        hasItem(1395.0)))
                .andExpect(jsonPath("$.invites[?(@.vendorId == '" + fabricator + "')].status", hasItem("DECLINED")))
                .andReturn();
        String cncInvite = only(panel, "$.invites[?(@.vendorId == '" + cnc + "')].id");
        String fabricatorInvite = only(panel, "$.invites[?(@.vendorId == '" + fabricator + "')].id");
        mvc.perform(json(put(rfq + "/vendor-selections"), Map.of("parts", List.of(Map.of("partId", housing,
                        "inviteId", fabricatorInvite)))).with(engineerA))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_QUOTE_FOR_PART"));
        mvc.perform(json(put(rfq + "/vendor-selections"), Map.of("parts", List.of(Map.of("partId", housing,
                        "inviteId", cncInvite, "note", "Best lead time")))).with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.selections[0].inviteId").value(cncInvite));

        // ---- Reminder one day before the due date (D-48) ----------------------------------------------

        mvc.perform(json(post(invites), Map.of("vendorIds", List.of(fabricator), "dueDate", dueDate))
                        .with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.invites[?(@.vendorId == '" + fabricator + "')].status", hasItem("INVITED")));
        jdbc.update("update quote.vendor_invite set due_at = now() + interval '2 hours' where id = ?::uuid",
                fabricatorInvite);
        runReminders();
        assertThat(lastEmailTo(vendorEmail(fabricator)).subject()).startsWith("Reminder: quote for RFQ " + refNo);
        assertThat(count("select count(*) from quote.vendor_invite where id = ?::uuid and reminded_at is not null",
                fabricatorInvite)).isEqualTo(1);

        // ---- A revision marks the invites out of date; re-sending needs a new release -----------------

        String drawingB = upload(customer, "RFQ_FILE", "acme-housing-b.pdf", "application/pdf", drawingPdf());
        mvc.perform(json(post(rfq + "/parts/" + housing + "/revisions"), Map.of("changeNote", "Wall 6 mm",
                        "part", part("Housing", 150, drawingB, model))).with(customer))
                .andExpect(status().isOk());
        mvc.perform(get(vendorRfq).with(cncUser))
                .andExpect(jsonPath("$.outdated").value(true))
                .andExpect(jsonPath("$.outdatedNote").value("P-01 revised to revision 2"));
        mvc.perform(json(post(invites), Map.of("vendorIds", List.of(cnc), "dueDate", dueDate)).with(engineerA))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PARTS_NOT_REVIEWED"));

        // ---- Not quoting: the client and the vendors are told (FR-OR-07) ------------------------------

        mvc.perform(json(post(rfq + "/no-quote"), Map.of("reason", "x")).with(reviewerOnly))
                .andExpect(status().isForbidden());
        mvc.perform(json(post(rfq + "/no-quote"), Map.of("reason", "No vendor can hold the bore tolerance"))
                        .with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("NOT_QUOTED"))
                .andExpect(jsonPath("$.invites[*].status", not(hasItem("INVITED"))));
        OutgoingEmail closed = lastEmailTo(client.email);
        assertThat(closed.body()).contains("No vendor can hold the bore tolerance").doesNotContain("Shree")
                .doesNotContain("Rana");
        assertThat(lastEmailTo(vendorEmail(cnc)).subject()).isEqualTo("RFQ " + refNo + " closed");
        mvc.perform(get(vendorRfq).with(cncUser))
                .andExpect(jsonPath("$.status").value("CLOSED"))
                .andExpect(jsonPath("$.drawingsAvailable").value(false))
                .andExpect(jsonPath("$.editable").value(false));
        mvc.perform(get(vendorRfq + "/files/" + vendorFile).with(cncUser)).andExpect(status().isConflict());

        // Every change is in the audit log.
        assertThat(count("select count(*) from audit_log.audit_entry where record_id = ? and action in"
                + " ('RFQ_PART_REVIEWED', 'RFQ_QUERY_RAISED', 'RFQ_QUERY_MESSAGE', 'RFQ_QUERY_CLOSED',"
                + " 'VENDOR_INVITED', 'QUOTE_SELECTION_CHANGED', 'VENDOR_INVITE_OUTDATED', 'VENDOR_INVITE_CLOSED')",
                rfqId)).isGreaterThanOrEqualTo(12);
        assertThat(count("select count(*) from audit_log.audit_entry where action = 'VENDOR_QUOTE_SUBMITTED'"
                + " and tenant_id = ?", cnc)).isEqualTo(2);
        assertThat(count("select count(*) from audit_log.audit_entry where action = 'VENDOR_RFQ_DECLINED'"
                + " and tenant_id = ?", fabricator)).isEqualTo(1);
    }

    @Test
    void manyDownloadsInAShortTimeAlertVendorManagement() throws Exception {
        UUID salesId = staffUser("Uma Sales", "FACTORY_HUB_SALES");
        UUID engineerAId = staffUser("Kiran Engineer", "FACTORY_HUB_ENGINEER");
        UUID engineerBId = staffUser("Leela Engineer", "FACTORY_HUB_ENGINEER");
        RequestPostProcessor engineerA = staff(engineerAId, "FACTORY_HUB_ENGINEER", ENGINEER);
        RequestPostProcessor engineerB = staff(engineerBId, "FACTORY_HUB_ENGINEER", ENGINEER);
        Registered client = registerCustomer("buyer" + shortId() + "@example.com");
        RequestPostProcessor customer = bearer(client.accessToken);
        activate(client.customerId, salesId);
        String rfqId = id(mvc.perform(post("/api/v1/rfqs").with(customer)).andReturn());
        String rfq = "/api/v1/rfqs/" + rfqId;
        mvc.perform(json(put(rfq + "/details"), Map.of("title", "Shafts")).with(customer)).andExpect(status().isOk());
        String drawing = upload(customer, "RFQ_FILE", "shaft.pdf", "application/pdf", drawingPdf());
        String partId = JsonPath.read(mvc.perform(json(post(rfq + "/parts"), part("Shaft", 10, drawing, null))
                .with(customer)).andReturn().getResponse().getContentAsString(), "$.parts[0].id");
        mvc.perform(json(post(rfq + "/actions"), Map.of("action", "submit")).with(customer))
                .andExpect(status().isOk());
        mvc.perform(json(put(rfq + "/parts/" + partId + "/review"), review("FEASIBLE", List.of("TURNING"),
                "Turned shaft")).with(engineerA)).andExpect(status().isOk());
        String refNo = release(rfq, drawing, null, null, engineerA, engineerB);
        UUID turner = vendor("Kaveri Turners " + shortId(), "ACTIVE", List.of("TURNING"), true);
        mvc.perform(json(post(rfq + "/vendor-invites"), Map.of("vendorIds", List.of(turner), "dueDate",
                        LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(5).toString())).with(engineerA))
                .andExpect(status().isOk());
        RequestPostProcessor user = vendorUser(turner);
        String vendorRfq = "/api/v1/vendor-rfqs/" + refNo;
        String fileId = JsonPath.read(mvc.perform(get(vendorRfq).with(user)).andReturn().getResponse()
                .getContentAsString(), "$.parts[0].files[0].fileId");
        for (int i = 0; i < 20; i++) {
            mvc.perform(get(vendorRfq + "/files/" + fileId).with(user)).andExpect(status().isOk());
        }
        OutgoingEmail alert = lastEmailTo("vendors@factoryhub.local");
        assertThat(alert.subject()).startsWith("Bulk drawing download: Kaveri Turners");
        assertThat(count("select count(*) from audit_log.audit_entry where action = 'VENDOR_BULK_DOWNLOAD'"
                + " and record_id = ?", turner.toString())).isEqualTo(1);
    }

    // ---- Customer quotations (EP-18; D-52 to D-56) --------------------------------------------------------

    @Test
    void aQuotationIsApprovedSentRevisedFollowedUpAndAccepted() throws Exception {
        Quotable setup = quotable("Kavya Sales");
        String rfq = setup.rfq();
        RequestPostProcessor sales = setup.sales();
        UUID adminId = staffUser("Arun Admin", "FACTORY_HUB_ADMIN");
        UUID managerId = staffUser("Meera Management", "FACTORY_HUB_MANAGEMENT");
        RequestPostProcessor admin = staff(adminId, "FACTORY_HUB_ADMIN", "rfq:view", "quote:prepare",
                "quote:approve");
        RequestPostProcessor manager = staff(managerId, "FACTORY_HUB_MANAGEMENT", "rfq:view", "quote:approve");
        String quotationsPath = rfq + "/quotations";

        // ---- The costing sheet from the chosen vendor's quote (ST-18.1) --------------------------------
        mvc.perform(get(quotationsPath).with(setup.customer())).andExpect(status().isForbidden());
        mvc.perform(get(quotationsPath).with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mayStart").value(true))
                .andExpect(jsonPath("$.defaultMarginPercent").value(15.0));
        mvc.perform(post(quotationsPath).with(manager)).andExpect(status().isForbidden());
        MvcResult started = mvc.perform(post(quotationsPath).with(sales))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quotations", hasSize(1)))
                .andExpect(jsonPath("$.quotations[0].status").value("DRAFT"))
                .andExpect(jsonPath("$.quotations[0].number").doesNotExist())
                .andExpect(jsonPath("$.quotations[0].lines[0].vendorUnitCost").value(1000.0))
                .andExpect(jsonPath("$.quotations[0].lines[0].marginPercent").value(15.0))
                .andExpect(jsonPath("$.quotations[0].lines[0].unitPrice").value(1176.47))
                .andExpect(jsonPath("$.mayStart").value(false))
                .andReturn();
        String draft = JsonPath.read(started.getResponse().getContentAsString(), "$.quotations[0].id");
        String lineId = JsonPath.read(started.getResponse().getContentAsString(), "$.quotations[0].lines[0].id");
        String quotation = quotationsPath + "/" + draft;
        mvc.perform(json(put(quotation), quotationInput(lineId, 5, 30)).with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quotations[0].lines[0].unitCost").value(1075.0))
                .andExpect(jsonPath("$.quotations[0].lines[0].unitPrice").value(1131.58))
                .andExpect(jsonPath("$.quotations[0].lines[0].belowThreshold").value(true))
                .andExpect(jsonPath("$.quotations[0].approvalRequired").value(true));

        // ---- A margin below 10% needs another person's approval (D-53) ---------------------------------
        mvc.perform(post(quotation + "/send").with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quotations[0].status").value("AWAITING_APPROVAL"))
                .andExpect(jsonPath("$.quotations[0].mayApprove").value(false));
        assertThat(openTasks(setup.rfqId(), "approve-quotation")).isEqualTo(1);
        assertThat(lastEmailTo(email(managerId)).subject()).startsWith("Quotation to approve");
        mvc.perform(json(post(quotation + "/approve"), Map.of()).with(admin))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("APPROVER_IS_PREPARER"));
        mvc.perform(json(post(quotation + "/approve"), Map.of()).with(sales)).andExpect(status().isForbidden());
        mvc.perform(json(post(quotation + "/return"), Map.of()).with(manager))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOTE_REQUIRED"));
        mvc.perform(json(post(quotation + "/return"), Map.of("note", "Keep at least 10%")).with(manager))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quotations[0].status").value("DRAFT"))
                .andExpect(jsonPath("$.quotations[0].returnedNote").value("Keep at least 10%"));
        assertThat(lastEmailTo(email(adminId)).body()).contains("Keep at least 10%");
        assertThat(openTasks(setup.rfqId(), "approve-quotation")).isZero();

        // ---- Sent with a Quotation Number and a PDF without vendor data (ST-18.2, D-52, D-55) ----------
        mvc.perform(json(put(quotation), quotationInput(lineId, 15, 30)).with(admin)).andExpect(status().isOk());
        MvcResult sent = mvc.perform(post(quotation + "/send").with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rfqStatus").value("QUOTED"))
                .andExpect(jsonPath("$.quotations[0].status").value("SENT"))
                .andExpect(jsonPath("$.quotations[0].lines[0].unitPrice").value(1264.71))
                .andReturn();
        String number = JsonPath.read(sent.getResponse().getContentAsString(), "$.quotations[0].number");
        assertThat(number).matches("QTN-\\d{6}-R0");
        assertThat(openTasks(setup.rfqId(), "follow-up-quote")).isEqualTo(1);
        mvc.perform(get("/api/v1/quotations").param("q", number.substring(0, 10)).with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)))
                .andExpect(jsonPath("$[0].number").value(number))
                .andExpect(jsonPath("$[0].rfqId").value(setup.rfqId().toString()))
                .andExpect(jsonPath("$[0].marginPercent").value(15.0));
        mvc.perform(get("/api/v1/quotations").param("q", number.substring(0, 10)).param("status", "DRAFT")
                .with(sales)).andExpect(jsonPath("$", hasSize(0)));
        mvc.perform(get("/api/v1/quotations").with(setup.customer())).andExpect(status().isForbidden());
        OutgoingEmail toClient = lastEmailTo(setup.client().email());
        assertThat(toClient.subject()).startsWith("Quotation " + number);
        assertThat(toClient.body()).doesNotContain(setup.vendorName());

        String clientQuotes = rfq + "/client-quotations";
        String clientJson = mvc.perform(get(clientQuotes).with(setup.customer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quotes", hasSize(1)))
                .andExpect(jsonPath("$.quotes[0].number").value(number))
                .andExpect(jsonPath("$.quotes[0].mayDecide").value(true))
                .andExpect(jsonPath("$.quotes[0].lines[0].unitPrice").value(1264.71))
                .andExpect(jsonPath("$.quotes[0].lines[0].leadTimeDays").value(25))
                .andReturn().getResponse().getContentAsString();
        assertThat(clientJson).doesNotContainIgnoringCase("vendor").doesNotContain(setup.vendorName())
                .doesNotContain("1075").doesNotContain("margin");
        mvc.perform(get(clientQuotes).with(sales)).andExpect(status().isForbidden());
        Registered stranger = registerCustomer("other" + shortId() + "@example.com");
        mvc.perform(get(clientQuotes).with(bearer(stranger.accessToken()))).andExpect(status().isNotFound());

        String pdfId = JsonPath.read(clientJson, "$.quotes[0].pdfFileId");
        String url = JsonPath.read(mvc.perform(post("/api/v1/files/" + pdfId + "/download-url")
                        .with(setup.customer())).andExpect(status().isOk()).andReturn().getResponse()
                .getContentAsString(), "$.url");
        byte[] pdf = http.send(HttpRequest.newBuilder(URI.create(url)).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray()).body();
        try (PDDocument document = Loader.loadPDF(pdf)) {
            String text = new PDFTextStripper().getText(document);
            assertThat(text).contains(number).contains("1,264.71").contains("Gearbox parts")
                    .doesNotContain(setup.vendorName()).doesNotContain("1,075");
        }

        // ---- The client asks for a revision; R1 replaces R0 (ST-18.3, ST-18.5) -------------------------
        String clientQuote = clientQuotes + "/" + draft;
        mvc.perform(json(post(clientQuote + "/request-revision"), Map.of()).with(setup.customer()))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOTE_REQUIRED"));
        mvc.perform(json(post(clientQuote + "/request-revision"), Map.of("note", "Please sharpen the price"))
                        .with(setup.customer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quotes[0].status").value("REVISION_REQUESTED"))
                .andExpect(jsonPath("$.quotes[0].mayDecide").value(false));
        assertThat(openTasks(setup.rfqId(), "revise-quotation")).isEqualTo(1);
        assertThat(openTasks(setup.rfqId(), "follow-up-quote")).isZero();
        MvcResult revision = mvc.perform(post(quotationsPath).with(sales))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.quotations[0].revision").value(1))
                .andExpect(jsonPath("$.quotations[0].lines[0].materialPerUnit").value(50.0))
                .andExpect(jsonPath("$.quotations[0].lines[0].marginPercent").value(15.0))
                .andReturn();
        String r1 = JsonPath.read(revision.getResponse().getContentAsString(), "$.quotations[0].id");
        String r1Line = JsonPath.read(revision.getResponse().getContentAsString(), "$.quotations[0].lines[0].id");
        mvc.perform(json(put(quotationsPath + "/" + r1), quotationInput(r1Line, 12, 20)).with(sales))
                .andExpect(status().isOk());
        mvc.perform(post(quotationsPath + "/" + r1 + "/send").with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quotations[0].number").value(number.replace("-R0", "-R1")))
                .andExpect(jsonPath("$.quotations[0].status").value("SENT"))
                .andExpect(jsonPath("$.quotations[1].status").value("SUPERSEDED"));
        assertThat(openTasks(setup.rfqId(), "revise-quotation")).isZero();
        mvc.perform(json(post(clientQuote + "/accept"), Map.of()).with(setup.customer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTATION_NOT_OPEN"));

        // ---- Follow-up and the expiry reminder (ST-18.4, D-56) -----------------------------------------
        mvc.perform(json(post(rfq + "/quote-activities"), Map.of("kind", "CALL", "note",
                        "Client comparing with one other quote")).with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rfqStatus").value("FOLLOW_UP"))
                .andExpect(jsonPath("$.activities", hasSize(1)))
                .andExpect(jsonPath("$.activities[0].quotationNumber").value(number.replace("-R0", "-R1")));
        assertThat(openTasks(setup.rfqId(), "follow-up-quote")).isEqualTo(1);
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        jdbc.update("update quote.quotation set valid_until = ? where id = ?::uuid", today.plusDays(2), r1);
        Object jobs = context.getBean("customerQuotationJobs");
        jobs.getClass().getMethod("remindExpiring").invoke(jobs);
        assertThat(lastEmailTo(setup.client().email()).subject())
                .startsWith("Quotation " + number.replace("-R0", "-R1") + " expires on");
        assertThat(count("select count(*) from quote.quotation where id = ?::uuid and expiry_reminded_at is not null",
                r1)).isEqualTo(1);

        // ---- An expired quotation cannot be accepted; a valid one can (ST-18.3) ------------------------
        jdbc.update("update quote.quotation set valid_until = ? where id = ?::uuid", today.minusDays(1), r1);
        String r1Quote = clientQuotes + "/" + r1;
        mvc.perform(get(clientQuotes).with(setup.customer())).andExpect(jsonPath("$.quotes[0].expired").value(true));
        mvc.perform(json(post(r1Quote + "/accept"), Map.of()).with(setup.customer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTATION_EXPIRED"));
        jdbc.update("update quote.quotation set valid_until = ? where id = ?::uuid", today.plusDays(10), r1);
        mvc.perform(json(post(r1Quote + "/accept"), Map.of("note", "PO to follow")).with(setup.customer()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quotes[0].status").value("ACCEPTED"))
                .andExpect(jsonPath("$.quotes[0].decisionNote").value("PO to follow"));
        assertThat(openTasks(setup.rfqId(), "collect-po")).isEqualTo(1);
        mvc.perform(get(quotationsPath).with(sales))
                .andExpect(jsonPath("$.mayStart").value(false))
                .andExpect(jsonPath("$.startMissing", hasItem("The client has accepted a quotation; the order comes"
                        + " next")));

        assertThat(count("select count(*) from audit_log.audit_entry where tenant_id = ? and action in"
                + " ('QUOTATION_STARTED', 'QUOTATION_CHANGED', 'QUOTATION_APPROVAL_REQUESTED', 'QUOTATION_RETURNED',"
                + " 'QUOTATION_SENT', 'QUOTATION_REVISION_REQUESTED', 'QUOTATION_SUPERSEDED',"
                + " 'QUOTATION_EXPIRY_REMINDED', 'QUOTATION_ACCEPTED')", setup.client().customerId()))
                .isGreaterThanOrEqualTo(13);
    }

    @Test
    void anEnquiryIsMarkedLostWithAReasonAndSettingsAreGuarded() throws Exception {
        Quotable setup = quotable("Rohan Sales");
        String rfq = setup.rfq();
        RequestPostProcessor sales = setup.sales();
        String draft = JsonPath.read(mvc.perform(post(rfq + "/quotations").with(sales))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.quotations[0].id");
        mvc.perform(post(rfq + "/quotations/" + draft + "/send").with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.quotations[0].status").value("SENT"));

        mvc.perform(json(post(rfq + "/mark-lost"), Map.of("reasonCode", "BAD_WEATHER")).with(sales))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LOST_REASON_UNKNOWN"));
        mvc.perform(json(post(rfq + "/mark-lost"), Map.of("reasonCode", "PRICE_TOO_HIGH", "note",
                        "Competitor 8% lower")).with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.rfqStatus").value("LOST"))
                .andExpect(jsonPath("$.quotations[0].status").value("CLOSED"))
                .andExpect(jsonPath("$.lost.reasonName").value("Price too high"))
                .andExpect(jsonPath("$.mayStart").value(false));
        assertThat(lastEmailTo(vendorEmail(setup.vendorId())).subject()).endsWith("closed");
        assertThat(openTasks(setup.rfqId(), "follow-up-quote")).isZero();
        mvc.perform(json(post(rfq + "/client-quotations/" + draft + "/accept"), Map.of()).with(setup.customer()))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QUOTATION_NOT_OPEN"));
        mvc.perform(get(rfq + "/client-quotations").with(setup.customer()))
                .andExpect(jsonPath("$.quotes[0].status").value("CLOSED"))
                .andExpect(jsonPath("$.quotes[0].mayDecide").value(false));
        assertThat(count("select count(*) from audit_log.audit_entry where record_id = ? and action = 'ENQUIRY_LOST'",
                setup.rfqId().toString())).isEqualTo(1);

        // Settings: everyone on staff reads them; only masters:manage changes them, threshold <= default.
        mvc.perform(get("/api/v1/settings/quotation").with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.validityDays").value(30))
                .andExpect(jsonPath("$.mayEdit").value(false));
        mvc.perform(get("/api/v1/settings/quotation").with(setup.customer())).andExpect(status().isForbidden());
        Map<String, Object> settings = Map.of("defaultMarginPercent", 15, "approvalBelowMarginPercent", 10,
                "validityDays", 30, "gstPercent", 18, "expiryReminderDays", 3, "paymentTerms",
                "100% against proforma invoice before dispatch", "deliveryTerms",
                "Ex-works; packing in wooden boxes included");
        mvc.perform(json(put("/api/v1/settings/quotation"), settings).with(sales)).andExpect(status().isForbidden());
        RequestPostProcessor admin = staff(staffUser("Ira Admin", "FACTORY_HUB_ADMIN"), "FACTORY_HUB_ADMIN",
                "masters:manage");
        Map<String, Object> inverted = new java.util.HashMap<>(settings);
        inverted.put("approvalBelowMarginPercent", 20);
        mvc.perform(json(put("/api/v1/settings/quotation"), inverted).with(admin))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("THRESHOLD_ABOVE_DEFAULT"));
        mvc.perform(json(put("/api/v1/settings/quotation"), settings).with(admin))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mayEdit").value(true));
        mvc.perform(get("/api/v1/settings/lost-reasons").with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].code", hasItem("NO_RESPONSE")));
    }

    // ---- Orders and vendor POs (EP-19, ST-20.1, ST-20.2; D-57 to D-60) ----------------------------------

    @Test
    void anAcceptedQuotationBecomesAnOrderAndAVendorPo() throws Exception {
        Quotable setup = quotable("Neha Sales");
        String rfq = setup.rfq();
        RequestPostProcessor customer = setup.customer();
        UUID salesId = UUID.fromString(jdbc.queryForObject("select rm_user_id::text from customer.customer where id = ?",
                String.class, setup.client().customerId()));
        RequestPostProcessor sales = staff(salesId, "FACTORY_HUB_SALES", "rfq:view", "quote:prepare", "order:view",
                "order:confirm");
        UUID operationsId = staffUser("Omkar Operations", "FACTORY_HUB_OPERATIONS");
        RequestPostProcessor operations = staff(operationsId, "FACTORY_HUB_OPERATIONS", "rfq:view", "vendor:view",
                "order:view", "order:operate");
        UUID financeId = staffUser("Fatima Finance", "FACTORY_HUB_FINANCE");

        // No order before the client accepts a quotation.
        Map<String, Object> po = Map.of("poNumber", "PO-7781", "poDate",
                LocalDate.now(ZoneId.of("Asia/Kolkata")).toString(), "poValue", 100000);
        mvc.perform(json(post(rfq + "/orders"), po).with(customer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("NO_ACCEPTED_QUOTATION"));
        String draft = JsonPath.read(mvc.perform(post(rfq + "/quotations").with(sales)).andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString(), "$.quotations[0].id");
        mvc.perform(post(rfq + "/quotations/" + draft + "/send").with(sales)).andExpect(status().isOk());
        mvc.perform(json(post(rfq + "/client-quotations/" + draft + "/accept"), Map.of()).with(customer))
                .andExpect(status().isOk());
        double total = JsonPath.read(mvc.perform(get(rfq + "/client-quotations").with(customer)).andReturn()
                .getResponse().getContentAsString(), "$.quotes[0].total");

        // ---- The client's PO, checked against the quotation (ST-19.1, D-58) ---------------------------
        String poFile = upload(customer, "CUSTOMER_PO", "po-7781.pdf", "application/pdf", drawingPdf());
        Map<String, Object> placed = Map.of("poNumber", "PO-7781", "poDate",
                LocalDate.now(ZoneId.of("Asia/Kolkata")).toString(), "poValue", Math.round(total * 0.9), "poFileId",
                poFile);
        String orderId = JsonPath.read(mvc.perform(json(post(rfq + "/orders"), placed).with(customer))
                .andExpect(status().isCreated()).andReturn().getResponse().getContentAsString(), "$.id");
        mvc.perform(json(post(rfq + "/orders"), placed).with(customer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_EXISTS"));
        assertThat(openTasks(setup.rfqId(), "collect-po")).isZero();
        assertThat(openTasks(UUID.fromString(orderId), "confirm-order")).isEqualTo(1);
        String order = "/api/v1/orders/" + orderId;
        mvc.perform(get(order).with(customer)).andExpect(status().isForbidden());
        mvc.perform(get(order).with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PO_RECEIVED"))
                .andExpect(jsonPath("$.poSource").value("PORTAL"))
                .andExpect(jsonPath("$.poFlagged").value(true))
                .andExpect(jsonPath("$.lines[0].vendorName").value(setup.vendorName()))
                .andExpect(jsonPath("$.actions", hasItem("confirm")));

        // Sales returns it; the client corrects it.
        mvc.perform(json(post(order + "/return"), Map.of("reason", "PO value is 10% below the quotation"))
                        .with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PO_RETURNED"));
        assertThat(lastEmailTo(setup.client().email()).body()).contains("PO value is 10% below the quotation");
        String myOrder = "/api/v1/my-orders/" + orderId;
        mvc.perform(get(myOrder).with(customer))
                .andExpect(jsonPath("$.mayResubmit").value(true))
                .andExpect(jsonPath("$.returnedNote").value("PO value is 10% below the quotation"));
        Map<String, Object> corrected = Map.of("poNumber", "PO-7781-A", "poDate",
                LocalDate.now(ZoneId.of("Asia/Kolkata")).toString(), "poValue", Math.round(total * 1.004 * 100) / 100.0, "poFileId", poFile);
        mvc.perform(json(put(myOrder + "/po"), corrected).with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PO_RECEIVED"));
        mvc.perform(get(order).with(sales)).andExpect(jsonPath("$.poFlagged").value(false));

        // ---- Confirmation locks the order and wins the enquiry (ST-19.2, ST-19.3, D-57) ---------------
        mvc.perform(json(post(order + "/confirm"), Map.of()).with(operations)).andExpect(status().isForbidden());
        MvcResult confirmed = mvc.perform(json(post(order + "/confirm"), Map.of()).with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"))
                .andReturn();
        String orderNumber = JsonPath.read(confirmed.getResponse().getContentAsString(), "$.orderNumber");
        assertThat(orderNumber).matches("ORD-\\d{6}");
        mvc.perform(get(rfq).with(sales)).andExpect(jsonPath("$.status").value("WON"));
        assertThat(lastEmailTo(setup.client().email()).subject()).isEqualTo("Order " + orderNumber + " confirmed");
        assertThat(lastEmailTo(email(operationsId)).subject()).startsWith("New order " + orderNumber);
        assertThat(lastEmailTo(email(financeId)).subject()).startsWith("New order " + orderNumber);
        assertThat(openTasks(UUID.fromString(orderId), "accept-order")).isEqualTo(1);
        String clientJson = mvc.perform(get(myOrder).with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.orderNumber").value(orderNumber))
                .andExpect(jsonPath("$.lines[0].quantity").value(120))
                .andReturn().getResponse().getContentAsString();
        String clientList = mvc.perform(get("/api/v1/my-orders").with(customer)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsString();
        for (String text : List.of(clientJson, clientList)) {
            assertThat(text).doesNotContainIgnoringCase("vendor").doesNotContain(setup.vendorName())
                    .doesNotContain("margin");
        }
        Registered stranger = registerCustomer("other" + shortId() + "@example.com");
        mvc.perform(get(myOrder).with(bearer(stranger.accessToken()))).andExpect(status().isNotFound());

        // ---- Operations accepts and issues the vendor PO (ST-20.1, ST-20.2, D-59, D-60) ---------------
        mvc.perform(json(post(order + "/vendor-pos"), Map.of("vendorId", setup.vendorId(), "dueDate",
                        LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(20).toString())).with(operations))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("ORDER_NOT_ACCEPTED"));
        mvc.perform(json(post(order + "/accept"), Map.of("note", "Rush job, client audit on day 15"))
                        .with(operations))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACCEPTED_BY_OPERATIONS"))
                .andExpect(jsonPath("$.handoverNotes").value("Rush job, client audit on day 15"))
                .andExpect(jsonPath("$.drafts", hasSize(1)))
                .andExpect(jsonPath("$.drafts[0].blockers", hasSize(0)))
                .andExpect(jsonPath("$.drafts[0].total").value(120000.0));
        String dueDate = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(20).toString();
        jdbc.update("update vendor.vendor set status = 'APPLIED' where id = ?", setup.vendorId());
        mvc.perform(json(post(order + "/vendor-pos"), Map.of("vendorId", setup.vendorId(), "dueDate", dueDate))
                        .with(operations))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("VENDOR_NOT_APPROVED"));
        jdbc.update("update vendor.vendor set status = 'ACTIVE' where id = ?", setup.vendorId());
        MvcResult issued = mvc.perform(json(post(order + "/vendor-pos"), Map.of("vendorId", setup.vendorId(),
                        "dueDate", dueDate, "instructions", "Pack each housing separately")).with(operations))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("VENDOR_PO_ISSUED"))
                .andExpect(jsonPath("$.vendorPos", hasSize(1)))
                .andExpect(jsonPath("$.vendorPos[0].files", hasSize(1)))
                .andExpect(jsonPath("$.lines[0].vendorPoNumber").isNotEmpty())
                .andReturn();
        String vpoNumber = JsonPath.read(issued.getResponse().getContentAsString(), "$.vendorPos[0].poNumber");
        String vpoId = JsonPath.read(issued.getResponse().getContentAsString(), "$.vendorPos[0].id");
        assertThat(vpoNumber).matches("VPO-\\d{6}");
        assertThat(openTasks(UUID.fromString(orderId), "issue-vendor-pos")).isZero();
        assertThat(openTasks(UUID.fromString(vpoId), "acknowledge-po")).isEqualTo(1);
        OutgoingEmail toVendor = lastEmailTo(vendorEmail(setup.vendorId()));
        assertThat(toVendor.subject()).startsWith("Purchase order " + vpoNumber);
        assertThat(toVendor.body()).doesNotContain(orderNumber).doesNotContain("Acme").doesNotContain("PO-7781");

        // ---- The vendor's view: PO Number and Ref No. only (FR-CF-01) ---------------------------------
        RequestPostProcessor vendor = vendorUser(setup.vendorId());
        String vendorPo = "/api/v1/vendor-pos/" + vpoNumber;
        String vendorList = mvc.perform(get("/api/v1/vendor-pos").with(vendor)).andExpect(status().isOk())
                .andExpect(jsonPath("$[0].poNumber").value(vpoNumber))
                .andReturn().getResponse().getContentAsString();
        String vendorJson = mvc.perform(get(vendorPo).with(vendor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mayRespond").value(true))
                .andExpect(jsonPath("$.lines[0].unitPrice").value(1000.0))
                .andExpect(jsonPath("$.lines[0].description").value("Machined casing"))
                .andExpect(jsonPath("$.instructions").value("Pack each housing separately"))
                .andReturn().getResponse().getContentAsString();
        for (String text : List.of(vendorList, vendorJson)) {
            assertThat(text).doesNotContain("Acme").doesNotContain("AG-7731").doesNotContain(orderNumber)
                    .doesNotContain("PO-7781").doesNotContain(setup.client().email()).doesNotContain("Housing")
                    .doesNotContain(setup.rfqId().toString());
        }
        mvc.perform(get(vendorPo).with(customer)).andExpect(status().isForbidden());
        String fileId = JsonPath.read(vendorJson, "$.files[0].fileId");
        byte[] stamped = mvc.perform(get(vendorPo + "/files/" + fileId).with(vendor)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray();
        String vendorNumber = jdbc.queryForObject("select vendor_number from vendor.vendor where id = ?",
                String.class, setup.vendorId());
        try (PDDocument document = Loader.loadPDF(stamped)) {
            assertThat(new PDFTextStripper().getText(document)).contains(vendorNumber).doesNotContain(SECRET);
        }

        // A query, Operations' answer, then the acknowledgement.
        mvc.perform(json(post(vendorPo + "/query"), Map.of("text", "Can we deliver in two lots?")).with(vendor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("QUERY_RAISED"))
                .andExpect(jsonPath("$.mayRespond").value(false));
        assertThat(lastEmailTo(email(operationsId)).body()).contains("Can we deliver in two lots?");
        mvc.perform(post(vendorPo + "/acknowledge").with(vendor))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PO_NOT_OPEN"));
        mvc.perform(json(post(order + "/vendor-pos/" + vpoId + "/answer"), Map.of("text", "Yes, 60 + 60"))
                        .with(operations))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.vendorPos[0].status").value("ISSUED"));
        assertThat(lastEmailTo(vendorEmail(setup.vendorId())).body()).contains("Yes, 60 + 60");
        mvc.perform(post(vendorPo + "/acknowledge").with(vendor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("ACKNOWLEDGED"));
        assertThat(openTasks(UUID.fromString(vpoId), "acknowledge-po")).isZero();
        mvc.perform(json(post(order + "/cancel"), Map.of("reason", "x")).with(sales))
                .andExpect(status().isConflict());

        assertThat(count("select count(*) from audit_log.audit_entry where record_id = ? and action in"
                + " ('ORDER_PO_RECEIVED', 'ORDER_PO_RETURNED', 'ORDER_PO_RESUBMITTED', 'ORDER_CONFIRMED',"
                + " 'ORDER_ACCEPTED', 'VENDOR_PO_ISSUED', 'ORDER_VENDOR_POS_ISSUED')", orderId)).isEqualTo(7);
        assertThat(count("select count(*) from audit_log.audit_entry where record_id = ? and action in"
                + " ('VENDOR_PO_QUERY_RAISED', 'VENDOR_PO_QUERY_ANSWERED', 'VENDOR_PO_ACKNOWLEDGED',"
                + " 'VENDOR_PO_FILE_DOWNLOADED')", vpoId)).isEqualTo(4);

        // ---- Production stages (EP-21, D-61) -----------------------------------------------------------
        mvc.perform(get("/api/v1/settings/production-stages").with(operations))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(5)))
                .andExpect(jsonPath("$[0].code").value("MATERIAL_RECEIVED"))
                .andExpect(jsonPath("$[2].clientName").value("Quality check"));
        mvc.perform(get("/api/v1/settings/production-stages").with(customer)).andExpect(status().isForbidden());
        String production = vendorPo + "/production";
        mvc.perform(get(production).with(vendor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mayUpdate").value(false))
                .andExpect(jsonPath("$.blockedBy").isNotEmpty())
                .andExpect(jsonPath("$.nextStage").value("MATERIAL_RECEIVED"))
                .andExpect(jsonPath("$.stages[4].plannedDate").value(dueDate));
        mvc.perform(json(post(production), Map.of("stage", "MACHINING_STARTED")).with(vendor))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("STAGE_OUT_OF_ORDER"));

        // ---- The QAP comes before the first hold point (ST-22.1, ST-22.2, D-64) ----------------------------
        mvc.perform(json(post(production), Map.of("stage", "MATERIAL_RECEIVED")).with(vendor))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QAP_NOT_APPROVED"));
        UUID qualityId = staffUser("Qadir Quality", "FACTORY_HUB_QUALITY");
        RequestPostProcessor qualityUser = staff(qualityId, "FACTORY_HUB_QUALITY", "rfq:view", "vendor:view",
                "order:view", "quality:manage");
        String quality = order + "/quality";
        String myQuality = myOrder + "/quality";
        Map<String, Object> inProcess = new java.util.HashMap<>(Map.of("kind", "IN_PROCESS",
                "criteria", "Bores before plating", "location", "PRODUCTION_SITE"));
        Map<String, Object> qap = Map.of("notes", "Inspect to drawing revision B",
                "holdPoints", List.of(inProcess, Map.of("kind", "FINAL", "criteria", "Full dimensional and visual",
                        "location", "HUB")),
                "ctqs", List.of(
                        Map.of("holdPoint", "IN_PROCESS", "name", "Bore diameter", "specification", "25 H7",
                                "lowerLimit", 25.000, "upperLimit", 25.021, "unit", "mm", "method", "Bore gauge"),
                        Map.of("holdPoint", "FINAL", "name", "Surface finish", "specification", "No burrs"),
                        Map.of("holdPoint", "FINAL", "name", "Overall length", "lowerLimit", 119.9,
                                "upperLimit", 120.1, "unit", "mm")));
        mvc.perform(json(put(quality + "/qap"), qap).with(qualityUser))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LOCATION_REASON_REQUIRED"));
        inProcess.put("locationReason", "Bores are gauged on the machine before plating");
        mvc.perform(json(put(quality + "/qap"), qap).with(operations)).andExpect(status().isForbidden());
        mvc.perform(json(put(quality + "/qap"), qap).with(qualityUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qap.status").value("DRAFT"))
                .andExpect(jsonPath("$.qap.ctqs", hasSize(3)))
                .andExpect(jsonPath("$.qap.holdPoints[0].kind").value("IN_PROCESS"));
        mvc.perform(get(myQuality).with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qap").isEmpty());
        mvc.perform(post(quality + "/qap/send").with(qualityUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qap.status").value("SENT"));
        assertThat(lastEmailTo(setup.client().email()).subject()).startsWith("QAP for order " + orderNumber);
        mvc.perform(json(post(myQuality + "/qap/return"), Map.of("comment", "Add the thread check")).with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qap.status").value("RETURNED"));
        assertThat(lastEmailTo(email(qualityId)).body()).contains("Add the thread check");
        mvc.perform(post(quality + "/qap/send").with(qualityUser)).andExpect(status().isOk());
        mvc.perform(post(myQuality + "/qap/approve").with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qap.status").value("APPROVED"))
                .andExpect(jsonPath("$.qap.holdPoints[0].locationReason").isEmpty());
        mvc.perform(post(myQuality + "/qap/approve").with(customer)).andExpect(status().isConflict());
        mvc.perform(get(production).with(vendor)).andExpect(jsonPath("$.mayUpdate").value(true));
        String photo = upload(vendor, "PRODUCTION_PHOTO", "bar-stock.png", "image/png", pngImage());
        mvc.perform(json(post(production), Map.of("stage", "MATERIAL_RECEIVED", "note", "Bar stock arrived from the mill",
                        "photoFileId", photo)).with(vendor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.currentStage").value("MATERIAL_RECEIVED"))
                .andExpect(jsonPath("$.nextStage").value("MACHINING_STARTED"))
                .andExpect(jsonPath("$.updates[0].photoName").value("bar-stock.png"));
        mvc.perform(get(order).with(sales)).andExpect(jsonPath("$.status").value("IN_PRODUCTION"));
        mvc.perform(json(post(production), Map.of("stage", "MACHINING_STARTED")).with(vendor))
                .andExpect(status().isOk());
        mvc.perform(json(post(production), Map.of("stage", "HOLD_POINT_REACHED")).with(vendor))
                .andExpect(status().isOk());
        assertThat(lastEmailTo(email(operationsId)).subject()).isEqualTo(vpoNumber + " reached \"Hold point reached\"");

        // Operations sees plan against actual, corrects a stage back and moves the plan.
        String staffProduction = order + "/production";
        mvc.perform(get(staffProduction).with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].vendorName").value(setup.vendorName()))
                .andExpect(jsonPath("$[0].currentStage").value("HOLD_POINT_REACHED"))
                .andExpect(jsonPath("$[0].updates[2].photoFileId").value(photo))
                .andExpect(jsonPath("$[0].mayEdit").value(false));
        mvc.perform(json(post(staffProduction + "/" + vpoId + "/correct"), Map.of("stage", "MACHINING_STARTED",
                        "reason", "x")).with(sales))
                .andExpect(status().isForbidden());
        mvc.perform(json(post(staffProduction + "/" + vpoId + "/correct"), Map.of("stage", "MACHINING_STARTED",
                        "reason", "Hold point is next week; vendor pressed it early")).with(operations))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].currentStage").value("MACHINING_STARTED"))
                .andExpect(jsonPath("$[0].stages[2].done").value(false))
                .andExpect(jsonPath("$[0].updates[0].kind").value("CORRECTION"));
        String later = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(30).toString();
        mvc.perform(json(put(staffProduction + "/" + vpoId + "/plan"), Map.of("dates",
                        List.of(Map.of("stage", "FINISHED", "plannedDate", later)))).with(operations))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PLAN_OUT_OF_ORDER"));
        mvc.perform(json(put(staffProduction + "/" + vpoId + "/plan"), Map.of("dates", List.of(
                        Map.of("stage", "FINISHED", "plannedDate", later),
                        Map.of("stage", "READY_FOR_PICKUP", "plannedDate", later)))).with(operations))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].stages[3].plannedDate").value(later));
        mvc.perform(get(production).with(vendor))
                .andExpect(jsonPath("$.nextStage").value("HOLD_POINT_REACHED"))
                .andExpect(jsonPath("$.updates[0].byName").value("factoryHub"));

        // Dashboards: the next stage due (ST-26.2, ST-26.5).
        mvc.perform(get("/api/v1/vendor-production/due").param("days", "60").with(vendor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.poNumber == '" + vpoNumber + "')].stageCode").value(hasItem("HOLD_POINT_REACHED")));
        String due = mvc.perform(get("/api/v1/vendor-production/due").param("days", "60").with(vendor))
                .andReturn().getResponse().getContentAsString();
        assertThat(due).doesNotContain(orderNumber).doesNotContain("Acme").doesNotContain(orderId);
        mvc.perform(get("/api/v1/production/due").param("days", "60").with(operations))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.poNumber == '" + vpoNumber + "')].vendorName").value(hasItem(setup.vendorName())));
        mvc.perform(get("/api/v1/production/due").with(customer)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/vendor-production/due").with(customer)).andExpect(status().isForbidden());

        // The client sees stage names and dates only.
        String tracking = mvc.perform(get(myOrder + "/tracking").with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.started").value(true))
                .andExpect(jsonPath("$.currentStageName").value("Machining started"))
                .andExpect(jsonPath("$.stages[0].doneOn").isNotEmpty())
                .andExpect(jsonPath("$.stages[2].name").value("Quality check"))
                .andReturn().getResponse().getContentAsString();
        String clientOrder = mvc.perform(get(myOrder).with(customer))
                .andExpect(jsonPath("$.statusName").value("In production"))
                .andReturn().getResponse().getContentAsString();
        for (String text : List.of(tracking, clientOrder)) {
            assertThat(text).doesNotContainIgnoringCase("vendor").doesNotContain(setup.vendorName())
                    .doesNotContain("Bar stock arrived").doesNotContain(photo).doesNotContain(vpoNumber);
        }
        mvc.perform(get(myOrder + "/tracking").with(bearer(stranger.accessToken()))).andExpect(status().isNotFound());
        mvc.perform(post("/api/v1/files/" + photo + "/download-url").with(customer)).andExpect(status().is4xxClientError());
        mvc.perform(post("/api/v1/files/" + photo + "/download-url").with(operations)).andExpect(status().isOk());
        assertThat(count("select count(*) from audit_log.audit_entry where record_id = ? and action in"
                + " ('PRODUCTION_STAGE_REACHED', 'PRODUCTION_STAGE_CORRECTED', 'PRODUCTION_PLAN_CHANGED')", vpoId))
                .isEqualTo(5);
        assertThat(count("select count(*) from audit_log.audit_entry where record_id = ? and action ="
                + " 'ORDER_IN_PRODUCTION'", orderId)).isEqualTo(1);

        // ---- Hold-point inspections and NCRs (ST-22.3 to ST-22.5, D-64, D-65) -----------------------------
        assertThat(lastEmailTo(email(qualityId)).subject()).isEqualTo("In-process inspection requested on " + vpoNumber);
        mvc.perform(json(post(production), Map.of("stage", "HOLD_POINT_REACHED")).with(vendor))
                .andExpect(status().isOk());
        assertThat(count("select count(*) from quality.inspection where vendor_po_id = ?", UUID.fromString(vpoId)))
                .isEqualTo(1);
        mvc.perform(json(post(production), Map.of("stage", "FINISHED")).with(vendor))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("HOLD_POINT_NOT_CLEARED"));
        String staffQuality = mvc.perform(get(quality).with(operations))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inspections", hasSize(1)))
                .andExpect(jsonPath("$.inspections[0].status").value("REQUESTED"))
                .andExpect(jsonPath("$.inspections[0].location").value("PRODUCTION_SITE"))
                .andExpect(jsonPath("$.inspections[0].vendorName").value(setup.vendorName()))
                .andExpect(jsonPath("$.mayManage").value(false))
                .andReturn().getResponse().getContentAsString();
        String firstInspection = "/api/v1/inspections/" + JsonPath.read(staffQuality, "$.inspections[0].id");
        String boreId = JsonPath.read(staffQuality, "$.qap.ctqs[0].id");
        String finishId = JsonPath.read(staffQuality, "$.qap.ctqs[1].id");
        String lengthId = JsonPath.read(staffQuality, "$.qap.ctqs[2].id");
        mvc.perform(get("/api/v1/inspections").with(qualityUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.poNumber == '" + vpoNumber + "')].status").value(hasItem("REQUESTED")));
        mvc.perform(get("/api/v1/inspections").with(customer)).andExpect(status().isForbidden());
        mvc.perform(get("/api/v1/inspections/inspectors").with(qualityUser))
                .andExpect(jsonPath("$[?(@.userId == '" + qualityId + "')].name").value(hasItem("Qadir Quality")));
        String today = LocalDate.now(ZoneId.of("Asia/Kolkata")).toString();
        mvc.perform(json(post(firstInspection + "/schedule"), Map.of("location", "PRODUCTION_SITE",
                        "scheduledOn", today, "inspectorId", qualityId)).with(qualityUser))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("LOCATION_REASON_REQUIRED"));
        mvc.perform(json(post(firstInspection + "/results"), Map.of("measurements", List.of(
                        Map.of("ctqParameterId", boreId, "value", 25.01)))).with(qualityUser))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INSPECTION_NOT_SCHEDULED"));
        mvc.perform(json(post(firstInspection + "/schedule"), Map.of("location", "HUB", "scheduledOn", today,
                        "inspectorId", qualityId)).with(qualityUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inspections[0].status").value("SCHEDULED"))
                .andExpect(jsonPath("$.inspections[0].inspectorName").value("Qadir Quality"));
        assertThat(lastEmailTo(vendorEmail(setup.vendorId())).subject())
                .isEqualTo("In-process inspection of " + vpoNumber + " on " + today);
        String evidence = upload(qualityUser, "INSPECTION_EVIDENCE", "bore.png", "image/png", pngImage());
        mvc.perform(json(post(firstInspection + "/results"), Map.of("measurements", List.of(
                        Map.of("ctqParameterId", boreId, "value", 25.03)), "note", "Bore oversize",
                        "fileIds", List.of(evidence))).with(qualityUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inspections[0].status").value("FAILED"))
                .andExpect(jsonPath("$.inspections[0].measurements[0].conforming").value(false))
                .andExpect(jsonPath("$.inspections[0].evidence[0].fileName").value("bore.png"))
                .andExpect(jsonPath("$.ncrs[0].status").value("OPEN"));
        String vendorQuality = mvc.perform(get(vendorPo + "/quality").with(vendor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.qap.status").value("APPROVED"))
                .andExpect(jsonPath("$.inspections[0].status").value("FAILED"))
                .andExpect(jsonPath("$.ncrs[0].description").value(org.hamcrest.Matchers.startsWith(
                        "Bore diameter 25.03 mm (min 25, max 25.021 mm)")))
                .andReturn().getResponse().getContentAsString();
        assertThat(vendorQuality).doesNotContain("Acme").doesNotContain(orderNumber).doesNotContain(orderId)
                .doesNotContain("Add the thread check").doesNotContain(evidence);
        mvc.perform(get("/api/v1/inspections").with(qualityUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[?(@.poNumber == '" + vpoNumber + "')].status").value(hasItem("FAILED")))
                .andExpect(jsonPath("$[?(@.poNumber == '" + vpoNumber + "')].ncrStatus").value(hasItem("OPEN")));
        String ncrId = JsonPath.read(mvc.perform(get(quality).with(qualityUser)).andReturn().getResponse()
                .getContentAsString(), "$.ncrs[0].id");
        mvc.perform(json(post("/api/v1/ncrs/" + ncrId + "/disposition"), Map.of("disposition", "REWORK",
                        "reason", "Re-bore to size")).with(qualityUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ncrs[0].status").value("AWAITING_REINSPECTION"))
                .andExpect(jsonPath("$.inspections", hasSize(2)))
                .andExpect(jsonPath("$.inspections[1].attempt").value(2))
                .andExpect(jsonPath("$.inspections[1].location").value("PRODUCTION_SITE"));
        String secondInspection = "/api/v1/inspections/" + JsonPath.read(mvc.perform(get(quality).with(qualityUser))
                .andReturn().getResponse().getContentAsString(), "$.inspections[1].id");
        mvc.perform(json(post(secondInspection + "/schedule"), Map.of("location", "HUB", "scheduledOn", today,
                "inspectorId", qualityId)).with(qualityUser)).andExpect(status().isOk());
        mvc.perform(json(post(secondInspection + "/results"), Map.of("measurements", List.of(
                        Map.of("ctqParameterId", boreId, "value", 25.01)))).with(qualityUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inspections[1].status").value("PASSED"))
                .andExpect(jsonPath("$.ncrs[0].status").value("CLOSED"))
                .andExpect(jsonPath("$.ncrs[0].outcome").value("Re-inspection passed"));

        // The final hold point fails on a visual check; the client accepts the parts as they are.
        mvc.perform(json(post(production), Map.of("stage", "FINISHED")).with(vendor)).andExpect(status().isOk());
        String finalInspection = "/api/v1/inspections/" + JsonPath.read(mvc.perform(get(quality).with(qualityUser))
                .andReturn().getResponse().getContentAsString(), "$.inspections[2].id");
        mvc.perform(json(post(finalInspection + "/schedule"), Map.of("location", "TPIA", "tpiaName", "Bureau Test Labs",
                "scheduledOn", today, "inspectorId", qualityId)).with(qualityUser)).andExpect(status().isOk());
        mvc.perform(json(post(finalInspection + "/results"), Map.of("measurements", List.of(
                        Map.of("ctqParameterId", lengthId, "value", 120.0)))).with(qualityUser))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CTQ_MISSING"));
        mvc.perform(json(post(finalInspection + "/results"), Map.of("measurements", List.of(
                        Map.of("ctqParameterId", lengthId, "value", 120.0),
                        Map.of("ctqParameterId", finishId, "conforming", false, "note", "Burr on chamfer")))).with(qualityUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inspections[2].status").value("FAILED"))
                .andExpect(jsonPath("$.ncrs[1].status").value("OPEN"));
        String concessionId = JsonPath.read(mvc.perform(get(quality).with(qualityUser)).andReturn().getResponse()
                .getContentAsString(), "$.ncrs[1].id");
        mvc.perform(json(post("/api/v1/ncrs/" + concessionId + "/disposition"), Map.of("disposition", "USE_AS_IS",
                        "reason", "Burr on a non-functional chamfer")).with(qualityUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ncrs[1].status").value("AWAITING_CLIENT"));
        assertThat(lastEmailTo(setup.client().email()).subject()).isEqualTo("Concession requested on order "
                + orderNumber);
        mvc.perform(json(post(production), Map.of("stage", "READY_FOR_PICKUP")).with(vendor))
                .andExpect(status().isConflict());
        String clientQuality = mvc.perform(get(myQuality).with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.inspections", hasSize(3)))
                .andExpect(jsonPath("$.concessions", hasSize(1)))
                .andExpect(jsonPath("$.concessions[0].status").value("AWAITING_CLIENT"))
                .andExpect(jsonPath("$.mayDecide").value(true))
                .andReturn().getResponse().getContentAsString();
        assertThat(clientQuality).doesNotContainIgnoringCase("vendor").doesNotContain(setup.vendorName())
                .doesNotContain(vpoNumber).doesNotContain("gauged on the machine").doesNotContain(evidence)
                .doesNotContain("Re-bore to size");
        mvc.perform(post(myQuality + "/concessions/" + concessionId + "/accept").with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.concessions[0].status").value("CLOSED"));
        mvc.perform(json(post(production), Map.of("stage", "READY_FOR_PICKUP")).with(vendor))
                .andExpect(status().isOk());

        // ---- QC documents and the client's approval (ST-22.6, D-66) --------------------------------------
        mvc.perform(post(quality + "/pack/send").with(qualityUser))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QC_PACK_NOT_READY"));
        String mtc = upload(vendor, "QC_DOCUMENT", "mtc-vishwakarma.pdf", "application/pdf", drawingPdf());
        mvc.perform(json(post(vendorPo + "/quality/documents"), Map.of("kind", "MATERIAL_TEST_CERTIFICATE",
                        "title", "Mill test certificate", "fileId", mtc)).with(vendor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents[0].status").value("SUBMITTED"));
        String documentId = JsonPath.read(mvc.perform(get(quality).with(qualityUser)).andReturn().getResponse()
                .getContentAsString(), "$.documents[0].id");
        mvc.perform(json(post("/api/v1/qc-documents/" + documentId + "/verify"), Map.of("noVendorIdentity", false))
                        .with(qualityUser))
                .andExpect(status().isBadRequest());
        byte[] cleaned = drawingPdf();
        String cleanedId = upload(qualityUser, "QC_REPORT", "mtc.pdf", "application/pdf", cleaned);
        mvc.perform(json(post("/api/v1/qc-documents/" + documentId + "/verify"), Map.of("noVendorIdentity", true,
                        "clientFileId", cleanedId)).with(qualityUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.documents[0].status").value("VERIFIED"));
        String fai = upload(qualityUser, "QC_REPORT", "fai-report.pdf", "application/pdf", drawingPdf());
        mvc.perform(json(post(quality + "/documents"), Map.of("kind", "FAI", "title", "First article inspection",
                        "fileId", fai)).with(qualityUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.missing", hasSize(0)));
        mvc.perform(get(myQuality).with(customer)).andExpect(jsonPath("$.documents", hasSize(0)));
        mvc.perform(post(quality + "/pack/send").with(qualityUser))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pack.status").value("SENT"));
        assertThat(lastEmailTo(setup.client().email()).subject()).startsWith("QC documents for order " + orderNumber);
        mvc.perform(json(post(vendorPo + "/quality/documents"), Map.of("kind", "OTHER", "title", "Late",
                        "fileId", mtc)).with(vendor))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("QC_PACK_WITH_CLIENT"));
        String packJson = mvc.perform(get(myQuality).with(customer))
                .andExpect(jsonPath("$.pack.status").value("SENT"))
                .andExpect(jsonPath("$.documents", hasSize(2)))
                .andExpect(jsonPath("$.documents[0].fileName").value("mtc.pdf"))
                .andReturn().getResponse().getContentAsString();
        assertThat(packJson).doesNotContainIgnoringCase("vendor").doesNotContain(mtc);
        byte[] downloaded = mvc.perform(get(myQuality + "/documents/" + documentId).with(customer))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(downloaded).isEqualTo(cleaned);
        mvc.perform(get(myQuality).with(bearer(stranger.accessToken()))).andExpect(status().isNotFound());
        mvc.perform(get(myQuality + "/documents/" + documentId).with(bearer(stranger.accessToken())))
                .andExpect(status().isNotFound());
        assertThat(context.getBean(com.efactory.hub.quality.QualityGates.class)
                .dispatchReady(UUID.fromString(orderId))).isFalse();
        mvc.perform(post(myQuality + "/pack/approve").with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.pack.status").value("APPROVED"));
        assertThat(context.getBean(com.efactory.hub.quality.QualityGates.class)
                .dispatchReady(UUID.fromString(orderId))).isTrue();
        assertThat(count("select count(*) from audit_log.audit_entry where record_type = 'qap' and action in"
                + " ('QAP_SAVED', 'QAP_SENT', 'QAP_RETURNED', 'QAP_APPROVED')")).isEqualTo(5);
        assertThat(count("select count(*) from audit_log.audit_entry where record_type = 'inspection' and action in"
                + " ('INSPECTION_REQUESTED', 'INSPECTION_SCHEDULED', 'INSPECTION_PASSED', 'INSPECTION_FAILED')"))
                .isEqualTo(9);
        assertThat(count("select count(*) from audit_log.audit_entry where record_type = 'ncr'")).isEqualTo(6);
        assertThat(count("select count(*) from audit_log.audit_entry where record_type in ('qc_document', 'qc_pack')"))
                .isEqualTo(6);

        // ---- Payment, dispatch clearance, shipment and delivery (EP-23, EP-24; D-68 to D-70) -------------
        RequestPostProcessor finance = staff(financeId, "FACTORY_HUB_FINANCE", "vendor:view", "vendor:rates",
                "order:view", "finance:view", "finance:manage");
        RequestPostProcessor logistics = staff(staffUser("Lata Logistics", "FACTORY_HUB_LOGISTICS"),
                "FACTORY_HUB_LOGISTICS", "order:view", "logistics:manage");
        String dispatch = order + "/dispatch";
        mvc.perform(get(dispatch).with(logistics))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ready").value(false))
                .andExpect(jsonPath("$.gate[0].passed").value(true))
                .andExpect(jsonPath("$.gate[1].passed").value(false))
                .andExpect(jsonPath("$.gate[2].passed").value(false))
                .andExpect(jsonPath("$.mayBook").value(false));
        Map<String, Object> booking = Map.of("scope", "FACTORY_HUB", "partnerName", "Safexpress", "docketNumber",
                "SX-55102", "deliveryAddress", "Plot 4, MIDC Bhosari, Pune", "pickupOn", today, "transitDays", 2);
        mvc.perform(json(post(dispatch + "/shipment"), booking).with(logistics))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DISPATCH_NOT_READY"));

        // The client clears dispatch; payment is still due, so the client is asked for it (FR-PS-16).
        mvc.perform(get(myOrder + "/dispatch").with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.mayClear").value(true))
                .andExpect(jsonPath("$.gate[1].passed").value(false));
        mvc.perform(json(post(myOrder + "/dispatch/clearance"), Map.of("note", "Ship to the Pune works"))
                        .with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.clearance.clearedAt").isNotEmpty())
                .andExpect(jsonPath("$.mayClear").value(false));
        assertThat(lastEmailTo(setup.client().email()).subject()).startsWith("Payment needed before dispatch");
        mvc.perform(json(post(myOrder + "/dispatch/clearance"), Map.of()).with(customer))
                .andExpect(status().isConflict());

        // Finance records receipts (ST-23.1); a wrong one is voided, never deleted.
        Map<String, Object> partPayment = Map.of("amount", 1000, "receivedOn", today, "method", "BANK_TRANSFER",
                "reference", "UTR-0001");
        mvc.perform(json(post(order + "/receipts"), partPayment).with(customer)).andExpect(status().isForbidden());
        mvc.perform(json(post(order + "/receipts"), partPayment).with(logistics)).andExpect(status().isForbidden());
        String paymentsJson = mvc.perform(json(post(order + "/receipts"), partPayment).with(finance))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.position.status").value("PART_PAID"))
                .andExpect(jsonPath("$.position.dispatchAllowed").value(false))
                .andExpect(jsonPath("$.margin.vendorPos[0].vendorName").value(setup.vendorName()))
                .andReturn().getResponse().getContentAsString();
        String receiptId = JsonPath.read(paymentsJson, "$.receipts[0].id");
        double orderTotal = ((Number) JsonPath.read(paymentsJson, "$.position.total")).doubleValue();
        mvc.perform(json(post(order + "/receipts/" + receiptId + "/void"), Map.of("reason", "Posted to the wrong order"))
                        .with(finance))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.position.status").value("AWAITING_PAYMENT"))
                .andExpect(jsonPath("$.receipts[0].voided").value(true));
        mvc.perform(json(post(order + "/receipts"), Map.of("amount", orderTotal, "receivedOn", today, "method",
                        "BANK_TRANSFER", "reference", "UTR-0002")).with(finance))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.position.status").value("PAID"))
                .andExpect(jsonPath("$.position.dispatchAllowed").value(true));
        mvc.perform(json(post(order + "/payment-release"), Map.of("reason", "Credit agreed")).with(finance))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("PAYMENT_ALREADY_MET"));
        mvc.perform(json(post(order + "/costs"), Map.of("kind", "LOGISTICS", "description", "Freight to Pune",
                        "amount", 1500)).with(finance))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.margin.otherCost").value(1500.0));
        mvc.perform(get(order + "/payments").with(operations))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.position.status").value("PAID"))
                .andExpect(jsonPath("$.margin").doesNotExist());
        String clientPayments = mvc.perform(get(myOrder + "/payments").with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.receipts", hasSize(1)))
                .andExpect(jsonPath("$.position.status").value("PAID"))
                .andReturn().getResponse().getContentAsString();
        assertThat(clientPayments).doesNotContainIgnoringCase("vendor").doesNotContain("Freight")
                .doesNotContain("UTR-0001");
        mvc.perform(get(myOrder + "/payments").with(bearer(stranger.accessToken()))).andExpect(status().isNotFound());
        mvc.perform(get("/api/v1/finance/receivables").with(customer)).andExpect(status().isForbidden());

        // Every gate passes: the shipment is booked and the order is Dispatched (ST-24.2, ST-24.3).
        mvc.perform(json(post(dispatch + "/shipment"), booking).with(operations)).andExpect(status().isForbidden());
        LocalDate eta = LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(2 + 3);
        mvc.perform(json(post(dispatch + "/shipment"), booking).with(logistics))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shipment.status").value("BOOKED"))
                .andExpect(jsonPath("$.shipment.bufferDays").value(3))
                .andExpect(jsonPath("$.shipment.eta").value(eta.toString()));
        mvc.perform(get(order).with(sales)).andExpect(jsonPath("$.status").value("DISPATCHED"));
        assertThat(lastEmailTo(setup.client().email()).subject()).isEqualTo("Dispatched: " + orderNumber);
        mvc.perform(json(post(dispatch + "/shipment/tracking"), Map.of("status", "DELIVERED")).with(logistics))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SHIPMENT_STEP_NOT_ALLOWED"));
        mvc.perform(json(post(dispatch + "/shipment/tracking"), Map.of("status", "PICKED_UP")).with(logistics))
                .andExpect(status().isOk());
        mvc.perform(json(post(dispatch + "/shipment/tracking"), Map.of("status", "IN_TRANSIT", "eta",
                        eta.plusDays(2).toString(), "note", "Held at the Nashik checkpost")).with(logistics))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shipment.events", hasSize(3)));
        assertThat(lastEmailTo(setup.client().email()).subject()).isEqualTo("New delivery date: " + orderNumber);
        String clientDispatch = mvc.perform(get(myOrder + "/dispatch").with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shipment.statusName").value("In transit"))
                .andExpect(jsonPath("$.shipment.events", hasSize(3)))
                .andReturn().getResponse().getContentAsString();
        assertThat(clientDispatch).doesNotContain("Safexpress").doesNotContain("SX-55102").doesNotContain("Nashik")
                .doesNotContainIgnoringCase("vendor").doesNotContain(vpoNumber);

        // Proof of delivery: the order is Delivered and the client downloads the POD (ST-24.5).
        byte[] podImage = pngImage();
        String podFile = upload(logistics, "PROOF_OF_DELIVERY", "pod-signature.png", "image/png", podImage);
        mvc.perform(json(post(dispatch + "/shipment/delivery"), Map.of("recipientName", "R. Kulkarni",
                        "deliveredAt", java.time.Instant.now().toString(), "files", List.of())).with(logistics))
                .andExpect(status().isBadRequest());
        mvc.perform(json(post(dispatch + "/shipment/delivery"), Map.of("recipientName", "R. Kulkarni",
                        "deliveredAt", java.time.Instant.now().toString(), "grnNumber", "GRN-4471", "files",
                        List.of(Map.of("kind", "SIGNATURE", "fileId", podFile)))).with(logistics))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.shipment.status").value("DELIVERED"))
                .andExpect(jsonPath("$.orderStatus").value("DELIVERED"));
        assertThat(lastEmailTo(setup.client().email()).subject()).isEqualTo("Delivered: " + orderNumber);
        String podId = JsonPath.read(mvc.perform(get(myOrder + "/dispatch").with(customer))
                .andExpect(jsonPath("$.shipment.grnNumber").value("GRN-4471"))
                .andReturn().getResponse().getContentAsString(), "$.shipment.podFiles[0].id");
        assertThat(mvc.perform(get(myOrder + "/dispatch/pod/" + podId).with(customer)).andExpect(status().isOk())
                .andReturn().getResponse().getContentAsByteArray()).isEqualTo(podImage);
        mvc.perform(get(myOrder + "/dispatch/pod/" + podId).with(bearer(stranger.accessToken())))
                .andExpect(status().isNotFound());

        // The vendor invoices its PO; payment follows its own terms and the inspection pass (ST-23.3, D-69).
        mvc.perform(get(vendorPo + "/payment").with(vendor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("NO_INVOICE"))
                .andExpect(jsonPath("$.inspectionPassed").value(true))
                .andExpect(jsonPath("$.mayInvoice").value(true));
        String invoiceFile = upload(vendor, "VENDOR_INVOICE", "invoice-101.pdf", "application/pdf", drawingPdf());
        Map<String, Object> invoice = Map.of("invoiceNumber", "VW/26-27/101", "invoiceDate", today,
                "taxableAmount", 120000, "gstAmount", 21600, "fileId", invoiceFile);
        String vendorPayment = mvc.perform(json(post(vendorPo + "/invoice"), invoice).with(vendor))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("SCHEDULED"))
                .andExpect(jsonPath("$.dueOn").isNotEmpty())
                .andExpect(jsonPath("$.invoice.total").value(141600.0))
                .andReturn().getResponse().getContentAsString();
        assertThat(vendorPayment).doesNotContain(setup.client().email()).doesNotContain(orderNumber);
        mvc.perform(json(post(vendorPo + "/invoice"), invoice).with(vendor))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("INVOICE_EXISTS"));
        mvc.perform(get("/api/v1/finance/payables").with(vendor)).andExpect(status().isForbidden());
        String invoiceId = JsonPath.read(vendorPayment, "$.invoice.id");
        mvc.perform(json(post("/api/v1/finance/invoices/" + invoiceId + "/paid"), Map.of("paidOn", today,
                        "reference", "NEFT-889")).with(finance))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.state").value("PAID"));
        assertThat(lastEmailTo(vendorEmail(setup.vendorId())).subject()).isEqualTo("Payment made: " + vpoNumber);
        assertThat(count("select count(*) from audit_log.audit_entry where record_type = 'payment' and record_id = ?",
                orderId)).isEqualTo(4);
        assertThat(count("select count(*) from audit_log.audit_entry where record_type = 'order' and record_id = ?"
                + " and action in ('DISPATCH_CLEARED', 'SHIPMENT_BOOKED', 'SHIPMENT_UPDATED', 'SHIPMENT_DELIVERED',"
                + " 'ORDER_DISPATCHED', 'ORDER_DELIVERED', 'POD_DOWNLOADED')", orderId)).isEqualTo(8);
        assertThat(count("select count(*) from audit_log.audit_entry where record_type = 'vendor_payable'"
                + " and tenant_id = ?", setup.vendorId())).isEqualTo(2);
    }

    private static byte[] pngImage() throws Exception {
        java.awt.image.BufferedImage image = new java.awt.image.BufferedImage(8, 8,
                java.awt.image.BufferedImage.TYPE_INT_RGB);
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        javax.imageio.ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    record Quotable(String rfq, UUID rfqId, Registered client, RequestPostProcessor customer,
            RequestPostProcessor sales, UUID vendorId, String vendorName) {
    }

    /** A one-part RFQ (120 pcs) sent to one vendor that quoted INR 1,000 and 20 days, chosen for the part. */
    private Quotable quotable(String salesName) throws Exception {
        UUID salesId = staffUser(salesName, "FACTORY_HUB_SALES");
        UUID engineerAId = staffUser("Quote Engineer A", "FACTORY_HUB_ENGINEER");
        UUID engineerBId = staffUser("Quote Engineer B", "FACTORY_HUB_ENGINEER");
        RequestPostProcessor engineerA = staff(engineerAId, "FACTORY_HUB_ENGINEER", ENGINEER);
        RequestPostProcessor engineerB = staff(engineerBId, "FACTORY_HUB_ENGINEER", ENGINEER);
        Registered client = registerCustomer("buyer" + shortId() + "@example.com");
        RequestPostProcessor customer = bearer(client.accessToken());
        activate(client.customerId(), salesId);
        String rfqId = id(mvc.perform(post("/api/v1/rfqs").with(customer)).andReturn());
        String rfq = "/api/v1/rfqs/" + rfqId;
        mvc.perform(json(put(rfq + "/details"), Map.of("title", "Gearbox parts")).with(customer))
                .andExpect(status().isOk());
        String drawing = upload(customer, "RFQ_FILE", "housing.pdf", "application/pdf", drawingPdf());
        String partId = JsonPath.read(mvc.perform(json(post(rfq + "/parts"), part("Housing", 120, drawing, null))
                .with(customer)).andReturn().getResponse().getContentAsString(), "$.parts[0].id");
        mvc.perform(json(post(rfq + "/actions"), Map.of("action", "submit")).with(customer))
                .andExpect(status().isOk());
        mvc.perform(json(put(rfq + "/parts/" + partId + "/review"), review("FEASIBLE", List.of("CNC"),
                "Machined casing")).with(engineerA)).andExpect(status().isOk());
        String refNo = release(rfq, drawing, null, null, engineerA, engineerB);
        String vendorName = "Shree CNC " + shortId();
        UUID cnc = vendor(vendorName, "ACTIVE", List.of("CNC"), true);
        mvc.perform(json(post(rfq + "/vendor-invites"), Map.of("vendorIds", List.of(cnc), "dueDate",
                        LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(5).toString())).with(engineerA))
                .andExpect(status().isOk());
        mvc.perform(json(put("/api/v1/vendor-rfqs/" + refNo + "/quote"), Map.of("lines",
                        List.of(line(partId, "CAN_MAKE", 1000, 20)))).with(vendorUser(cnc)))
                .andExpect(status().isOk());
        MvcResult panel = mvc.perform(get(rfq + "/vendors").with(engineerA)).andReturn();
        String inviteId = only(panel, "$.invites[?(@.vendorId == '" + cnc + "')].id");
        mvc.perform(json(put(rfq + "/vendor-selections"), Map.of("parts", List.of(Map.of("partId", partId,
                "inviteId", inviteId)))).with(engineerA)).andExpect(status().isOk());
        RequestPostProcessor sales = staff(salesId, "FACTORY_HUB_SALES", "rfq:view", "quote:prepare");
        return new Quotable(rfq, UUID.fromString(rfqId), client, customer, sales, cnc, vendorName);
    }

    private static Map<String, Object> quotationInput(String lineId, int margin, int validDays) {
        return Map.of("validUntil", LocalDate.now(ZoneId.of("Asia/Kolkata")).plusDays(validDays).toString(),
                "logisticsCharge", 2000, "notes", "Prices per unit, excluding GST",
                "lines", List.of(Map.of("lineId", lineId, "description", "Housing, EN8", "materialPerUnit", 50,
                        "inspectionPerUnit", 25, "marginPercent", margin, "gstPercent", 18, "leadTimeDays", 25)));
    }

    // ---- Helpers -----------------------------------------------------------------------------------

    record Registered(String email, String accessToken, UUID customerId) {
    }

    /** Anonymises the drawings (and excludes the model), prepares the release and has engineer B approve it. */
    private String release(String rfq, String drawing, String model, String otherDrawing,
            RequestPostProcessor engineerA, RequestPostProcessor engineerB) throws Exception {
        String anon = rfq + "/anonymisation";
        Map<String, Object> flatten = Map.of("titleBlock", Map.of("x", 0.6, "y", 0.8, "width", 0.38, "height", 0.18),
                "masks", List.of(Map.of("page", 1, "x", 0.05, "y", 0.03, "width", 0.6, "height", 0.08)));
        for (String file : new String[] {drawing, otherDrawing}) {
            if (file != null) {
                mvc.perform(json(post(anon + "/sources/" + file + "/flatten"), flatten).with(engineerA))
                        .andExpect(status().isOk());
            }
        }
        if (model != null) {
            mvc.perform(json(post(anon + "/sources/" + model + "/exclude"), Map.of("reason", "Drawing is enough"))
                    .with(engineerA)).andExpect(status().isOk());
        }
        MvcResult prepared = mvc.perform(json(post(anon + "/release"), Map.of("checklist", CHECKLIST))
                .with(engineerA)).andExpect(status().isOk()).andReturn();
        String body = prepared.getResponse().getContentAsString();
        String releaseId = JsonPath.read(body, "$.awaitingCheck.id");
        mvc.perform(json(post(anon + "/releases/" + releaseId + "/approve"), Map.of()).with(engineerB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.released").value(true));
        return JsonPath.read(body, "$.refNo");
    }

    /** A vendor in the given status with skills, one machine (audit-verified or not) and an owner user. */
    private UUID vendor(String name, String status, List<String> skills, boolean verifiedMachine) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                insert into vendor.vendor (id, company_name, company_name_key, gstin, factory_location, status, source,
                  vendor_number, factory_city, factory_state, created_at, updated_at, version)
                values (?, ?, ?, ?, 'Pune', ?, 'INVITED', ?, 'Pune', 'Maharashtra', now(), now(), 0)""",
                id, name, name.toLowerCase().replace(" ", ""), "27AAAA" + shortId().toUpperCase().substring(0, 4)
                        + "A1Z5", status, "EFG-VND-T" + shortId().substring(0, 5).toUpperCase());
        for (String skill : skills) {
            jdbc.update("""
                    insert into vendor.vendor_skill (vendor_id, skill_tag_id)
                    select ?, id from vendor.skill_tag where code = ?""", id, skill);
        }
        jdbc.update("""
                insert into vendor.machine (id, vendor_id, machine_type, make, model, quantity, claim_status,
                  audit_verified, created_at, updated_at, version)
                values (?, ?, 'VMC', 'Haas', 'VF-2', 2, 'ACCEPTED', ?, now(), now(), 0)""",
                UUID.randomUUID(), id, verifiedMachine);
        UUID owner = UUID.randomUUID();
        jdbc.update("""
                insert into iam.user_account (id, email, display_name, audience, tenant_id, status, created_at,
                  updated_at, version)
                values (?, ?, ?, 'VENDOR', ?, 'ACTIVE', now(), now(), 0)""", owner,
                "owner" + owner.toString().substring(0, 8) + "@vendor.example", "Owner of " + name, id);
        jdbc.update("insert into iam.user_role (user_id, role_code, granted_at) values (?, 'VENDOR_SUPER_ADMIN', now())",
                owner);
        return id;
    }

    private String vendorEmail(UUID vendorId) {
        return jdbc.queryForObject("select email from iam.user_account where tenant_id = ? order by created_at"
                + " limit 1", String.class, vendorId);
    }

    private RequestPostProcessor vendorUser(UUID vendorId) {
        UUID userId = jdbc.queryForObject("select id from iam.user_account where tenant_id = ? limit 1", UUID.class,
                vendorId);
        return jwt().jwt(token -> token.subject(userId.toString()).claim("tenant", vendorId.toString())
                        .claim("aud_type", "VENDOR"))
                .authorities(authorities("VENDOR_SUPER_ADMIN", "team:manage", "company:edit", "rfq:quote",
                        "po:respond"));
    }

    private void runReminders() throws Exception {
        Object jobs = context.getBean("quotationJobs");
        Method remind = jobs.getClass().getMethod("remind");
        remind.setAccessible(true);
        remind.invoke(jobs);
    }

    private static Map<String, Object> review(String feasibility, List<String> skills, String description) {
        Map<String, Object> body = new java.util.HashMap<>();
        body.put("feasibility", feasibility);
        body.put("requiredSkills", skills);
        body.put("dfmNotes", "Wall thickness fine");
        if (description != null) {
            body.put("vendorDescription", description);
        }
        return body;
    }

    private static Map<String, Object> line(String partId, String feasibility, double price, int days) {
        return Map.of("partId", partId, "feasibility", feasibility, "unitPrice", price, "leadTimeDays", days);
    }

    private Registered registerCustomer(String email) throws Exception {
        anonymous(post("/api/v1/auth/registration-links"), Map.of("email", email, "audience", "CUSTOMER"))
                .andExpect(status().isAccepted());
        Matcher token = TOKEN.matcher(lastEmailTo(email).body());
        assertThat(token.find()).isTrue();
        MvcResult step = anonymous(post("/api/v1/auth/signup/customer"), Map.of("token", token.group(1),
                "companyName", "Acme Gears " + shortId(), "contactName", "Priya Shah", "mobile",
                "9" + String.format("%09d", ThreadLocalRandom.current().nextInt(1_000_000_000)),
                "location", "Pune", "primaryIndustry", "Automotive", "password", PASSWORD, "otpChannel", "EMAIL"))
                .andExpect(status().isCreated()).andReturn();
        Matcher code = CODE.matcher(lastEmailTo(email).body());
        assertThat(code.find()).isTrue();
        MvcResult session = anonymous(post("/api/v1/auth/otp/verify"), Map.of("challengeId",
                JsonPath.read(step.getResponse().getContentAsString(), "$.nextStep.challengeId"),
                "code", code.group(1))).andExpect(status().isOk()).andReturn();
        String body = session.getResponse().getContentAsString();
        return new Registered(email, JsonPath.read(body, "$.accessToken"),
                UUID.fromString(JsonPath.read(body, "$.user.tenantId")));
    }

    private void activate(UUID customerId, UUID rmUserId) {
        jdbc.update("""
                update customer.customer set status = 'ACCOUNT_ACTIVE', legal_name = 'Test Company Private Limited',
                  kyc_verified_at = now(), rm_user_id = ? where id = ?""", rmUserId, customerId);
        for (String kind : List.of("NDA", "MSA")) {
            jdbc.update("""
                    insert into customer.agreement (id, customer_id, kind, revision, status, template_code,
                      template_version, generated_file_id, decided_at, valid_from, valid_until, created_at, updated_at,
                      version)
                    values (?, ?, ?, 1, 'VERIFIED', ?, 1, ?, now(), ?, ?, now(), now(), 0)""",
                    UUID.randomUUID(), customerId, kind, kind, UUID.randomUUID(), LocalDate.now().minusDays(1),
                    LocalDate.now().plusYears(2));
        }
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

    private static Map<String, Object> part(String name, int quantity, String drawing, String model) {
        List<Map<String, String>> files = new ArrayList<>();
        files.add(Map.of("kind", "DRAWING_2D", "fileId", drawing));
        if (model != null) {
            files.add(Map.of("kind", "MODEL_3D", "fileId", model));
        }
        return Map.of("name", name, "customerPartNumber", "AG-7731", "quantity", quantity,
                "tolerance", "0.02 mm", "files", files, "selections", List.of(
                        Map.of("key", "MATERIAL", "codes", List.of("METAL", "FERROUS", "CARBON_STEEL", "CS_EN8")),
                        Map.of("key", "PROCESS", "codes", List.of("MACHINING", "MCH_TURNING"))));
    }

    private static byte[] drawingPdf() throws Exception {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage(new PDRectangle(842, 595));
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                content.beginText();
                content.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD), 18);
                content.newLineAtOffset(60, 560);
                content.showText(SECRET);
                content.endText();
                content.addRect(100, 200, 300, 150);
                content.stroke();
            }
            document.save(out);
            return out.toByteArray();
        }
    }

    private String upload(RequestPostProcessor user, String purpose, String fileName, String contentType,
            byte[] content) throws Exception {
        MvcResult started = mvc.perform(json(post("/api/v1/files/uploads"), Map.of("purpose", purpose,
                        "fileName", fileName, "contentType", contentType, "sizeBytes", content.length)).with(user))
                .andExpect(status().isCreated()).andReturn();
        String fileId = JsonPath.read(started.getResponse().getContentAsString(), "$.fileId");
        String sha256 = Base64.getEncoder().encodeToString(MessageDigest.getInstance("SHA-256").digest(content));
        MvcResult part = mvc.perform(json(post("/api/v1/files/uploads/" + fileId + "/parts"),
                        Map.of("partNumber", 1, "sha256", sha256)).with(user))
                .andExpect(status().isOk()).andReturn();
        String body = part.getResponse().getContentAsString();
        HttpRequest.Builder request = HttpRequest.newBuilder(URI.create(JsonPath.read(body, "$.url")))
                .PUT(HttpRequest.BodyPublishers.ofByteArray(content));
        Map<String, String> headers = JsonPath.read(body, "$.headers");
        headers.forEach(request::header);
        assertThat(http.send(request.build(), HttpResponse.BodyHandlers.ofString()).statusCode()).isEqualTo(200);
        mvc.perform(post("/api/v1/files/uploads/" + fileId + "/complete").with(user)).andExpect(status().isOk());
        return fileId;
    }

    private static String id(MvcResult result) throws Exception {
        return JsonPath.read(result.getResponse().getContentAsString(), "$.id");
    }

    private static String only(MvcResult result, String path) throws Exception {
        List<String> values = JsonPath.read(result.getResponse().getContentAsString(), path);
        assertThat(values).hasSize(1);
        return values.getFirst();
    }

    private int openTasks(UUID recordId, String taskCode) {
        return count("select count(*) from wf.task where record_id = ? and task_code = ? and status = 'OPEN'",
                recordId, taskCode);
    }

    private static RequestPostProcessor bearer(String accessToken) {
        return request -> {
            request.addHeader(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken);
            return request;
        };
    }

    private MockHttpServletRequestBuilder json(MockHttpServletRequestBuilder request, Map<String, ?> body) {
        return request.contentType(MediaType.APPLICATION_JSON).content(json.writeValueAsString(body));
    }

    private ResultActions anonymous(MockHttpServletRequestBuilder request, Map<String, ?> body) throws Exception {
        return mvc.perform(json(request, body));
    }

    private static RequestPostProcessor staff(UUID userId, String role, String... permissions) {
        return jwt().jwt(token -> token.subject(userId.toString()).claim("aud_type", "FACTORY_HUB"))
                .authorities(authorities(role, permissions));
    }

    private static SimpleGrantedAuthority[] authorities(String role, String... permissions) {
        List<SimpleGrantedAuthority> authorities = new ArrayList<>();
        authorities.add(new SimpleGrantedAuthority("ROLE_" + role));
        for (String permission : permissions) {
            authorities.add(new SimpleGrantedAuthority("PERM_" + permission));
        }
        return authorities.toArray(new SimpleGrantedAuthority[0]);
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

    private static String shortId() {
        return UUID.randomUUID().toString().substring(0, 8);
    }
}
