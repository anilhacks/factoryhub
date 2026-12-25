package com.efactory.hub.order.internal;

import com.efactory.hub.order.internal.OrderViews.ClientOrder;
import com.efactory.hub.order.internal.OrderViews.ClientOrderSummary;
import com.efactory.hub.order.internal.OrderViews.IssueVendorPoInput;
import com.efactory.hub.order.internal.OrderViews.OrderDetail;
import com.efactory.hub.order.internal.OrderViews.OrderNoteInput;
import com.efactory.hub.order.internal.OrderViews.OrderReasonInput;
import com.efactory.hub.order.internal.OrderViews.OrderSummary;
import com.efactory.hub.order.internal.OrderViews.PoInput;
import com.efactory.hub.order.internal.OrderViews.VendorPoDetail;
import com.efactory.hub.order.internal.OrderViews.VendorPoSummary;
import com.efactory.hub.order.internal.OrderViews.VendorPoTextInput;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Orders and vendor POs (EP-19, ST-20.1, ST-20.2), for staff, the client and the vendor. */
@Tag(name = "Orders")
@RestController
class OrderController {

    private static final String ORDER = ApiPaths.V1 + "/orders/{id}";
    private static final String MY_ORDER = ApiPaths.V1 + "/my-orders/{id}";
    private static final String VENDOR_PO = ApiPaths.V1 + "/vendor-pos/{poNumber}";

    private final OrderService orders;
    private final VendorPoService vendorPos;

    OrderController(OrderService orders, VendorPoService vendorPos) {
        this.orders = orders;
        this.vendorPos = vendorPos;
    }

    // ---- Placing an order ---------------------------------------------------------------------------------

    /** @return the new order's id; the client opens it under my-orders, staff under orders */
    @Operation(operationId = "placeOrder", summary = "Place an order with a PO against the enquiry's accepted "
            + "quotation: the client on the portal (rfq:raise), or Sales for a PO that came by email (order:confirm)")
    @PostMapping(ApiPaths.V1 + "/rfqs/{rfqId}/orders")
    @ResponseStatus(HttpStatus.CREATED)
    Map<String, UUID> place(@PathVariable UUID rfqId, @Valid @RequestBody PoInput input) {
        return Map.of("id", orders.place(rfqId, input));
    }

    // ---- Staff --------------------------------------------------------------------------------------------

    @Operation(operationId = "listOrders", summary = "Orders, newest change first, by status, search or RFQ "
            + "(staff, order:view)")
    @GetMapping(ApiPaths.V1 + "/orders")
    List<OrderSummary> list(@RequestParam(required = false) String status, @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID rfqId) {
        return orders.list(status, q, rfqId);
    }

    @Operation(operationId = "getOrder", summary = "An order with its PO check, locked lines, vendor costs and "
            + "vendor POs (staff)")
    @GetMapping(ORDER)
    OrderDetail detail(@PathVariable UUID id) {
        return orders.detail(id);
    }

    @Operation(operationId = "confirmOrder", summary = "Confirm the order: issues the Order Number, locks prices "
            + "and revisions, wins the enquiry; a note is required when the PO value is flagged (order:confirm)")
    @PostMapping(ORDER + "/confirm")
    OrderDetail confirm(@PathVariable UUID id, @Valid @RequestBody OrderNoteInput input) {
        return orders.confirm(id, input.note());
    }

    @Operation(operationId = "returnOrderPo", summary = "Return the PO to the client for correction (order:confirm)")
    @PostMapping(ORDER + "/return")
    OrderDetail returnPo(@PathVariable UUID id, @Valid @RequestBody OrderReasonInput input) {
        return orders.returnPo(id, input.reason());
    }

    @Operation(operationId = "acceptOrder", summary = "Operations accepts the order with handover notes "
            + "(order:operate)")
    @PostMapping(ORDER + "/accept")
    OrderDetail accept(@PathVariable UUID id, @Valid @RequestBody OrderNoteInput input) {
        return orders.accept(id, input.note());
    }

    @Operation(operationId = "cancelOrder", summary = "Cancel an order before vendor POs are issued (order:confirm)")
    @PostMapping(ORDER + "/cancel")
    OrderDetail cancel(@PathVariable UUID id, @Valid @RequestBody OrderReasonInput input) {
        return orders.cancel(id, input.reason());
    }

    @Operation(operationId = "issueVendorPo", summary = "Issue a PO to one chosen vendor for its parts, with the "
            + "anonymised drawings of the locked revisions (order:operate)")
    @PostMapping(ORDER + "/vendor-pos")
    OrderDetail issueVendorPo(@PathVariable UUID id, @Valid @RequestBody IssueVendorPoInput input) {
        return vendorPos.issue(id, input);
    }

    @Operation(operationId = "answerVendorPoQuery", summary = "Answer a vendor's query on its PO (order:operate)")
    @PostMapping(ORDER + "/vendor-pos/{vendorPoId}/answer")
    OrderDetail answer(@PathVariable UUID id, @PathVariable UUID vendorPoId,
            @Valid @RequestBody VendorPoTextInput input) {
        return vendorPos.answer(id, vendorPoId, input.text());
    }

    // ---- Client -------------------------------------------------------------------------------------------

    @Operation(operationId = "listMyOrders", summary = "The own company's orders (customer)")
    @GetMapping(ApiPaths.V1 + "/my-orders")
    List<ClientOrderSummary> myOrders() {
        return orders.clientList();
    }

    @Operation(operationId = "getMyOrder", summary = "One of the own company's orders, with prices and terms "
            + "(customer)")
    @GetMapping(MY_ORDER)
    ClientOrder myOrder(@PathVariable UUID id) {
        return orders.clientDetail(id);
    }

    @Operation(operationId = "resubmitMyOrderPo", summary = "Send a corrected PO after factoryHub returned it "
            + "(customer, rfq:raise)")
    @PutMapping(MY_ORDER + "/po")
    ClientOrder resubmit(@PathVariable UUID id, @Valid @RequestBody PoInput input) {
        return orders.resubmit(id, input);
    }

    // ---- Vendor -------------------------------------------------------------------------------------------

    @Operation(operationId = "listVendorPos", summary = "My company's purchase orders, by PO Number and Ref No. "
            + "(vendor, po:respond)")
    @GetMapping(ApiPaths.V1 + "/vendor-pos")
    List<VendorPoSummary> vendorList() {
        return vendorPos.vendorList();
    }

    @Operation(operationId = "getVendorPo", summary = "A purchase order with its parts and anonymised drawings "
            + "(vendor)")
    @GetMapping(VENDOR_PO)
    VendorPoDetail vendorDetail(@PathVariable String poNumber) {
        return vendorPos.vendorDetail(poNumber);
    }

    @Operation(operationId = "acknowledgeVendorPo", summary = "Acknowledge a purchase order (vendor)")
    @PostMapping(VENDOR_PO + "/acknowledge")
    VendorPoDetail acknowledge(@PathVariable String poNumber) {
        return vendorPos.acknowledge(poNumber);
    }

    @Operation(operationId = "queryVendorPo", summary = "Raise a query on a purchase order instead of "
            + "acknowledging it (vendor)")
    @PostMapping(VENDOR_PO + "/query")
    VendorPoDetail query(@PathVariable String poNumber, @Valid @RequestBody VendorPoTextInput input) {
        return vendorPos.query(poNumber, input.text());
    }

    @Operation(operationId = "downloadVendorPoFile", summary = "Download a drawing of the PO: PDFs and images are "
            + "watermarked with my Vendor ID and the time; every download is logged")
    @GetMapping(value = VENDOR_PO + "/files/{fileId}", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    ResponseEntity<byte[]> download(@PathVariable String poNumber, @PathVariable UUID fileId,
            @RequestParam(defaultValue = "false") boolean inline) {
        VendorPoService.Download file = vendorPos.download(poNumber, fileId);
        ContentDisposition disposition = (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(file.fileName(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("Content-Disposition", disposition.toString())
                .contentType(MediaType.parseMediaType(file.contentType())).body(file.bytes());
    }
}
