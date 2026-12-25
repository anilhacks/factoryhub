package com.efactory.hub.quality.internal;

import com.efactory.hub.quality.HoldPoint;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Quality requests and responses (EP-22, D-64 to D-66). Client views never name the vendor, its site or its PO;
 * vendor views never name the client.
 */
final class QualityViews {

    private QualityViews() {
    }

    // ---- QAP ----------------------------------------------------------------------------------------------

    record HoldPointInput(@NotNull HoldPoint kind, @NotBlank @Size(max = 2000) String criteria,
            @NotNull Location location, @Size(max = 1000) String locationReason, @Size(max = 200) String tpiaName) {
    }

    record CtqInput(@NotNull HoldPoint holdPoint, @NotBlank @Size(max = 200) String name,
            @Size(max = 500) String specification, BigDecimal lowerLimit, BigDecimal upperLimit,
            @Size(max = 20) String unit, @Size(max = 200) String method) {
    }

    record QapInput(@Size(max = 4000) String notes, @NotEmpty @Size(max = 3) List<@Valid HoldPointInput> holdPoints,
            @NotEmpty @Size(max = 200) List<@Valid CtqInput> ctqs) {
    }

    @Schema(requiredProperties = {"kind", "label", "criteria", "location"})
    record HoldPointView(HoldPoint kind, String label, String criteria, Location location, String locationReason,
            String tpiaName) {
    }

    @Schema(requiredProperties = {"id", "holdPoint", "name"})
    record CtqView(UUID id, HoldPoint holdPoint, String name, String specification, BigDecimal lowerLimit,
            BigDecimal upperLimit, String unit, String method) {
    }

    @Schema(requiredProperties = {"id", "status", "revision", "holdPoints", "ctqs"})
    record QapView(UUID id, String status, int revision, String notes, Instant sentAt, Instant decidedAt,
            String clientComment, List<HoldPointView> holdPoints, List<CtqView> ctqs) {
    }

    // ---- Inspections --------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"position", "name", "conforming"})
    record CtqResultView(int position, String name, String specification, BigDecimal lowerLimit,
            BigDecimal upperLimit, String unit, BigDecimal measuredValue, boolean conforming, String note) {
    }

    @Schema(requiredProperties = {"fileId", "fileName"})
    record EvidenceView(UUID fileId, String fileName) {
    }

    /**
     * @param cleared whether this hold point is cleared on the PO by this inspection (passed, or failed and conceded)
     */
    @Schema(requiredProperties = {"id", "vendorPoId", "poNumber", "vendorName", "holdPoint", "holdPointLabel",
            "attempt", "status", "location", "measurements", "evidence"})
    record InspectionView(UUID id, UUID vendorPoId, String poNumber, String vendorName, HoldPoint holdPoint,
            String holdPointLabel, int attempt, String status, Location location, String locationReason,
            String tpiaName, LocalDate scheduledOn, UUID inspectorId, String inspectorName, Instant inspectedAt,
            String inspectedByName, String resultNote, List<CtqResultView> measurements,
            List<EvidenceView> evidence) {
    }

    /**
     * A row of the Quality inspections queue. A failed inspection whose NCR still waits for Quality's disposition
     * (or for the client's concession) carries the NCR's number and status, so it stays in the queue.
     */
    @Schema(requiredProperties = {"id", "orderId", "poNumber", "vendorName", "holdPoint", "holdPointLabel", "attempt",
            "status", "location"})
    record InspectionRow(UUID id, UUID orderId, String orderNumber, String poNumber, String vendorName,
            HoldPoint holdPoint, String holdPointLabel, int attempt, String status, Location location,
            LocalDate scheduledOn, String inspectorName, String ncrNumber, String ncrStatus) {
    }

    @Schema(requiredProperties = {"userId", "name"})
    record Inspector(UUID userId, String name) {
    }

    record ScheduleInput(@NotNull Location location, @Size(max = 1000) String locationReason,
            @Size(max = 200) String tpiaName, @NotNull LocalDate scheduledOn, @NotNull UUID inspectorId) {
    }

    /**
     * @param value      the measured value; required for a CTQ with limits
     * @param conforming the inspector's judgement; required for a CTQ without limits, ignored otherwise
     */
    record CtqResultInput(@NotNull UUID ctqParameterId, BigDecimal value, Boolean conforming,
            @Size(max = 500) String note) {
    }

    record ResultInput(@NotEmpty List<@Valid CtqResultInput> measurements, @Size(max = 2000) String note,
            @Size(max = 20) List<UUID> fileIds) {
    }

    record OpenInspectionInput(@NotNull UUID vendorPoId, @NotNull HoldPoint holdPoint) {
    }

    // ---- NCRs ---------------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"id", "ncrNumber", "vendorPoId", "poNumber", "vendorName", "holdPoint",
            "holdPointLabel", "description", "status"})
    record NcrView(UUID id, String ncrNumber, UUID vendorPoId, String poNumber, String vendorName,
            HoldPoint holdPoint, String holdPointLabel, String description, String status, String disposition,
            String dispositionReason, Instant decidedAt, String clientDecision, String clientComment,
            String outcome, Instant createdAt) {
    }

    record DispositionInput(@NotNull Ncr.Disposition disposition, @NotBlank @Size(max = 2000) String reason) {
    }

    // ---- QC documents -------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"id", "kind", "title", "fileId", "fileName", "source", "status", "createdAt"})
    record QcDocumentView(UUID id, UUID vendorPoId, String poNumber, String vendorName, String kind, String title,
            UUID fileId, String fileName, UUID clientFileId, String clientFileName, String source, String status,
            String reviewNote, Instant createdAt) {
    }

    record QcDocumentInput(@NotNull QcDocument.Kind kind, @NotBlank @Size(max = 200) String title,
            @NotNull UUID fileId, UUID vendorPoId) {
    }

    /**
     * @param clientFileId     a QC_REPORT copy without the vendor's identity, sent to the client instead
     * @param noVendorIdentity Quality confirms the file the client gets shows no vendor name, logo, address or code
     */
    record VerifyInput(UUID clientFileId, boolean noVendorIdentity) {

        @AssertTrue(message = "Confirm that the copy the client gets shows nothing of the vendor")
        boolean isConfirmed() {
            return noVendorIdentity;
        }
    }

    record ReasonInput(@NotBlank @Size(max = 2000) String reason) {
    }

    @Schema(requiredProperties = {"status", "sentAt"})
    record PackView(String status, Instant sentAt, Instant decidedAt, String clientComment) {
    }

    // ---- Staff --------------------------------------------------------------------------------------------

    /**
     * @param mayManage the caller holds quality:manage
     * @param missing   what still stops the QC pack being sent, in words (empty when it may be sent)
     * @param holdPointsCleared every hold point of the approved QAP is cleared on every vendor PO
     */
    @Schema(requiredProperties = {"orderId", "status", "inspections", "ncrs", "documents", "mayManage", "missing",
            "purchaseOrders", "holdPointsCleared"})
    record StaffQuality(UUID orderId, String orderNumber, String status, QapView qap, List<PoRef> purchaseOrders,
            List<InspectionView> inspections, List<NcrView> ncrs, List<QcDocumentView> documents, PackView pack,
            boolean mayManage, List<String> missing, boolean holdPointsCleared) {
    }

    @Schema(requiredProperties = {"vendorPoId", "poNumber", "vendorName"})
    record PoRef(UUID vendorPoId, String poNumber, String vendorName) {
    }

    // ---- Client -------------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"holdPoint", "holdPointLabel", "attempt", "status", "location", "measurements"})
    record ClientInspection(HoldPoint holdPoint, String holdPointLabel, int attempt, String status,
            Location location, String tpiaName, LocalDate scheduledOn, Instant inspectedAt, String resultNote,
            List<CtqResultView> measurements) {
    }

    @Schema(requiredProperties = {"id", "ncrNumber", "holdPointLabel", "description", "reason", "status"})
    record Concession(UUID id, String ncrNumber, String holdPointLabel, String description, String reason,
            String status, String clientDecision, String clientComment) {
    }

    @Schema(requiredProperties = {"id", "kind", "title", "fileName"})
    record ClientDocument(UUID id, String kind, String title, String fileName) {
    }

    /**
     * @param qap       null until Quality sends it; without the location reasons
     * @param mayDecide the caller holds quality:approve
     * @param holdPointsCleared every hold point of the approved QAP is cleared (inspection passed or conceded)
     */
    @Schema(requiredProperties = {"inspections", "concessions", "documents", "mayDecide", "holdPointsCleared"})
    record ClientQuality(QapView qap, List<ClientInspection> inspections, List<Concession> concessions,
            PackView pack, List<ClientDocument> documents, boolean mayDecide, boolean holdPointsCleared) {
    }

    record CommentInput(@NotBlank @Size(max = 2000) String comment) {
    }

    // ---- Vendor -------------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"holdPoint", "holdPointLabel", "attempt", "status", "location", "measurements"})
    record VendorInspection(UUID id, HoldPoint holdPoint, String holdPointLabel, int attempt, String status,
            Location location, String tpiaName, LocalDate scheduledOn, Instant inspectedAt, String resultNote,
            List<CtqResultView> measurements) {
    }

    @Schema(requiredProperties = {"ncrNumber", "holdPointLabel", "description", "status"})
    record VendorNcr(String ncrNumber, String holdPointLabel, String description, String status, String disposition,
            String dispositionReason, String outcome) {
    }

    @Schema(requiredProperties = {"id", "kind", "title", "fileName", "status", "createdAt"})
    record VendorDocument(UUID id, String kind, String title, String fileName, String status, String reviewNote,
            Instant createdAt) {
    }

    /**
     * @param qap         the approved QAP the vendor works to, or null while it is not approved
     * @param mayUpload   QC documents may be added (not while the pack is with the client or approved)
     */
    @Schema(requiredProperties = {"poNumber", "inspections", "ncrs", "documents", "mayUpload"})
    record VendorQuality(String poNumber, QapView qap, List<VendorInspection> inspections, List<VendorNcr> ncrs,
            List<VendorDocument> documents, boolean mayUpload) {
    }

    record VendorDocumentInput(@NotNull QcDocument.Kind kind, @NotBlank @Size(max = 200) String title,
            @NotNull UUID fileId) {
    }
}
