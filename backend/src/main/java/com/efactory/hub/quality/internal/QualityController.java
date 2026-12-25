package com.efactory.hub.quality.internal;

import com.efactory.hub.quality.internal.QualityViews.ClientQuality;
import com.efactory.hub.quality.internal.QualityViews.CommentInput;
import com.efactory.hub.quality.internal.QualityViews.DispositionInput;
import com.efactory.hub.quality.internal.QualityViews.InspectionRow;
import com.efactory.hub.quality.internal.QualityViews.Inspector;
import com.efactory.hub.quality.internal.QualityViews.OpenInspectionInput;
import com.efactory.hub.quality.internal.QualityViews.QapInput;
import com.efactory.hub.quality.internal.QualityViews.QcDocumentInput;
import com.efactory.hub.quality.internal.QualityViews.ReasonInput;
import com.efactory.hub.quality.internal.QualityViews.ResultInput;
import com.efactory.hub.quality.internal.QualityViews.ScheduleInput;
import com.efactory.hub.quality.internal.QualityViews.StaffQuality;
import com.efactory.hub.quality.internal.QualityViews.VendorDocumentInput;
import com.efactory.hub.quality.internal.QualityViews.VendorQuality;
import com.efactory.hub.quality.internal.QualityViews.VerifyInput;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/** QAP, hold-point inspections, NCRs and QC documents (EP-22, D-64 to D-66). */
@RestController
@Tag(name = "Quality")
class QualityController {

    private static final String STAFF = ApiPaths.V1 + "/orders/{orderId}/quality";
    private static final String CLIENT = ApiPaths.V1 + "/my-orders/{orderId}/quality";
    private static final String VENDOR = ApiPaths.V1 + "/vendor-pos/{poNumber}/quality";

    private final QualityService quality;
    private final InspectionService inspections;
    private final QcService qc;

    QualityController(QualityService quality, InspectionService inspections, QcService qc) {
        this.quality = quality;
        this.inspections = inspections;
        this.qc = qc;
    }

    // ---- Staff --------------------------------------------------------------------------------------------

    @Operation(operationId = "getOrderQuality", summary = "QAP, inspections, NCRs and QC documents of an order "
            + "(staff, order:view)")
    @GetMapping(STAFF)
    StaffQuality staffView(@PathVariable UUID orderId) {
        return qc.staffView(orderId);
    }

    @Operation(operationId = "saveQap", summary = "Write or change the order's QAP; a change after approval starts "
            + "a new revision (staff, quality:manage)")
    @PutMapping(STAFF + "/qap")
    StaffQuality saveQap(@PathVariable UUID orderId, @Valid @RequestBody QapInput input) {
        quality.saveQap(orderId, input);
        return qc.staffView(orderId);
    }

    @Operation(operationId = "sendQap", summary = "Send the QAP to the client for approval (staff, quality:manage)")
    @PostMapping(STAFF + "/qap/send")
    StaffQuality sendQap(@PathVariable UUID orderId) {
        quality.sendQap(orderId);
        return qc.staffView(orderId);
    }

    @Operation(operationId = "openInspection", summary = "Open an inspection for a hold point of the approved QAP "
            + "that has none on a PO (staff, quality:manage)")
    @PostMapping(STAFF + "/inspections")
    StaffQuality openInspection(@PathVariable UUID orderId, @Valid @RequestBody OpenInspectionInput input) {
        return qc.staffView(inspections.open(orderId, input));
    }

    @Operation(operationId = "addQcReport", summary = "Add factoryHub's own QC document, verified (staff, "
            + "quality:manage)")
    @PostMapping(STAFF + "/documents")
    StaffQuality addDocument(@PathVariable UUID orderId, @Valid @RequestBody QcDocumentInput input) {
        qc.addStaffDocument(orderId, input);
        return qc.staffView(orderId);
    }

    @Operation(operationId = "sendQcPack", summary = "Send the verified QC documents to the client once every hold "
            + "point is cleared (staff, quality:manage)")
    @PostMapping(STAFF + "/pack/send")
    StaffQuality sendPack(@PathVariable UUID orderId) {
        qc.sendPack(orderId);
        return qc.staffView(orderId);
    }

    @Operation(operationId = "listInspections", summary = "Inspections requested or scheduled, oldest first; all "
            + "of them with all=true (staff, order:view)")
    @GetMapping(ApiPaths.V1 + "/inspections")
    List<InspectionRow> queue(@RequestParam(defaultValue = "false") boolean all) {
        return inspections.queue(all);
    }

    @Operation(operationId = "listInspectors", summary = "Users who may inspect (staff, quality:manage)")
    @GetMapping(ApiPaths.V1 + "/inspections/inspectors")
    List<Inspector> inspectors() {
        return inspections.inspectors();
    }

    @Operation(operationId = "scheduleInspection", summary = "Set where, when and by whom; the production site "
            + "needs a reason (staff, quality:manage)")
    @PostMapping(ApiPaths.V1 + "/inspections/{id}/schedule")
    StaffQuality schedule(@PathVariable UUID id, @Valid @RequestBody ScheduleInput input) {
        return qc.staffView(inspections.schedule(id, input));
    }

    @Operation(operationId = "recordInspectionResults", summary = "Record a result per CTQ parameter; the "
            + "inspection passes or fails on them, and a failure opens an NCR (staff, quality:manage)")
    @PostMapping(ApiPaths.V1 + "/inspections/{id}/results")
    StaffQuality results(@PathVariable UUID id, @Valid @RequestBody ResultInput input) {
        return qc.staffView(inspections.recordResults(id, input));
    }

    @Operation(operationId = "disposeNcr", summary = "Decide an NCR: rework or reject (re-inspection), or use as is "
            + "(client concession) (staff, quality:manage)")
    @PostMapping(ApiPaths.V1 + "/ncrs/{id}/disposition")
    StaffQuality dispose(@PathVariable UUID id, @Valid @RequestBody DispositionInput input) {
        return qc.staffView(inspections.dispose(id, input.disposition(), input.reason()));
    }

    @Operation(operationId = "verifyQcDocument", summary = "Verify a QC document, confirming the client's copy shows "
            + "nothing of the vendor (staff, quality:manage)")
    @PostMapping(ApiPaths.V1 + "/qc-documents/{id}/verify")
    StaffQuality verify(@PathVariable UUID id, @Valid @RequestBody VerifyInput input) {
        return qc.staffView(qc.verify(id, input));
    }

    @Operation(operationId = "rejectQcDocument", summary = "Reject a QC document with a reason (staff, "
            + "quality:manage)")
    @PostMapping(ApiPaths.V1 + "/qc-documents/{id}/reject")
    StaffQuality reject(@PathVariable UUID id, @Valid @RequestBody ReasonInput input) {
        return qc.staffView(qc.reject(id, input.reason()));
    }

    // ---- Client -------------------------------------------------------------------------------------------

    @Operation(operationId = "getMyOrderQuality", summary = "The own order's QAP, inspection results, concessions "
            + "and QC documents (customer)")
    @GetMapping(CLIENT)
    ClientQuality clientView(@PathVariable UUID orderId) {
        return qc.clientView(orderId);
    }

    @Operation(operationId = "approveQap", summary = "Approve the QAP (customer, quality:approve)")
    @PostMapping(CLIENT + "/qap/approve")
    ClientQuality approveQap(@PathVariable UUID orderId) {
        quality.decideQap(orderId, true, null);
        return qc.clientView(orderId);
    }

    @Operation(operationId = "returnQap", summary = "Send the QAP back with a comment (customer, quality:approve)")
    @PostMapping(CLIENT + "/qap/return")
    ClientQuality returnQap(@PathVariable UUID orderId, @Valid @RequestBody CommentInput input) {
        quality.decideQap(orderId, false, input.comment());
        return qc.clientView(orderId);
    }

    @Operation(operationId = "acceptConcession", summary = "Accept parts as they are (customer, quality:approve)")
    @PostMapping(CLIENT + "/concessions/{ncrId}/accept")
    ClientQuality acceptConcession(@PathVariable UUID orderId, @PathVariable UUID ncrId) {
        inspections.decideConcession(orderId, ncrId, true, null);
        return qc.clientView(orderId);
    }

    @Operation(operationId = "refuseConcession", summary = "Refuse parts as they are, with a comment (customer, "
            + "quality:approve)")
    @PostMapping(CLIENT + "/concessions/{ncrId}/refuse")
    ClientQuality refuseConcession(@PathVariable UUID orderId, @PathVariable UUID ncrId,
            @Valid @RequestBody CommentInput input) {
        inspections.decideConcession(orderId, ncrId, false, input.comment());
        return qc.clientView(orderId);
    }

    @Operation(operationId = "approveQcPack", summary = "Approve the QC documents (customer, quality:approve)")
    @PostMapping(CLIENT + "/pack/approve")
    ClientQuality approvePack(@PathVariable UUID orderId) {
        qc.decidePack(orderId, true, null);
        return qc.clientView(orderId);
    }

    @Operation(operationId = "returnQcPack", summary = "Return the QC documents with a comment (customer, "
            + "quality:approve)")
    @PostMapping(CLIENT + "/pack/return")
    ClientQuality returnPack(@PathVariable UUID orderId, @Valid @RequestBody CommentInput input) {
        qc.decidePack(orderId, false, input.comment());
        return qc.clientView(orderId);
    }

    @Operation(operationId = "downloadMyQcDocument", summary = "Download a QC document of the own order (customer)")
    @GetMapping(value = CLIENT + "/documents/{documentId}", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    ResponseEntity<byte[]> clientDownload(@PathVariable UUID orderId, @PathVariable UUID documentId) {
        QcService.Download file = qc.clientDownload(orderId, documentId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("Content-Disposition", ContentDisposition.attachment()
                        .filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(file.contentType())).body(file.bytes());
    }

    // ---- Vendor -------------------------------------------------------------------------------------------

    @Operation(operationId = "getVendorPoQuality", summary = "The approved QAP, inspections, NCRs and QC documents "
            + "of one of the own purchase orders (vendor)")
    @GetMapping(VENDOR)
    VendorQuality vendorView(@PathVariable String poNumber) {
        return qc.vendorView(poNumber);
    }

    @Operation(operationId = "addVendorQcDocument", summary = "Add a QC document (MTC, inspection report, FAI) to "
            + "the own purchase order (vendor, po:respond)")
    @PostMapping(VENDOR + "/documents")
    VendorQuality addVendorDocument(@PathVariable String poNumber, @Valid @RequestBody VendorDocumentInput input) {
        return qc.addVendorDocument(poNumber, input);
    }
}
