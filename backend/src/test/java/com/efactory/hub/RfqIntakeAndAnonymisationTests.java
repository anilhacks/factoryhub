package com.efactory.hub;

import com.efactory.hub.notification.internal.EmailChannel;
import com.efactory.hub.notification.internal.FakeChannels.FakeEmailChannel;
import com.efactory.hub.notification.internal.OutgoingEmail;
import com.efactory.hub.shared.numbering.BusinessNumbers;
import com.efactory.hub.shared.numbering.NumberType;
import com.efactory.hub.workflow.WorkflowEngine;
import com.jayway.jsonpath.JsonPath;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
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
import tools.jackson.databind.json.JsonMapper;

import java.io.ByteArrayOutputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.security.MessageDigest;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Base64;
import java.util.HashMap;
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
import static org.hamcrest.Matchers.not;
import static org.hamcrest.Matchers.startsWith;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Fifth increment (EP-14, EP-15, D-39 to D-43) end to end through the HTTP API: a customer's RFQ from draft to
 * back office review, a Sales enquiry linked to the client once they register, part revisions, and
 * anonymisation of the drawings with the checklist, second check and the release gate.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles({"local", "test"})
class RfqIntakeAndAnonymisationTests {

    private static final String PASSWORD = "copper lathe morning 42";
    private static final Pattern TOKEN = Pattern.compile("token=([A-Za-z0-9_-]+)");
    private static final Pattern CODE = Pattern.compile("code is (\\d{6})");
    private static final String SECRET = "ACME GEARS CONFIDENTIAL";
    private static final List<String> CHECKLIST = List.of("NAME_LOGO", "ADDRESS_CONTACT", "PART_NUMBERS",
            "TITLE_BLOCK", "METADATA");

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
    BusinessNumbers numbers;

    @BeforeEach
    void resetRateLimits() {
        Set<String> keys = redis.keys("iam:*link:*");
        if (keys != null && !keys.isEmpty()) {
            redis.delete(keys);
        }
    }

    @Test
    void aCustomerRfqIsReviewedAnonymisedCheckedAndReleased() throws Exception {
        UUID salesId = staffUser("Rhea Sales", "FACTORY_HUB_SALES");
        UUID engineerAId = staffUser("Arjun Engineer", "FACTORY_HUB_ENGINEER");
        UUID engineerBId = staffUser("Meera Engineer", "FACTORY_HUB_ENGINEER");
        RequestPostProcessor engineerA = staff(engineerAId, "FACTORY_HUB_ENGINEER", "rfq:view", "rfq:engineer",
                "rfq:assign");
        RequestPostProcessor engineerB = staff(engineerBId, "FACTORY_HUB_ENGINEER", "rfq:view", "rfq:engineer",
                "rfq:assign");
        RequestPostProcessor admin = staff(UUID.randomUUID(), "FACTORY_HUB_ADMIN", "rfq:view", "masters:manage");
        Registered client = registerCustomer("buyer" + shortId() + "@example.com", null);
        RequestPostProcessor customer = bearer(client.accessToken);

        // No RFQ before KYC and NDA/MSA (ST-08.3).
        mvc.perform(post("/api/v1/rfqs").with(customer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KYC_NOT_VERIFIED"));
        activate(client.customerId, salesId);

        // A draft is built: title, a part with its 2D drawing and 3D model (ST-14.2).
        String rfqId = id(mvc.perform(post("/api/v1/rfqs").with(customer))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("DRAFT"))
                .andExpect(jsonPath("$.editable").value(true))
                .andReturn());
        String rfq = "/api/v1/rfqs/" + rfqId;
        mvc.perform(json(post(rfq + "/actions"), Map.of("action", "submit")).with(customer))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RFQ_INCOMPLETE"));
        mvc.perform(json(put(rfq + "/details"), Map.of("title", "Gearbox housings")).with(customer))
                .andExpect(status().isOk());
        String drawing = upload(customer, "RFQ_FILE", "acme-housing-rev-a.pdf", "application/pdf", drawingPdf());
        String model = upload(customer, "RFQ_FILE", "acme-housing.step", "model/step",
                "ISO-10303-21;\nHEADER;\nFILE_NAME('acme-housing','ACME GEARS');\nENDSEC;\nEND-ISO-10303-21;\n"
                        .getBytes());
        // Material and process are chosen from configured cascading lists (FR-CO-10, D-67).
        mvc.perform(get("/api/v1/rfqs/part-selections").with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].key").value("MATERIAL"))
                .andExpect(jsonPath("$[0].levels[3]").value("Grade"))
                .andExpect(jsonPath("$[0].options[0].children[0].code").value("FERROUS"))
                .andExpect(jsonPath("$[1].key").value("PROCESS"));
        Map<String, Object> partial = new HashMap<>(part("Housing", 120, drawing, model));
        partial.put("selections", List.of(Map.of("key", "MATERIAL", "codes", List.of("METAL", "FERROUS"))));
        Map<String, Object> wrong = new HashMap<>(partial);
        wrong.put("selections", List.of(Map.of("key", "MATERIAL", "codes", List.of("METAL", "PLASTIC"))));
        mvc.perform(json(post(rfq + "/parts"), wrong).with(customer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PART_SELECTION_INVALID"));
        wrong.put("selections", List.of(Map.of("key", "PROCESS", "codes", List.of("OTHER"))));
        mvc.perform(json(post(rfq + "/parts"), wrong).with(customer))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PART_SELECTION_INVALID"));
        MvcResult added = mvc.perform(json(post(rfq + "/parts"), partial).with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parts", hasSize(1)))
                .andExpect(jsonPath("$.parts[0].label").value("P-01"))
                .andExpect(jsonPath("$.parts[0].current.selections[0].complete").value(false))
                .andExpect(jsonPath("$.missing", hasItem("P-01 Housing: Material (choose down to Material)")))
                .andExpect(jsonPath("$.missing", hasItem("P-01 Housing: Process")))
                .andReturn();
        String partId = JsonPath.read(added.getResponse().getContentAsString(), "$.parts[0].id");
        Map<String, Object> complete = new HashMap<>(part("Housing", 120, drawing, model));
        complete.put("selections", List.of(
                Map.of("key", "MATERIAL", "codes", List.of("METAL", "FERROUS", "CARBON_STEEL", "CS_EN8")),
                Map.of("key", "PROCESS", "codes", List.of("MACHINING", "MCH_TURNING")),
                Map.of("key", "SURFACE_TREATMENT", "codes", List.of("OTHER"), "otherText", "Manganese phosphate")));
        mvc.perform(json(put(rfq + "/parts/" + partId), complete).with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parts[0].current.material").value("Metal / Ferrous / Carbon steel / EN8"))
                .andExpect(jsonPath("$.parts[0].current.selections[1].summary").value("Machining / CNC turning"))
                .andExpect(jsonPath("$.parts[0].current.selections[2].summary")
                        .value("Other: Manganese phosphate"))
                .andExpect(jsonPath("$.missing", hasSize(0)));

        // Submitting takes it straight to review: Lead Number, engineer, SLA, Ref No. (ST-14.3, D-42, D-43).
        mvc.perform(json(post(rfq + "/actions"), Map.of("action", "submit")).with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.leadNumber", matchesPattern("LEAD-RFQ-\\d{6}")))
                .andExpect(jsonPath("$.engineer.id").isNotEmpty())
                .andExpect(jsonPath("$.salesOwner.id").value(salesId.toString()))
                .andExpect(jsonPath("$.reviewDueAt").isNotEmpty())
                .andExpect(jsonPath("$.revisable").value(true));
        assertThat(openTasks(UUID.fromString(rfqId), "review-rfq")).isEqualTo(1);
        mvc.perform(json(put(rfq + "/engineer"), Map.of("userId", engineerAId.toString())).with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.engineer.id").value(engineerAId.toString()));

        String anon = rfq + "/anonymisation";
        String refNo = JsonPath.read(mvc.perform(get(anon).with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.refNo", matchesPattern("EFG-REF-\\d{4}-\\d{5}")))
                .andExpect(jsonPath("$.sources", hasSize(2)))
                .andExpect(jsonPath("$.sources[0].state").value("TO_DO"))
                .andExpect(jsonPath("$.released").value(false))
                .andExpect(jsonPath("$.canRelease").value(false))
                .andReturn().getResponse().getContentAsString(), "$.refNo");

        // Customers never see the Ref No. or the anonymisation; vendors cannot reach the originals (ST-15.6).
        String customerView = mvc.perform(get(rfq).with(customer)).andExpect(status().isOk()).andReturn()
                .getResponse().getContentAsString();
        assertThat(customerView).doesNotContain(refNo).doesNotContain("vendor");
        mvc.perform(get(anon).with(customer)).andExpect(status().isForbidden());
        RequestPostProcessor vendor = companyUser(UUID.randomUUID(), UUID.randomUUID(), "VENDOR", "rfq:view");
        mvc.perform(post("/api/v1/files/" + drawing + "/download-url").with(vendor))
                .andExpect(status().isNotFound());
        // Refused by the API, or not even found: the database hides another company's RFQ (ST-28.3).
        mvc.perform(get(rfq).with(vendor)).andExpect(status().is4xxClientError());
        mvc.perform(get(anon).with(vendor)).andExpect(status().is4xxClientError());

        // Nothing is released while a file is still to do (ST-15.2).
        mvc.perform(json(post(anon + "/release"), Map.of("checklist", CHECKLIST)).with(engineerA))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RELEASE_NOT_READY"));

        // The PDF is flattened: title block replaced, an area masked, metadata gone.
        String source = anon + "/sources/";
        mvc.perform(get(source + drawing + "/pages").with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$", hasSize(1)));
        byte[] preview = mvc.perform(get(source + drawing + "/pages/1/image").with(engineerA))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsByteArray();
        assertThat(preview).startsWith(0x89, 'P', 'N', 'G');
        mvc.perform(get(source + model + "/pages").with(engineerA))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOT_FLATTENABLE"));
        mvc.perform(json(post(source + drawing + "/exclude"), Map.of("reason", "Not needed")).with(engineerA))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("DRAWING_REQUIRED"));
        mvc.perform(json(post(source + drawing + "/flatten"), Map.of("masks", List.of())).with(engineerA))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("NOTHING_MARKED"));
        // A mask on a page the drawing does not have is refused, never silently dropped.
        mvc.perform(json(post(source + drawing + "/flatten"), Map.of(
                        "masks", List.of(Map.of("page", 7, "x", 0.05, "y", 0.03, "width", 0.6, "height", 0.08))))
                        .with(engineerA))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("PAGE_NOT_FOUND"));
        MvcResult flattened = mvc.perform(json(post(source + drawing + "/flatten"), Map.of(
                        "titleBlock", Map.of("x", 0.6, "y", 0.8, "width", 0.38, "height", 0.18),
                        "masks", List.of(Map.of("page", 1, "x", 0.05, "y", 0.03, "width", 0.6, "height", 0.08))))
                        .with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources[?(@.file.id == '" + drawing + "')].state", hasItem("FLATTENED")))
                .andExpect(jsonPath("$.sources[?(@.file.id == '" + drawing + "')].masks[0].page", hasItem(1)))
                .andReturn();
        String anonymisedDrawing = only(flattened, "$.sources[?(@.file.id == '" + drawing + "')].anonymised.id");
        assertThat(only(flattened, "$.sources[?(@.file.id == '" + drawing + "')].anonymised.fileName"))
                .startsWith(refNo + "-P-01-DRG-").endsWith(".pdf");
        assertThat(pdfText(bearer(client.accessToken), drawing)).contains(SECRET);
        byte[] anonymisedPdf = download(engineerA, anonymisedDrawing);
        try (PDDocument document = Loader.loadPDF(anonymisedPdf)) {
            assertThat(new PDFTextStripper().getText(document)).doesNotContain(SECRET).doesNotContain("Acme");
            PDDocumentInformation info = document.getDocumentInformation();
            assertThat(info.getAuthor()).isNull();
            assertThat(info.getTitle()).isNull();
            assertThat(document.getNumberOfPages()).isEqualTo(1);
        }
        // Customers and vendors cannot fetch the anonymised copy here; vendors get it with their RFQ (EP-17).
        mvc.perform(post("/api/v1/files/" + anonymisedDrawing + "/download-url").with(customer))
                .andExpect(status().isNotFound());

        // The STEP model is replaced by an engineer's cleaned copy, filed under the Ref No.
        String cleaned = upload(engineerA, "ANONYMISATION_SOURCE", "housing-clean.step", "model/step",
                "ISO-10303-21;\nHEADER;\nENDSEC;\nEND-ISO-10303-21;\n".getBytes());
        mvc.perform(json(post(source + model + "/cleaned"), Map.of("fileId", cleaned)).with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources[?(@.file.id == '" + model + "')].state", hasItem("CLEANED_UPLOAD")))
                .andExpect(jsonPath("$.sources[?(@.file.id == '" + model + "')].anonymised.fileName",
                        hasItem(startsWith(refNo + "-P-01-3D-"))))
                .andExpect(jsonPath("$.missing", hasSize(0)))
                .andExpect(jsonPath("$.canRelease").value(true));

        // The checklist must be complete; the release then waits for a second engineer (ST-15.3, FR-CF-03).
        mvc.perform(json(post(anon + "/release"), Map.of("checklist", CHECKLIST.subList(0, 3))).with(engineerA))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("CHECKLIST_INCOMPLETE"))
                .andExpect(jsonPath("$.missing", hasSize(2)));
        MvcResult prepared = mvc.perform(json(post(anon + "/release"), Map.of("checklist", CHECKLIST))
                        .with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.awaitingCheck.status").value("AWAITING_CHECK"))
                .andExpect(jsonPath("$.awaitingCheck.preparedBy").value("Arjun Engineer"))
                .andExpect(jsonPath("$.released").value(false))
                .andExpect(jsonPath("$.canCheck").value(false))
                .andReturn();
        String firstRelease = JsonPath.read(prepared.getResponse().getContentAsString(), "$.awaitingCheck.id");
        assertThat(openTasks(UUID.fromString(rfqId), "check-anonymisation")).isEqualTo(1);
        assertThat(workflow.checkGate("rfq-drawings-released", UUID.fromString(rfqId)).code())
                .isEqualTo("DRAWINGS_NOT_RELEASED");
        mvc.perform(json(post(source + drawing + "/flatten"), Map.of("masks", List.of(Map.of("page", 1, "x", 0.1,
                        "y", 0.1, "width", 0.1, "height", 0.1)))).with(engineerA))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("RELEASE_AWAITING_CHECK"));

        // The preparer cannot check their own release; the second engineer returns it with a reason.
        String releases = anon + "/releases/";
        mvc.perform(json(post(releases + firstRelease + "/approve"), Map.of()).with(engineerA))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SECOND_CHECK_BY_OTHER"));
        mvc.perform(get(anon).with(engineerB)).andExpect(jsonPath("$.canCheck").value(true));
        mvc.perform(json(post(releases + firstRelease + "/reject"), Map.of()).with(engineerB))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.code").value("REASON_REQUIRED"));
        mvc.perform(json(post(releases + firstRelease + "/reject"), Map.of("note", "Logo still on sheet corner"))
                        .with(engineerB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.awaitingCheck").doesNotExist())
                .andExpect(jsonPath("$.releases[0].status").value("REJECTED"));
        assertThat(lastEmailTo(email(engineerAId)).body()).contains("Logo still on sheet corner");
        assertThat(openTasks(UUID.fromString(rfqId), "check-anonymisation")).isZero();

        // Prepared again and approved by the second engineer: the gate passes.
        String secondRelease = JsonPath.read(mvc.perform(json(post(anon + "/release"),
                        Map.of("checklist", CHECKLIST)).with(engineerA))
                .andExpect(status().isOk()).andReturn().getResponse().getContentAsString(), "$.awaitingCheck.id");
        mvc.perform(json(post(releases + secondRelease + "/approve"), Map.of("note", "Clean")).with(engineerB))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.released").value(true))
                .andExpect(jsonPath("$.releases[0].status").value("RELEASED"))
                .andExpect(jsonPath("$.releases[0].checkedBy").value("Meera Engineer"))
                .andExpect(jsonPath("$.releases[0].releaseNo").value(2))
                .andExpect(jsonPath("$.canRelease").value(false));
        assertThat(lastEmailTo(email(engineerAId)).subject()).isEqualTo("Drawings released: " + refNo);
        assertThat(workflow.checkGate("rfq-drawings-released", UUID.fromString(rfqId)).passed()).isTrue();

        // A part revision changes the file set: the release is out of date until it is redone (ST-14.4).
        String drawingB = upload(customer, "RFQ_FILE", "acme-housing-rev-b.pdf", "application/pdf", drawingPdf());
        mvc.perform(json(put(rfq + "/parts/" + partId), part("Housing", 150, drawingB, model)).with(customer))
                .andExpect(status().isConflict());
        mvc.perform(json(post(rfq + "/parts/" + partId + "/revisions"), Map.of("changeNote", "Wall thickness 6 mm",
                        "part", part("Housing", 150, drawingB, model))).with(customer))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.parts[0].current.revision").value(2))
                .andExpect(jsonPath("$.parts[0].revisions", hasSize(2)));
        assertThat(workflow.checkGate("rfq-drawings-released", UUID.fromString(rfqId)).code())
                .isEqualTo("DRAWINGS_OUTDATED");
        mvc.perform(get(anon).with(engineerA))
                .andExpect(jsonPath("$.released").value(false))
                .andExpect(jsonPath("$.releases[0].outdated").value(true))
                .andExpect(jsonPath("$.sources[?(@.file.id == '" + drawingB + "')].state", hasItem("TO_DO")))
                .andExpect(jsonPath("$.sources[?(@.file.id == '" + model + "')].state", hasItem("CLEANED_UPLOAD")));
        assertThat(lastEmailTo(email(engineerAId)).body()).contains("Wall thickness 6 mm");

        // With the second check turned off (Settings), a release goes out at once.
        mvc.perform(json(put("/api/v1/settings/anonymisation"), Map.of("secondCheckRequired", false))
                        .with(engineerA))
                .andExpect(status().isForbidden());
        try {
            mvc.perform(json(put("/api/v1/settings/anonymisation"), Map.of("secondCheckRequired", false))
                            .with(admin))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.secondCheckRequired").value(false));
            mvc.perform(json(post(source + drawingB + "/flatten"), Map.of("titleBlock", Map.of("x", 0.6, "y", 0.8,
                            "width", 0.38, "height", 0.18), "masks", List.of())).with(engineerA))
                    .andExpect(status().isOk());
            mvc.perform(json(post(anon + "/release"), Map.of("checklist", CHECKLIST)).with(engineerA))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.released").value(true))
                    .andExpect(jsonPath("$.releases[0].releaseNo").value(3))
                    .andExpect(jsonPath("$.releases[0].checkedBy").doesNotExist());
            assertThat(workflow.checkGate("rfq-drawings-released", UUID.fromString(rfqId)).passed()).isTrue();
        } finally {
            mvc.perform(json(put("/api/v1/settings/anonymisation"), Map.of("secondCheckRequired", true))
                    .with(admin)).andExpect(status().isOk());
        }

        // Changing a file after release withdraws the release: vendors never get an unchecked copy.
        mvc.perform(delete(source + drawingB).with(engineerA))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sources[?(@.file.id == '" + drawingB + "')].state", hasItem("TO_DO")))
                .andExpect(jsonPath("$.released").value(false))
                .andExpect(jsonPath("$.releases[0].status").value("WITHDRAWN"));
        assertThat(workflow.checkGate("rfq-drawings-released", UUID.fromString(rfqId)).code())
                .isEqualTo("DRAWINGS_NOT_RELEASED");

        // Every step is in the audit log.
        assertThat(count("select count(*) from audit_log.audit_entry where record_id = ? and action in"
                        + " ('DRAWING_ANONYMISED', 'DRAWINGS_RELEASE_PREPARED', 'DRAWINGS_RELEASED',"
                        + " 'DRAWINGS_RELEASE_REJECTED', 'DRAWING_ANONYMISATION_RESET', 'DRAWINGS_RELEASE_WITHDRAWN')", rfqId))
                .isGreaterThanOrEqualTo(9);
        assertThat(count("select count(*) from audit_log.audit_entry where action = 'ANONYMISATION_SETTING_CHANGED'"
                + " and record_id = 'SECOND_CHECK_REQUIRED'")).isGreaterThanOrEqualTo(2);
    }

    @Test
    void aSalesEnquiryWaitsForTheClientAndIsLinkedWhenTheyRegister() throws Exception {
        UUID salesId = staffUser("Kabir Sales", "FACTORY_HUB_SALES");
        staffUser("Isha Engineer", "FACTORY_HUB_ENGINEER");
        RequestPostProcessor sales = staff(salesId, "FACTORY_HUB_SALES", "rfq:view", "rfq:intake", "customer:view");
        String contact = "lead" + shortId() + "@example.com";

        // Sales records an enquiry by phone: a Lead Number at once, waiting for the client (ST-14.1, D-39).
        MvcResult created = mvc.perform(json(post("/api/v1/rfqs/enquiries"), Map.of(
                        "client", Map.of("companyName", "Nova Pumps", "contactName", "Ravi Nair",
                                "contactEmail", contact),
                        "details", Map.of("title", "Impeller castings", "requirements", "CI FG260, 40 pcs")))
                        .with(sales))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("LEAD_CREATED"))
                .andExpect(jsonPath("$.source").value("SALES"))
                .andExpect(jsonPath("$.leadNumber", matchesPattern("LEAD-ENQ-\\d{6}")))
                .andExpect(jsonPath("$.customer").doesNotExist())
                .andExpect(jsonPath("$.missing", hasItem(not(""))))
                .andReturn();
        String rfqId = id(created);
        String rfq = "/api/v1/rfqs/" + rfqId;
        assertThat(openTasks(UUID.fromString(rfqId), "verify-enquiry")).isEqualTo(1);
        mvc.perform(get("/api/v1/rfqs?q=nova pumps&status=LEAD_CREATED").with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(rfqId)));

        // Returned for details, with the reason sent to the client, and corrected.
        mvc.perform(json(post(rfq + "/actions"), Map.of("action", "return-details")).with(sales))
                .andExpect(status().isBadRequest());
        mvc.perform(json(post(rfq + "/actions"), Map.of("action", "return-details",
                        "reason", "Please send the drawing")).with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DETAILS_INCOMPLETE"));
        assertThat(lastEmailTo(contact).body()).contains("Please send the drawing");
        mvc.perform(json(post(rfq + "/actions"), Map.of("action", "details-corrected")).with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("LEAD_CREATED"));
        mvc.perform(json(post(rfq + "/actions"), Map.of("action", "verify-details")).with(sales))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CLIENT_NOT_REGISTERED"));

        // The client registers with the same email: the enquiry is linked to them (D-43).
        Registered client = registerCustomer(contact, "Nova Pumps");
        mvc.perform(get(rfq).with(sales))
                .andExpect(jsonPath("$.customer.id").value(client.customerId.toString()));
        mvc.perform(get("/api/v1/rfqs/mine").with(bearer(client.accessToken)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].id", hasItem(rfqId)));
        mvc.perform(json(post(rfq + "/actions"), Map.of("action", "verify-details")).with(sales))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("KYC_NOT_VERIFIED"));

        // Once the client may raise RFQs and the parts are there, the enquiry goes to engineering.
        activate(client.customerId, salesId);
        String drawing = upload(sales, "ENQUIRY_FILE", "impeller.pdf", "application/pdf", drawingPdf());
        mvc.perform(json(post(rfq + "/parts"), part("Impeller", 40, drawing, null)).with(sales))
                .andExpect(status().isOk());
        mvc.perform(json(post(rfq + "/actions"), Map.of("action", "verify-details")).with(sales))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("IN_REVIEW"))
                .andExpect(jsonPath("$.engineer.id").isNotEmpty());
        assertThat(openTasks(UUID.fromString(rfqId), "verify-enquiry")).isZero();
        assertThat(openTasks(UUID.fromString(rfqId), "review-rfq")).isEqualTo(1);
        assertThat(count("select count(*) from anon.ref_number where rfq_id = ?", UUID.fromString(rfqId)))
                .isEqualTo(1);
    }

    @Test
    void eachLeadSourceCountsInItsOwnSequence() {
        // D-44: sign-ups, Sales enquiries and portal RFQs each have their prefix and their own count.
        String enquiry = numbers.next(NumberType.LEAD_ENQUIRY);
        String rfq = numbers.next(NumberType.LEAD_RFQ);
        String signUp = numbers.next(NumberType.LEAD_SIGNUP);
        String nextEnquiry = numbers.next(NumberType.LEAD_ENQUIRY);
        assertThat(enquiry).matches("LEAD-ENQ-\\d{6}");
        assertThat(rfq).matches("LEAD-RFQ-\\d{6}");
        assertThat(signUp).matches("LEAD-SGN-\\d{6}");
        assertThat(Long.parseLong(nextEnquiry.substring(9))).isEqualTo(Long.parseLong(enquiry.substring(9)) + 1);
    }

    // ---- Helpers -----------------------------------------------------------------------------------

    record Registered(String email, String accessToken, UUID customerId) {
    }

    /** A customer signed up through the API (sign-up is tested elsewhere). */
    private Registered registerCustomer(String email, String companyName) throws Exception {
        anonymous(post("/api/v1/auth/registration-links"), Map.of("email", email, "audience", "CUSTOMER"))
                .andExpect(status().isAccepted());
        Matcher token = TOKEN.matcher(lastEmailTo(email).body());
        assertThat(token.find()).isTrue();
        MvcResult step = anonymous(post("/api/v1/auth/signup/customer"), Map.of("token", token.group(1),
                "companyName", companyName != null ? companyName : "Acme Gears " + shortId(), "contactName",
                "Priya Shah", "mobile", "9" + String.format("%09d", ThreadLocalRandom.current().nextInt(1_000_000_000)),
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

    /** KYC, NDA, MSA and activation set directly (each is tested in CustomerActivationTests). */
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
                "tolerance", "±0.02 mm", "files", files, "selections", List.of(
                        Map.of("key", "MATERIAL", "codes", List.of("METAL", "FERROUS", "CARBON_STEEL", "CS_EN8")),
                        Map.of("key", "PROCESS", "codes", List.of("MACHINING", "MCH_TURNING"))));
    }

    /** A one-page drawing carrying the client's name and the document properties a CAD export leaves. */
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
            PDDocumentInformation info = document.getDocumentInformation();
            info.setAuthor("Priya Shah, Acme Gears");
            info.setTitle("Acme housing");
            document.save(out);
            return out.toByteArray();
        }
    }

    private String pdfText(RequestPostProcessor user, String fileId) throws Exception {
        try (PDDocument document = Loader.loadPDF(download(user, fileId))) {
            return new PDFTextStripper().getText(document);
        }
    }

    private byte[] download(RequestPostProcessor user, String fileId) throws Exception {
        MvcResult link = mvc.perform(post("/api/v1/files/" + fileId + "/download-url").with(user))
                .andExpect(status().isOk()).andReturn();
        String url = JsonPath.read(link.getResponse().getContentAsString(), "$.url");
        return http.send(HttpRequest.newBuilder(URI.create(url)).GET().build(),
                HttpResponse.BodyHandlers.ofByteArray()).body();
    }

    /** Uploads a file the way the web app does and returns its file ID. */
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

    private static RequestPostProcessor companyUser(UUID userId, UUID tenantId, String audience,
            String... permissions) {
        return jwt().jwt(token -> token.subject(userId.toString()).claim("tenant", tenantId.toString())
                        .claim("aud_type", audience))
                .authorities(authorities(audience + "_SUPER_ADMIN", permissions));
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
