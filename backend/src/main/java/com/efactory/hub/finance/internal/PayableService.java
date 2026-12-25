package com.efactory.hub.finance.internal;

import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.documents.Files;
import com.efactory.hub.finance.internal.FinanceViews.InvoiceInput;
import com.efactory.hub.finance.internal.FinanceViews.InvoiceView;
import com.efactory.hub.finance.internal.FinanceViews.PaidInput;
import com.efactory.hub.finance.internal.FinanceViews.PayableRow;
import com.efactory.hub.finance.internal.FinanceViews.VendorPayment;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.iam.UserDirectory.Contact;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.order.OrderFulfilment;
import com.efactory.hub.order.OrderFulfilment.VendorPoAmount;
import com.efactory.hub.quality.QualityGates;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.VendorDirectory;
import com.efactory.hub.vendor.VendorDirectory.VendorCandidate;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;

/**
 * Vendor payables (ST-23.3, FR-PS-20, D-69): the vendor's invoice on its PO, due by the PO's own payment terms
 * once the PO's inspection has passed, never tied to the client's payment. Every change is audit-logged.
 */
@Service
class PayableService {

    static final ZoneId INDIA = ZoneId.of("Asia/Kolkata");

    private final VendorPayableRepository payables;
    private final OrderFulfilment orders;
    private final QualityGates quality;
    private final VendorDirectory vendors;
    private final Files files;
    private final UserDirectory users;
    private final NotificationSender notifications;
    private final AuditTrail audit;

    PayableService(VendorPayableRepository payables, OrderFulfilment orders, QualityGates quality,
            VendorDirectory vendors, Files files, UserDirectory users, NotificationSender notifications,
            AuditTrail audit) {
        this.payables = payables;
        this.orders = orders;
        this.quality = quality;
        this.vendors = vendors;
        this.files = files;
        this.users = users;
        this.notifications = notifications;
        this.audit = audit;
    }

    // ---- Staff --------------------------------------------------------------------------------------------

    /** Every vendor PO and what is owed for it, newest first (Finance → Vendor payables). */
    @Transactional(readOnly = true)
    public List<PayableRow> list() {
        FinanceService.requireStaff(Permissions.FINANCE_VIEW);
        List<VendorPoAmount> pos = orders.openVendorPos();
        Map<UUID, List<VendorPayable>> byPo = new HashMap<>();
        payables.findByVendorPoIdIn(pos.stream().map(VendorPoAmount::id).toList()).forEach(payable ->
                byPo.computeIfAbsent(payable.getVendorPoId(), key -> new ArrayList<>()).add(payable));
        Map<UUID, Optional<VendorCandidate>> vendorCache = new HashMap<>();
        return pos.stream().map(po -> row(po, byPo.getOrDefault(po.id(), List.of()),
                vendorCache.computeIfAbsent(po.vendorId(), vendors::candidate))).toList();
    }

    /** Finance records a vendor's invoice that came by email (file optional). */
    @Transactional
    public PayableRow recordInvoice(UUID vendorPoId, InvoiceInput input) {
        FinanceService.requireStaff(Permissions.FINANCE_MANAGE);
        VendorPoAmount po = orders.vendorPo(vendorPoId).orElseThrow(PayableService::poNotFound);
        if (input.fileId() != null) {
            files.requireUsable(input.fileId(), FilePurpose.VENDOR_INVOICE, po.vendorId());
        }
        save(po, input);
        return staffRow(po);
    }

    @Transactional
    public PayableRow reject(UUID payableId, String reason) {
        FinanceService.requireStaff(Permissions.FINANCE_MANAGE);
        VendorPayable payable = payables.findById(payableId).orElseThrow(PayableService::invoiceNotFound);
        if (payable.getStatus() != VendorPayable.Status.SUBMITTED) {
            throw new BusinessException("INVOICE_NOT_OPEN", HttpStatus.CONFLICT, "Only an unpaid invoice can be "
                    + "returned");
        }
        VendorPoAmount po = orders.vendorPo(payable.getVendorPoId()).orElseThrow(PayableService::poNotFound);
        Map<String, Object> before = payable.auditView();
        payable.reject(reason.trim());
        payables.save(payable);
        audit.record("VENDOR_INVOICE_REJECTED", "vendor_payable", payable.getId(), payable.getVendorId(), before,
                payable.auditView());
        tellVendor(po.vendorId(), "Invoice returned: " + po.poNumber(), "Your invoice " + payable.getInvoiceNumber()
                + " for PO " + po.poNumber() + " was returned: " + reason.trim() + ". Submit a corrected invoice on "
                + "the purchase order in the factoryHub vendor portal.");
        return staffRow(po);
    }

    /** Records the payment; only once the PO's inspection has passed (FR-PS-20). */
    @Transactional
    public PayableRow paid(UUID payableId, PaidInput input) {
        FinanceService.requireStaff(Permissions.FINANCE_MANAGE);
        VendorPayable payable = payables.findById(payableId).orElseThrow(PayableService::invoiceNotFound);
        if (payable.getStatus() != VendorPayable.Status.SUBMITTED) {
            throw new BusinessException("INVOICE_NOT_OPEN", HttpStatus.CONFLICT, "The invoice is not open");
        }
        if (quality.inspectionPassed(payable.getVendorPoId()).isEmpty()) {
            throw new BusinessException("INSPECTION_NOT_PASSED", HttpStatus.CONFLICT,
                    "The PO's inspection has not passed yet: vendor payment follows the inspection pass");
        }
        VendorPoAmount po = orders.vendorPo(payable.getVendorPoId()).orElseThrow(PayableService::poNotFound);
        Map<String, Object> before = payable.auditView();
        payable.paid(input.paidOn(), input.reference().trim());
        payables.save(payable);
        audit.record("VENDOR_INVOICE_PAID", "vendor_payable", payable.getId(), payable.getVendorId(), before,
                payable.auditView());
        tellVendor(po.vendorId(), "Payment made: " + po.poNumber(), "We have paid your invoice "
                + payable.getInvoiceNumber() + " for PO " + po.poNumber() + " (" + FinanceService.money(
                payable.total()) + ") on " + input.paidOn() + ", reference " + input.reference().trim() + ".");
        return staffRow(po);
    }

    // ---- Vendor -------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public VendorPayment vendorView(String poNumber) {
        return vendorPayment(vendorPo(poNumber));
    }

    /** Payment of every one of the calling vendor's POs, newest first (vendor portal → Payments). */
    @Transactional(readOnly = true)
    public List<VendorPayment> vendorList() {
        UUID vendorId = Caller.requireTenant(Audience.VENDOR);
        if (!vendors.mayReceiveRfqs(vendorId)) {
            return List.of();
        }
        return orders.openVendorPos().stream().filter(po -> po.vendorId().equals(vendorId))
                .map(po -> vendorPayment(po)).toList();
    }

    private VendorPayment vendorPayment(VendorPoAmount po) {
        PayableRow row = row(po, payables.findByVendorPoIdOrderByCreatedAtDesc(po.id()), Optional.empty());
        return new VendorPayment(po.poNumber(), po.total(), po.paymentTermsDays(), po.paymentTermsNote(),
                row.invoice(), row.inspectionPassed() != null, row.dueOn(), row.state(), row.stateName(),
                row.invoice() == null && Caller.hasPermission(Permissions.PO_RESPOND), row.rejected());
    }

    @Transactional
    public VendorPayment submit(String poNumber, InvoiceInput input) {
        VendorPoAmount po = vendorPo(poNumber);
        Caller.requirePermission(Permissions.PO_RESPOND);
        if (input.fileId() == null) {
            throw new BusinessException("INVOICE_FILE_REQUIRED", HttpStatus.BAD_REQUEST, "Attach the invoice");
        }
        files.requireUsable(input.fileId(), FilePurpose.VENDOR_INVOICE, po.vendorId());
        save(po, input);
        tellFinance("Vendor invoice received: " + po.poNumber(), "Invoice " + input.invoiceNumber().trim() + " for "
                + po.poNumber() + " (" + po.orderNumber() + ") was submitted: " + FinanceService.money(
                input.taxableAmount().add(input.gstAmount())) + ". Open Finance → Vendor payables.");
        return vendorView(poNumber);
    }

    // ---- Helpers ------------------------------------------------------------------------------------------

    private void save(VendorPoAmount po, InvoiceInput input) {
        boolean open = payables.findByVendorPoIdOrderByCreatedAtDesc(po.id()).stream()
                .anyMatch(payable -> payable.getStatus() != VendorPayable.Status.REJECTED);
        if (open) {
            throw new BusinessException("INVOICE_EXISTS", HttpStatus.CONFLICT,
                    "This PO already has an invoice; a new one is accepted only after it is returned");
        }
        VendorPayable payable = payables.save(new VendorPayable(po.id(), po.orderId(), po.vendorId(),
                input.invoiceNumber().trim(), input.invoiceDate(), input.taxableAmount(), input.gstAmount(),
                input.fileId()));
        audit.record("VENDOR_INVOICE_RECORDED", "vendor_payable", payable.getId(), po.vendorId(), null,
                payable.auditView());
    }

    private PayableRow staffRow(VendorPoAmount po) {
        return row(po, payables.findByVendorPoIdOrderByCreatedAtDesc(po.id()), vendors.candidate(po.vendorId()));
    }

    private PayableRow row(VendorPoAmount po, List<VendorPayable> all, Optional<VendorCandidate> vendor) {
        VendorPayable live = all.stream().filter(payable -> payable.getStatus() != VendorPayable.Status.REJECTED)
                .findFirst().orElse(null);
        List<InvoiceView> rejected = all.stream().filter(payable -> payable.getStatus()
                == VendorPayable.Status.REJECTED).map(this::invoice).toList();
        Instant passed = quality.inspectionPassed(po.id()).orElse(null);
        LocalDate dueOn = null;
        String state;
        if (live == null) {
            state = "NO_INVOICE";
        } else if (live.getStatus() == VendorPayable.Status.PAID) {
            state = "PAID";
        } else if (passed == null) {
            state = "WAITING_INSPECTION";
        } else {
            LocalDate passedOn = LocalDate.ofInstant(passed, INDIA);
            LocalDate from = live.getInvoiceDate().isAfter(passedOn) ? live.getInvoiceDate() : passedOn;
            dueOn = from.plusDays(po.paymentTermsDays() == null ? 0 : po.paymentTermsDays());
            state = dueOn.isBefore(LocalDate.now(INDIA)) ? "OVERDUE" : "SCHEDULED";
        }
        if (live != null && live.getStatus() == VendorPayable.Status.PAID && passed != null) {
            LocalDate passedOn = LocalDate.ofInstant(passed, INDIA);
            LocalDate from = live.getInvoiceDate().isAfter(passedOn) ? live.getInvoiceDate() : passedOn;
            dueOn = from.plusDays(po.paymentTermsDays() == null ? 0 : po.paymentTermsDays());
        }
        return new PayableRow(po.id(), po.poNumber(), po.orderId(), po.orderNumber(), po.refNo(),
                vendor.map(VendorCandidate::companyName).orElse(null),
                vendor.map(VendorCandidate::vendorNumber).orElse(null), po.total(), po.paymentTermsDays(),
                po.paymentTermsNote(), live == null ? null : invoice(live), passed, dueOn, state, stateName(state),
                rejected);
    }

    private InvoiceView invoice(VendorPayable payable) {
        FileInfo file = payable.getInvoiceFileId() == null ? null : files.find(payable.getInvoiceFileId()).orElse(null);
        return new InvoiceView(payable.getId(), payable.getInvoiceNumber(), payable.getInvoiceDate(),
                payable.getTaxableAmount(), payable.getGstAmount(), payable.total(), file, payable.getStatus().name(),
                payable.getRejectedReason(), payable.getPaidOn(), payable.getPaymentReference(),
                payable.getCreatedAt());
    }

    static String stateName(String state) {
        return switch (state) {
            case "NO_INVOICE" -> "No invoice yet";
            case "WAITING_INSPECTION" -> "Waiting for inspection pass";
            case "SCHEDULED" -> "Scheduled";
            case "OVERDUE" -> "Overdue";
            case "PAID" -> "Paid";
            default -> state;
        };
    }

    /** The calling vendor's own PO; the vendor must be approved for jobs (FR-WF-02). */
    private VendorPoAmount vendorPo(String poNumber) {
        UUID vendorId = Caller.requireTenant(Audience.VENDOR);
        if (!vendors.mayReceiveRfqs(vendorId)) {
            throw new BusinessException("VENDOR_NOT_APPROVED", HttpStatus.FORBIDDEN,
                    "Purchase orders are open to active vendors only");
        }
        return orders.vendorPoOf(vendorId, poNumber).orElseThrow(PayableService::poNotFound);
    }

    private void tellVendor(UUID vendorId, String subject, String body) {
        List<String> to = users.companyEditors(vendorId).stream().map(Contact::email).filter(Objects::nonNull)
                .distinct().toList();
        AfterCommit.run(() -> to.forEach(email -> notifications.send(new EmailMessage(email, subject, body))));
    }

    private void tellFinance(String subject, String body) {
        List<String> to = users.activeStaffWithPermission(Permissions.FINANCE_MANAGE).stream().map(Contact::email)
                .filter(Objects::nonNull).distinct().toList();
        AfterCommit.run(() -> to.forEach(email -> notifications.send(new EmailMessage(email, subject, body))));
    }

    private static BusinessException poNotFound() {
        return new BusinessException("PO_NOT_FOUND", HttpStatus.NOT_FOUND, "Purchase order not found");
    }

    private static BusinessException invoiceNotFound() {
        return new BusinessException("INVOICE_NOT_FOUND", HttpStatus.NOT_FOUND, "Invoice not found");
    }
}
