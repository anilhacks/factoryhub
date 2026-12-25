package com.efactory.hub.logistics.internal;

import com.efactory.hub.documents.FileInfo;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.PastOrPresent;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

/**
 * Requests and views of the dispatch API (EP-24, D-70). Client views carry no vendor, PO, partner, docket or staff
 * note (FR-CF-02).
 */
final class LogisticsViews {

    private LogisticsViews() {
    }

    // ---- Inputs -------------------------------------------------------------------------------------------

    record ClearanceInput(@Size(max = 1000) String note) {
    }

    /**
     * @param scope       FACTORY_HUB (deliver to the client's works) or CLIENT (to the Hub pick-up point)
     * @param partnerName the logistics partner, by name until O-06
     */
    record BookingInput(@NotBlank @Size(max = 20) String scope, @NotBlank @Size(max = 200) String partnerName,
            @Size(max = 60) String docketNumber, @Size(max = 30) String ewayBillNumber,
            @Size(max = 500) String deliveryAddress, @NotNull LocalDate pickupOn,
            @NotNull @Min(0) @Max(60) Integer transitDays, @Size(max = 1000) String note) {
    }

    /** A step of the shipment: the next status (or the same one, to change the ETA or details), and a note. */
    record TrackingInput(@NotBlank @Size(max = 30) String status, LocalDate eta, @Size(max = 60) String docketNumber,
            @Size(max = 30) String ewayBillNumber, @Size(max = 1000) String note) {
    }

    record PodFileInput(@NotBlank @Size(max = 20) String kind, @NotNull UUID fileId) {
    }

    record DeliveryInput(@NotBlank @Size(max = 200) String recipientName, @NotNull @PastOrPresent Instant deliveredAt,
            @Size(max = 60) String grnNumber, @Size(max = 1000) String note,
            @NotNull @Size(min = 1, max = 10) List<@Valid @NotNull PodFileInput> files) {
    }

    // ---- Views --------------------------------------------------------------------------------------------

    @Schema(requiredProperties = {"code", "label", "passed", "details"})
    record GateItem(String code, String label, boolean passed, List<String> details) {
    }

    @Schema(requiredProperties = {"clearedAt"})
    record ClearanceView(Instant clearedAt, String clearedByName, String note) {
    }

    @Schema(requiredProperties = {"status", "statusName", "eta", "occurredAt"})
    record TrackingView(String status, String statusName, LocalDate eta, String note, Instant occurredAt,
            String byName) {
    }

    @Schema(requiredProperties = {"id", "kind", "kindName", "file"})
    record PodFileView(UUID id, String kind, String kindName, FileInfo file) {
    }

    @Schema(requiredProperties = {"id", "status", "statusName", "scope", "scopeName", "partnerName",
            "deliveryAddress", "pickupOn", "transitDays", "bufferDays", "eta", "events", "podFiles",
            "nextStatuses"})
    record StaffShipment(UUID id, String status, String statusName, String scope, String scopeName,
            String partnerName, String docketNumber, String ewayBillNumber, String deliveryAddress,
            LocalDate pickupOn, int transitDays, int bufferDays, LocalDate eta, Instant deliveredAt,
            String recipientName, String grnNumber, String podNote, List<TrackingView> events,
            List<PodFileView> podFiles, List<String> nextStatuses) {
    }

    /**
     * Dispatch of an order for staff (ST-24.1 to ST-24.5).
     *
     * @param gate       the dispatch gate: inspection and QC documents, payment, client clearance
     * @param mayBook    every gate passed, no shipment yet, and the caller holds logistics:manage
     */
    @Schema(requiredProperties = {"orderId", "orderStatus", "gate", "ready", "mayBook", "mayManage",
            "bufferDays", "hubPickupPoint"})
    record StaffDispatch(UUID orderId, String orderNumber, String orderStatus, List<GateItem> gate, boolean ready,
            ClearanceView clearance, StaffShipment shipment, boolean mayBook, boolean mayManage, int bufferDays,
            String hubPickupPoint, BigDecimal outstanding) {
    }

    @Schema(requiredProperties = {"orderId", "orderNumber", "customerName", "orderStatus", "clientStatusName",
            "ready", "waitingFor"})
    record DispatchRow(UUID orderId, String orderNumber, String customerName, String orderStatus,
            String clientStatusName, boolean ready, List<String> waitingFor, String shipmentStatus,
            String shipmentStatusName, LocalDate eta, Instant deliveredAt) {
    }

    @Schema(requiredProperties = {"status", "statusName", "eta", "occurredAt"})
    record ClientShipmentEvent(String status, String statusName, LocalDate eta, Instant occurredAt) {
    }

    @Schema(requiredProperties = {"status", "statusName", "scope", "scopeName", "deliveryAddress", "eta", "events",
            "podFiles"})
    record ClientShipment(String status, String statusName, String scope, String scopeName, String deliveryAddress,
            LocalDate eta, Instant deliveredAt, String recipientName, String grnNumber, List<ClientShipmentEvent> events,
            List<PodFileView> podFiles) {
    }

    /**
     * Dispatch of the client's own order: what still holds it (in the client's words), its clearance and the
     * shipment.
     */
    @Schema(requiredProperties = {"orderId", "gate", "mayClear"})
    record ClientDispatch(UUID orderId, String orderNumber, List<GateItem> gate, ClearanceView clearance,
            boolean mayClear, ClientShipment shipment) {
    }
}
