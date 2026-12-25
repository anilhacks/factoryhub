package com.efactory.hub.logistics.internal;

import com.efactory.hub.logistics.internal.LogisticsViews.BookingInput;
import com.efactory.hub.logistics.internal.LogisticsViews.ClearanceInput;
import com.efactory.hub.logistics.internal.LogisticsViews.ClientDispatch;
import com.efactory.hub.logistics.internal.LogisticsViews.DeliveryInput;
import com.efactory.hub.logistics.internal.LogisticsViews.DispatchRow;
import com.efactory.hub.logistics.internal.LogisticsViews.StaffDispatch;
import com.efactory.hub.logistics.internal.LogisticsViews.TrackingInput;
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
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/** Dispatch clearance, the dispatch gate, shipments and proof of delivery (EP-24, D-70). */
@Tag(name = "Dispatch")
@RestController
class LogisticsController {

    private static final String ORDER = ApiPaths.V1 + "/orders/{orderId}/dispatch";
    private static final String CLIENT = ApiPaths.V1 + "/my-orders/{orderId}/dispatch";

    private final DispatchService dispatch;

    LogisticsController(DispatchService dispatch) {
        this.dispatch = dispatch;
    }

    @Operation(operationId = "listDispatches", summary = "Orders in production, dispatched or delivered, with what "
            + "holds them (staff)")
    @GetMapping(ApiPaths.V1 + "/dispatches")
    List<DispatchRow> list() {
        return dispatch.list();
    }

    @Operation(operationId = "getOrderDispatch", summary = "The dispatch gate, clearance and shipment of an order "
            + "(staff)")
    @GetMapping(ORDER)
    StaffDispatch staffView(@PathVariable UUID orderId) {
        return dispatch.staffView(orderId);
    }

    @Operation(operationId = "bookShipment", summary = "Book the shipment once every dispatch gate passes; the order "
            + "is Dispatched (logistics:manage)")
    @PostMapping(ORDER + "/shipment")
    StaffDispatch book(@PathVariable UUID orderId, @Valid @RequestBody BookingInput input) {
        return dispatch.book(orderId, input);
    }

    @Operation(operationId = "trackShipment", summary = "Record the next step, a new ETA, docket or e-way bill "
            + "(logistics:manage)")
    @PostMapping(ORDER + "/shipment/tracking")
    StaffDispatch track(@PathVariable UUID orderId, @Valid @RequestBody TrackingInput input) {
        return dispatch.track(orderId, input);
    }

    @Operation(operationId = "deliverShipment", summary = "Record proof of delivery; the order is Delivered "
            + "(logistics:manage)")
    @PostMapping(ORDER + "/shipment/delivery")
    StaffDispatch deliver(@PathVariable UUID orderId, @Valid @RequestBody DeliveryInput input) {
        return dispatch.deliver(orderId, input);
    }

    // ---- Client -------------------------------------------------------------------------------------------

    @Operation(operationId = "getMyOrderDispatch", summary = "What holds dispatch of the own order, its clearance "
            + "and shipment (customer)")
    @GetMapping(CLIENT)
    ClientDispatch clientView(@PathVariable UUID orderId) {
        return dispatch.clientView(orderId);
    }

    @Operation(operationId = "clearMyOrderDispatch", summary = "Give dispatch clearance for the own order "
            + "(customer, dispatch:clear)")
    @PostMapping(CLIENT + "/clearance")
    ClientDispatch clear(@PathVariable UUID orderId, @Valid @RequestBody ClearanceInput input) {
        return dispatch.clear(orderId, input.note());
    }

    @Operation(operationId = "downloadMyProofOfDelivery", summary = "Download a proof of delivery file of the own "
            + "order (customer)")
    @GetMapping(value = CLIENT + "/pod/{podFileId}", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    ResponseEntity<byte[]> podDownload(@PathVariable UUID orderId, @PathVariable UUID podFileId) {
        DispatchService.Download file = dispatch.podDownload(orderId, podFileId);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("Content-Disposition", ContentDisposition.attachment()
                        .filename(file.fileName(), StandardCharsets.UTF_8).build().toString())
                .contentType(MediaType.parseMediaType(file.contentType())).body(file.bytes());
    }
}
