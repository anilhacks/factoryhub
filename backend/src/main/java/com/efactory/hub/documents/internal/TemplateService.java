package com.efactory.hub.documents.internal;

import com.efactory.hub.documents.DocumentTemplates;
import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.GeneratedDocument;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.web.BusinessException;
import io.swagger.v3.oas.annotations.media.Schema;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Document templates (ST-03.4, D-31, D-32). Admins edit the text; each save is a new version, and a
 * template may use only the merge fields its kind offers. Generating fills the current version and
 * stores the PDF; a field without a value prints as a blank line to fill in by hand.
 */
@Service
class TemplateService implements DocumentTemplates {

    static final Pattern FIELD = Pattern.compile("\\{\\{\\s*([A-Za-z][A-Za-z0-9.]*)\\s*}}");
    private static final int MAX_BODY = 50_000;
    private static final String BLANK = "____________________";

    private final DocumentTemplateRepository templates;
    private final DocumentTemplateVersionRepository versions;
    private final FileService files;
    private final AuditTrail audit;
    private final UserDirectory directory;
    private final Map<String, String> platformFields;

    TemplateService(DocumentTemplateRepository templates, DocumentTemplateVersionRepository versions,
            FileService files, AuditTrail audit, UserDirectory directory,
            @Value("${factoryhub.company.legal-name}") String legalName,
            @Value("${factoryhub.company.address}") String address) {
        this.templates = templates;
        this.versions = versions;
        this.files = files;
        this.audit = audit;
        this.directory = directory;
        this.platformFields = Map.of("factoryhub.legalName", legalName, "factoryhub.address", address);
    }

    @Override
    @Transactional
    public GeneratedDocument generate(String templateCode, Map<String, String> fields, FilePurpose purpose,
            UUID tenantId, String fileName) {
        DocumentTemplate template = template(templateCode);
        DocumentTemplateVersion current = version(template, template.getCurrentVersion());
        Map<String, String> all = new LinkedHashMap<>(platformFields);
        all.putAll(fields);
        byte[] pdf = render(template, current, all);
        FileInfo file = files.storeGenerated(purpose, tenantId, fileName, "application/pdf", pdf);
        return new GeneratedDocument(file, template.getCode(), current.getNumber());
    }

    // ---- Settings ---------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<TemplateSummary> list() {
        requireManager();
        return templates.findAllByOrderByNameAsc().stream()
                .map(template -> new TemplateSummary(template.getCode(), template.getName(), template.getDescription(),
                        template.getCurrentVersion(), template.getUpdatedAt()))
                .toList();
    }

    @Transactional(readOnly = true)
    public TemplateDetail detail(String code, Integer versionNumber) {
        requireManager();
        DocumentTemplate template = template(code);
        DocumentTemplateVersion shown = version(template,
                versionNumber == null ? template.getCurrentVersion() : versionNumber);
        List<VersionSummary> history = versions.findByTemplateIdOrderByNumberDesc(template.getId()).stream()
                .map(version -> new VersionSummary(version.getNumber(), version.getChangeNote(), version.getCreatedAt(),
                        directory.find(version.getCreatedBy()).map(UserDirectory.Contact::displayName).orElse(null)))
                .toList();
        return new TemplateDetail(template.getCode(), template.getName(), template.getDescription(),
                template.mergeFieldList(), template.getCurrentVersion(), shown.getNumber(), shown.getBody(), history);
    }

    /** Saves the text as the next version; refused if it uses a merge field this template does not offer. */
    @Transactional
    public TemplateDetail save(String code, String body, String changeNote) {
        requireManager();
        DocumentTemplate template = template(code);
        String text = body == null ? "" : body.strip();
        if (text.isEmpty()) {
            throw new BusinessException("TEMPLATE_EMPTY", HttpStatus.BAD_REQUEST, "The template has no text");
        }
        if (text.length() > MAX_BODY) {
            throw new BusinessException("TEMPLATE_TOO_LONG", HttpStatus.BAD_REQUEST,
                    "Keep the template under " + MAX_BODY + " characters");
        }
        List<String> unknown = unknownFields(template, text);
        if (!unknown.isEmpty()) {
            throw new BusinessException("TEMPLATE_FIELD_UNKNOWN", HttpStatus.BAD_REQUEST,
                    "This template cannot use: " + String.join(", ", unknown), Map.of("missing", unknown));
        }
        int before = template.getCurrentVersion();
        int number = template.nextVersion();
        String note = changeNote == null || changeNote.isBlank() ? null : changeNote.strip();
        versions.save(new DocumentTemplateVersion(template.getId(), number, text, note, Instant.now(),
                Caller.requireUserId()));
        templates.saveAndFlush(template);
        Map<String, Object> after = new LinkedHashMap<>();
        after.put("version", number);
        after.put("changeNote", note);
        audit.record("TEMPLATE_VERSION_SAVED", "document_template", template.getId(), null,
                Map.of("version", before), after);
        return detail(code, number);
    }

    /** The given text (or the current version) rendered with sample values, for the admin to check. */
    @Transactional
    public FileInfo preview(String code, String body) {
        requireManager();
        DocumentTemplate template = template(code);
        DocumentTemplateVersion current = version(template, template.getCurrentVersion());
        String text = body == null || body.isBlank() ? current.getBody() : body;
        List<String> unknown = unknownFields(template, text);
        if (!unknown.isEmpty()) {
            throw new BusinessException("TEMPLATE_FIELD_UNKNOWN", HttpStatus.BAD_REQUEST,
                    "This template cannot use: " + String.join(", ", unknown), Map.of("missing", unknown));
        }
        Map<String, String> sample = new LinkedHashMap<>(platformFields);
        template.mergeFieldList().stream().filter(field -> !sample.containsKey(field)).forEach(field -> sample.put(field, SAMPLE.getOrDefault(field, "[" + field + "]")));
        byte[] pdf = new PdfRenderer().render(merge(text, sample),
                "factoryHub  \u00b7  " + template.getName() + "  \u00b7  PREVIEW with sample data");
        return files.storeGenerated(FilePurpose.TEMPLATE_PREVIEW, null, template.getCode() + "-preview.pdf",
                "application/pdf", pdf);
    }

    // ---- Helpers ----------------------------------------------------------------------------------------

    private byte[] render(DocumentTemplate template, DocumentTemplateVersion version, Map<String, String> fields) {
        return new PdfRenderer().render(merge(version.getBody(), fields),
                "factoryHub  \u00b7  " + template.getName() + "  \u00b7  template version " + version.getNumber());
    }

    /**
     * Fills the merge fields. A value of several lines keeps them only where its field stands alone on its line,
     * such as a quotation's priced parts; elsewhere it is joined into one line.
     */
    static String merge(String text, Map<String, String> fields) {
        Matcher matcher = FIELD.matcher(text);
        StringBuilder out = new StringBuilder();
        while (matcher.find()) {
            String value = fields.get(matcher.group(1));
            boolean ownLine = (matcher.start() == 0 || text.charAt(matcher.start() - 1) == '\n')
                    && (matcher.end() == text.length() || text.charAt(matcher.end()) == '\n'
                    || text.charAt(matcher.end()) == '\r');
            String filled = value == null || value.isBlank() ? BLANK
                    : ownLine ? value.replace("\r", "").strip() : value.replace('\n', ' ').strip();
            matcher.appendReplacement(out, Matcher.quoteReplacement(filled));
        }
        matcher.appendTail(out);
        return out.toString();
    }

    private static List<String> unknownFields(DocumentTemplate template, String text) {
        Set<String> allowed = Set.copyOf(template.mergeFieldList());
        Set<String> unknown = new LinkedHashSet<>();
        Matcher matcher = FIELD.matcher(text);
        while (matcher.find()) {
            if (!allowed.contains(matcher.group(1))) {
                unknown.add(matcher.group(1));
            }
        }
        return List.copyOf(unknown);
    }

    private DocumentTemplate template(String code) {
        return templates.findByCode(code).orElseThrow(() -> new BusinessException("TEMPLATE_NOT_FOUND",
                HttpStatus.NOT_FOUND, "No such template"));
    }

    private DocumentTemplateVersion version(DocumentTemplate template, int number) {
        return versions.findByTemplateIdAndNumber(template.getId(), number).orElseThrow(() -> new BusinessException(
                "TEMPLATE_VERSION_NOT_FOUND", HttpStatus.NOT_FOUND, "No such template version"));
    }

    private static void requireManager() {
        if (!Caller.isStaff()) {
            throw Caller.forbidden();
        }
        Caller.requirePermission(Permissions.TEMPLATE_MANAGE);
    }

    private static final Map<String, String> SAMPLE = Map.ofEntries(
            Map.entry("customer.legalName", "Sample Engineering Private Limited"),
            Map.entry("customer.companyName", "Sample Engineering"),
            Map.entry("customer.gstin", "27AAACE1234F1Z6"),
            Map.entry("customer.pan", "AAACE1234F"),
            Map.entry("customer.cin", "U29120MH2015PTC123456"),
            Map.entry("customer.registeredAddress", "Plot 12, MIDC Bhosari, Pune, Maharashtra 411026"),
            Map.entry("customer.leadNumber", "LEAD-SGN-000123"),
            Map.entry("signatory.name", "Asha Kulkarni"),
            Map.entry("signatory.email", "asha@sample.example"),
            Map.entry("agreement.date", "22 December 2026"),
            Map.entry("agreement.validityYears", "3"),
            Map.entry("quotation.number", "QTN-000123-R0"),
            Map.entry("quotation.date", "22 December 2026"),
            Map.entry("quotation.validUntil", "21 January 2027"),
            Map.entry("quotation.lines", "- P-01 Gearbox housing (your part no. SE-4471), EN8: 120 pcs at INR 1,740.60 = "
                    + "INR 2,08,872.00; GST 18%; lead time 35 days\n- P-02 Cover plate (your part no. SE-4472), "
                    + "S275: 120 pcs at INR 412.00 = INR 49,440.00; GST 18%; lead time 21 days"),
            Map.entry("quotation.partsTotal", "2,58,312.00"),
            Map.entry("quotation.logistics", "6,500.00"),
            Map.entry("quotation.subtotal", "2,64,812.00"),
            Map.entry("quotation.gst", "47,666.16"),
            Map.entry("quotation.total", "3,12,478.16"),
            Map.entry("quotation.paymentTerms", "100% against proforma invoice before dispatch"),
            Map.entry("quotation.deliveryTerms", "Ex-works; packing in wooden boxes included"),
            Map.entry("quotation.notes", "Prices assume the drawings as reviewed; changes may alter them."),
            Map.entry("customer.customerNumber", "EFG-CLT-0042"),
            Map.entry("contact.name", "Asha Kulkarni"),
            Map.entry("rfq.leadNumber", "LEAD-RFQ-000123"),
            Map.entry("rfq.title", "Gearbox housings, batch of 120"),
            Map.entry("sales.name", "Priya Deshmukh"),
            Map.entry("sales.email", "sales@factoryhub.example"));

    // ---- Views -----------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"code", "name", "currentVersion", "updatedAt"})
    record TemplateSummary(String code, String name, String description, int currentVersion, Instant updatedAt) {
    }

    @Schema(requiredProperties = {"code", "name", "mergeFields", "currentVersion", "shownVersion", "body", "versions"})
    record TemplateDetail(String code, String name, String description, List<String> mergeFields, int currentVersion,
            int shownVersion, String body, List<VersionSummary> versions) {
    }

    @Schema(requiredProperties = {"version", "createdAt"})
    record VersionSummary(int version, String changeNote, Instant createdAt, String createdByName) {
    }
}
