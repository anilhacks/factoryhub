package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.AuditDecisionInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.CertificateInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.ChecklistItemInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.ChecklistScoresInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.GpsInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.LocationInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.MachineCheckInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.PhotoInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.SampleJobInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.ScheduleAuditInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditInputs.ValidationRejectInput;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.AuditDetailView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.AuditSummaryView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.ChecklistItemView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.MyVisitsView;
import com.efactory.hub.fieldaudit.internal.FieldAuditViews.VendorAuditsView;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Site visits, technical audits, CAPA and the audit checklists (EP-10, EP-11). */
@Tag(name = "Field audits")
@RestController
class FieldAuditController {

    private static final String AUDIT = ApiPaths.V1 + "/audits/{id}";
    private static final String VENDOR = ApiPaths.V1 + "/vendors/{id}";
    private static final String CHECKLIST = ApiPaths.V1 + "/settings/audit-checklists/{kind}";

    private final FieldAuditService service;
    private final ChecklistService checklists;
    private final VendorVisitsService visits;

    FieldAuditController(FieldAuditService service, ChecklistService checklists, VendorVisitsService visits) {
        this.service = service;
        this.checklists = checklists;
        this.visits = visits;
    }

    // ---- Vendor ----------------------------------------------------------------------------------

    @Operation(operationId = "getMyVendorVisits", summary = "My booked audit visits and open corrective action")
    @GetMapping(ApiPaths.V1 + "/vendors/me/visits")
    MyVisitsView myVisits() {
        return visits.mine();
    }

    // ---- Vendor validation ----------------------------------------------------------------------

    @Operation(operationId = "getVendorAudits", summary = "A vendor's audits, pre-qualification and CAPA")
    @GetMapping(VENDOR + "/audits")
    VendorAuditsView vendorAudits(@PathVariable UUID id) {
        return service.forVendor(id);
    }

    @Operation(operationId = "scheduleVendorAudit", summary = "Book the site visit or technical audit")
    @PostMapping(VENDOR + "/audits")
    AuditDetailView schedule(@PathVariable UUID id, @Valid @RequestBody ScheduleAuditInput input) {
        return service.schedule(id, input);
    }

    @Operation(operationId = "approveVendorPrequalification", summary = "Approve pre-qualification and store the report")
    @PostMapping(VENDOR + "/prequalification/approve")
    VendorAuditsView approvePrequalification(@PathVariable UUID id) {
        return service.approvePrequalification(id);
    }

    @Operation(operationId = "rejectVendorInValidation", summary = "Reject the vendor during validation")
    @PostMapping(VENDOR + "/validation/reject")
    VendorAuditsView reject(@PathVariable UUID id, @Valid @RequestBody ValidationRejectInput input) {
        return service.reject(id, input.reason());
    }

    // ---- Audits ------------------------------------------------------------------------------------

    @Operation(operationId = "listAudits", summary = "Audit calendar")
    @GetMapping(ApiPaths.V1 + "/audits")
    List<AuditSummaryView> calendar(
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate from,
            @RequestParam(required = false) @DateTimeFormat(iso = DateTimeFormat.ISO.DATE) LocalDate to,
            @RequestParam(defaultValue = "false") boolean mine) {
        return service.calendar(from, to, mine);
    }

    @Operation(operationId = "getAudit", summary = "An audit with everything recorded on it")
    @GetMapping(AUDIT)
    AuditDetailView detail(@PathVariable UUID id) {
        return service.detail(id);
    }

    @Operation(operationId = "saveAuditLocation", summary = "Record the address checks")
    @PutMapping(AUDIT + "/location")
    AuditDetailView location(@PathVariable UUID id, @Valid @RequestBody LocationInput input) {
        return service.saveLocation(id, input);
    }

    @Operation(operationId = "saveAuditGps", summary = "Record the factory's GPS position")
    @PutMapping(AUDIT + "/gps")
    AuditDetailView gps(@PathVariable UUID id, @Valid @RequestBody GpsInput input) {
        return service.saveGps(id, input);
    }

    @Operation(operationId = "addAuditPhoto", summary = "Attach a site photo")
    @PostMapping(AUDIT + "/photos")
    AuditDetailView addPhoto(@PathVariable UUID id, @Valid @RequestBody PhotoInput input) {
        return service.addPhoto(id, input);
    }

    @Operation(operationId = "removeAuditPhoto", summary = "Remove a site photo")
    @DeleteMapping(AUDIT + "/photos/{photoId}")
    AuditDetailView removePhoto(@PathVariable UUID id, @PathVariable UUID photoId) {
        return service.removePhoto(id, photoId);
    }

    @Operation(operationId = "saveAuditScores", summary = "Score checklist items 0 to 5")
    @PutMapping(AUDIT + "/scores")
    AuditDetailView scores(@PathVariable UUID id, @Valid @RequestBody ChecklistScoresInput input) {
        return service.saveScores(id, input.scores());
    }

    @Operation(operationId = "saveAuditMachineCheck", summary = "Record what was found for a declared machine")
    @PutMapping(AUDIT + "/machines/{machineId}")
    AuditDetailView machine(@PathVariable UUID id, @PathVariable UUID machineId,
            @Valid @RequestBody MachineCheckInput input) {
        return service.saveMachineCheck(id, machineId, input);
    }

    @Operation(operationId = "addAuditCertificate", summary = "Attach a certificate with its expiry")
    @PostMapping(AUDIT + "/certificates")
    AuditDetailView addCertificate(@PathVariable UUID id, @Valid @RequestBody CertificateInput input) {
        return service.addCertificate(id, input);
    }

    @Operation(operationId = "removeAuditCertificate", summary = "Remove a certificate")
    @DeleteMapping(AUDIT + "/certificates/{certificateId}")
    AuditDetailView removeCertificate(@PathVariable UUID id, @PathVariable UUID certificateId) {
        return service.removeCertificate(id, certificateId);
    }

    @Operation(operationId = "saveAuditSampleJob", summary = "Record the sample job measurements or FAI report")
    @PutMapping(AUDIT + "/sample-job")
    AuditDetailView sampleJob(@PathVariable UUID id, @Valid @RequestBody SampleJobInput input) {
        return service.saveSampleJob(id, input);
    }

    @Operation(operationId = "decideAudit", summary = "Decide the audit and move the vendor")
    @PostMapping(AUDIT + "/decision")
    AuditDetailView decide(@PathVariable UUID id, @Valid @RequestBody AuditDecisionInput input) {
        return service.decide(id, input);
    }

    // ---- Settings --------------------------------------------------------------------------------

    @Operation(operationId = "listAuditChecklist", summary = "Infrastructure or QMS checklist items")
    @GetMapping(CHECKLIST)
    List<ChecklistItemView> checklist(@PathVariable String kind) {
        return checklists.list(kind);
    }

    @Operation(operationId = "createAuditChecklistItem", summary = "Add a checklist item")
    @PostMapping(CHECKLIST)
    ChecklistItemView createItem(@PathVariable String kind, @Valid @RequestBody ChecklistItemInput input) {
        return checklists.create(kind, input);
    }

    @Operation(operationId = "updateAuditChecklistItem", summary = "Rename, reorder or retire a checklist item")
    @PutMapping(CHECKLIST + "/{entryId}")
    ChecklistItemView updateItem(@PathVariable String kind, @PathVariable UUID entryId,
            @Valid @RequestBody ChecklistItemInput input) {
        return checklists.update(kind, entryId, input);
    }
}
