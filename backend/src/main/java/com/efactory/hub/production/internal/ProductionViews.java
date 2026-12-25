package com.efactory.hub.production.internal;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/** Production tracking requests and responses (EP-21, D-61). */
final class ProductionViews {

    private ProductionViews() {
    }

    // ---- Settings -----------------------------------------------------------------------------------------

    /**
     * @param holdPoint the QAP hold point the stage reaches (RAW, IN_PROCESS, FINAL), or null
     */
    @Schema(requiredProperties = {"code", "name", "clientName", "position", "notifyOperations"})
    record StageSetting(String code, String name, String clientName, int position, boolean notifyOperations,
            String holdPoint, String holdPointLabel) {
    }

    // ---- Shared -------------------------------------------------------------------------------------------

    /**
     * @param late planned date passed and the stage not reached
     */
    @Schema(requiredProperties = {"code", "name", "plannedDate", "done", "current", "late"})
    record StageView(String code, String name, LocalDate plannedDate, Instant actualAt, boolean done,
            boolean current, boolean late) {
    }

    @Schema(requiredProperties = {"id", "stageCode", "stageName", "kind", "at"})
    record UpdateView(UUID id, String stageCode, String stageName, String kind, String note, UUID photoFileId,
            String photoName, Instant at, String byName) {
    }

    // ---- Vendor -------------------------------------------------------------------------------------------

    /**
     * @param nextStage   the stage the vendor may report next, or null when done or not yet acknowledged
     * @param blockedBy   why the next stage cannot be reported yet (QAP not approved, hold point not cleared)
     */
    @Schema(requiredProperties = {"poNumber", "stages", "updates", "mayUpdate"})
    record VendorProduction(String poNumber, String currentStage, String currentStageName, String nextStage,
            String nextStageName, boolean mayUpdate, String blockedBy, List<StageView> stages,
            List<UpdateView> updates) {
    }

    record StageUpdateInput(@NotBlank String stage, @Size(max = 2000) String note, UUID photoFileId) {
    }

    // ---- Staff --------------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"vendorPoId", "poNumber", "vendorName", "refNo", "acknowledged", "dueDate",
            "stages", "updates", "mayEdit"})
    record PoProduction(UUID vendorPoId, String poNumber, String vendorName, String vendorNumber, String refNo,
            boolean acknowledged, LocalDate dueDate, String currentStage, String currentStageName,
            List<StageView> stages, List<UpdateView> updates, boolean mayEdit) {
    }

    record PlanInput(@NotEmpty List<@Valid PlannedDate> dates) {
    }

    record PlannedDate(@NotBlank String stage, @NotNull LocalDate plannedDate) {
    }

    record CorrectionInput(@NotBlank String stage, @NotBlank @Size(max = 2000) String reason) {
    }

    // ---- Dashboards: the next stage of each open PO, due soon or late (ST-26.2, ST-26.5) ------------------

    @Schema(requiredProperties = {"poNumber", "refNo", "stageCode", "stageName", "plannedDate", "late"})
    record VendorStageDue(String poNumber, String refNo, String stageCode, String stageName, LocalDate plannedDate,
            boolean late) {
    }

    @Schema(requiredProperties = {"orderId", "poNumber", "vendorName", "stageName", "plannedDate", "late"})
    record StageDue(UUID orderId, String orderNumber, String poNumber, String vendorName, String stageName,
            LocalDate plannedDate, boolean late) {
    }

    // ---- Client: stages only, never who makes the parts (FR-CF-02) ------------------------------------------

    @Schema(requiredProperties = {"name", "current"})
    record TrackingStage(String name, LocalDate doneOn, boolean current) {
    }

    @Schema(requiredProperties = {"started", "stages"})
    record ClientTracking(boolean started, String currentStageName, List<TrackingStage> stages) {
    }
}
