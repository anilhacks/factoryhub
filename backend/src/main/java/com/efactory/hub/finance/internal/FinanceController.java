package com.efactory.hub.finance.internal;

import com.efactory.hub.finance.internal.FinanceViews.ClientPayments;
import com.efactory.hub.finance.internal.FinanceViews.CostInput;
import com.efactory.hub.finance.internal.FinanceViews.FinanceReasonInput;
import com.efactory.hub.finance.internal.FinanceViews.InvoiceInput;
import com.efactory.hub.finance.internal.FinanceViews.PaidInput;
import com.efactory.hub.finance.internal.FinanceViews.PayableRow;
import com.efactory.hub.finance.internal.FinanceViews.ReceiptInput;
import com.efactory.hub.finance.internal.FinanceViews.ReceivableRow;
import com.efactory.hub.finance.internal.FinanceViews.StaffPayments;
import com.efactory.hub.finance.internal.FinanceViews.VendorPayment;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Payments, costs, margins and vendor payables (EP-23; D-68, D-69). */
@Tag(name = "Finance")
@RestController
class FinanceController {

    private static final String ORDER = ApiPaths.V1 + "/orders/{orderId}";

    private final FinanceService finance;
    private final PayableService payables;

    FinanceController(FinanceService finance, PayableService payables) {
        this.finance = finance;
        this.payables = payables;
    }

    // ---- Staff --------------------------------------------------------------------------------------------

    @Operation(operationId = "getOrderPayments", summary = "Receipts, payment status and (with finance:view) margin "
            + "of an order (staff)")
    @GetMapping(ORDER + "/payments")
    StaffPayments payments(@PathVariable UUID orderId) {
        return finance.staffView(orderId);
    }

    @Operation(operationId = "recordReceipt", summary = "Record money received from the client (finance:manage)")
    @PostMapping(ORDER + "/receipts")
    StaffPayments addReceipt(@PathVariable UUID orderId, @Valid @RequestBody ReceiptInput input) {
        return finance.addReceipt(orderId, input);
    }

    @Operation(operationId = "voidReceipt", summary = "Void a receipt entered by mistake, with a reason "
            + "(finance:manage)")
    @PostMapping(ORDER + "/receipts/{receiptId}/void")
    StaffPayments voidReceipt(@PathVariable UUID orderId, @PathVariable UUID receiptId,
            @Valid @RequestBody FinanceReasonInput input) {
        return finance.voidReceipt(orderId, receiptId, input.reason());
    }

    @Operation(operationId = "releaseOrderForDispatch", summary = "Release an order for dispatch before full "
            + "payment, with a reason (finance:manage; interim for O-05, D-68)")
    @PostMapping(ORDER + "/payment-release")
    StaffPayments release(@PathVariable UUID orderId, @Valid @RequestBody FinanceReasonInput input) {
        return finance.release(orderId, input.reason());
    }

    @Operation(operationId = "requestOrderPayment", summary = "Email the client what is outstanding (finance:manage)")
    @PostMapping(ORDER + "/payment-request")
    StaffPayments request(@PathVariable UUID orderId) {
        return finance.request(orderId);
    }

    @Operation(operationId = "addOrderCost", summary = "Add a logistics, inspection, material or other cost of an "
            + "order, for its margin (finance:manage)")
    @PostMapping(ORDER + "/costs")
    StaffPayments addCost(@PathVariable UUID orderId, @Valid @RequestBody CostInput input) {
        return finance.addCost(orderId, input);
    }

    @Operation(operationId = "removeOrderCost", summary = "Remove a cost entered by mistake (finance:manage)")
    @DeleteMapping(ORDER + "/costs/{costId}")
    StaffPayments removeCost(@PathVariable UUID orderId, @PathVariable UUID costId) {
        return finance.removeCost(orderId, costId);
    }

    @Operation(operationId = "listReceivables", summary = "Confirmed orders with received and outstanding amounts "
            + "(finance:view)")
    @GetMapping(ApiPaths.V1 + "/finance/receivables")
    List<ReceivableRow> receivables() {
        return finance.receivables();
    }

    @Operation(operationId = "listVendorPayables", summary = "Vendor POs with their invoices, inspection pass and "
            + "due dates (finance:view)")
    @GetMapping(ApiPaths.V1 + "/finance/payables")
    List<PayableRow> payables() {
        return payables.list();
    }

    @Operation(operationId = "recordVendorInvoice", summary = "Record a vendor's invoice for a PO (finance:manage)")
    @PostMapping(ApiPaths.V1 + "/finance/payables/{vendorPoId}/invoice")
    PayableRow recordInvoice(@PathVariable UUID vendorPoId, @Valid @RequestBody InvoiceInput input) {
        return payables.recordInvoice(vendorPoId, input);
    }

    @Operation(operationId = "rejectVendorInvoice", summary = "Return a vendor's invoice with a reason "
            + "(finance:manage)")
    @PostMapping(ApiPaths.V1 + "/finance/invoices/{invoiceId}/reject")
    PayableRow rejectInvoice(@PathVariable UUID invoiceId, @Valid @RequestBody FinanceReasonInput input) {
        return payables.reject(invoiceId, input.reason());
    }

    @Operation(operationId = "payVendorInvoice", summary = "Record payment of a vendor's invoice once its PO's "
            + "inspection passed (finance:manage)")
    @PostMapping(ApiPaths.V1 + "/finance/invoices/{invoiceId}/paid")
    PayableRow payInvoice(@PathVariable UUID invoiceId, @Valid @RequestBody PaidInput input) {
        return payables.paid(invoiceId, input);
    }

    // ---- Client -------------------------------------------------------------------------------------------

    @Operation(operationId = "getMyOrderPayments", summary = "What is due and received on the own order (customer)")
    @GetMapping(ApiPaths.V1 + "/my-orders/{orderId}/payments")
    ClientPayments clientPayments(@PathVariable UUID orderId) {
        return finance.clientView(orderId);
    }

    // ---- Vendor -------------------------------------------------------------------------------------------

    @Operation(operationId = "listMyVendorPayments", summary = "Invoice and payment of each of the own purchase "
            + "orders (vendor)")
    @GetMapping(ApiPaths.V1 + "/vendor-payments")
    List<VendorPayment> vendorPayments() {
        return payables.vendorList();
    }

    @Operation(operationId = "getVendorPoPayment", summary = "Invoice and payment of one of the own purchase orders "
            + "(vendor)")
    @GetMapping(ApiPaths.V1 + "/vendor-pos/{poNumber}/payment")
    VendorPayment vendorPayment(@PathVariable String poNumber) {
        return payables.vendorView(poNumber);
    }

    @Operation(operationId = "submitVendorInvoice", summary = "Submit the invoice for one of the own purchase orders "
            + "(vendor, po:respond)")
    @PostMapping(ApiPaths.V1 + "/vendor-pos/{poNumber}/invoice")
    VendorPayment submitInvoice(@PathVariable String poNumber, @Valid @RequestBody InvoiceInput input) {
        return payables.submit(poNumber, input);
    }
}
