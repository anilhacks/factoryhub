package com.efactory.hub.order.internal;

import com.efactory.hub.anonymisation.ReleasedDrawings;
import com.efactory.hub.anonymisation.ReleasedDrawings.ReleasedFile;
import com.efactory.hub.anonymisation.ReleasedDrawings.ReleasedSet;
import com.efactory.hub.documents.FileContents;
import com.efactory.hub.documents.Watermarks;
import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.iam.UserDirectory;
import com.efactory.hub.iam.UserDirectory.Contact;
import com.efactory.hub.notification.EmailMessage;
import com.efactory.hub.notification.NotificationSender;
import com.efactory.hub.order.internal.OrderViews.IssueVendorPoInput;
import com.efactory.hub.order.internal.OrderViews.VendorPoDetail;
import com.efactory.hub.order.internal.OrderViews.VendorPoDraft;
import com.efactory.hub.order.internal.OrderViews.VendorPoFileView;
import com.efactory.hub.order.internal.OrderViews.VendorPoLineView;
import com.efactory.hub.order.internal.OrderViews.VendorPoSummary;
import com.efactory.hub.order.internal.OrderViews.VendorPoView;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.rfq.RfqQuoting;
import com.efactory.hub.rfq.RfqQuoting.QuotingRfq;
import com.efactory.hub.rfq.RfqQuoting.VendorPart;
import com.efactory.hub.shared.numbering.BusinessNumbers;
import com.efactory.hub.shared.numbering.NumberType;
import com.efactory.hub.shared.persistence.AfterCommit;
import com.efactory.hub.shared.persistence.Ids;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.vendor.VendorDirectory;
import com.efactory.hub.vendor.VendorDirectory.PaymentTerms;
import com.efactory.hub.vendor.VendorDirectory.VendorCandidate;
import com.efactory.hub.vendor.VendorOnboarding;
import com.efactory.hub.workflow.RecordRef;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.context.annotation.Lazy;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Vendor POs (ST-20.2): Operations issues one PO per chosen vendor, at the vendor's quoted price and lead time,
 * with the vendor's own payment terms and only the anonymised drawings of the locked part revisions. Hard gate
 * FR-WF-02: no live job for an unapproved vendor. The vendor sees the PO by PO Number and Ref No. only, downloads
 * watermarked drawings (every download logged), and acknowledges it or raises a query (D-60).
 */
@Service
class VendorPoService {

    static final String ACK_TASK = "acknowledge-po";
    static final String QUERY_TASK = "answer-po-query";
    static final String ISSUE_TASK = "issue-vendor-pos";
    private static final DateTimeFormatter STAMP_TIME = DateTimeFormatter.ofPattern("dd MMM yyyy HH:mm");
    private static final DateTimeFormatter LONG_DATE = DateTimeFormatter.ofPattern("d MMM yyyy");

    private final SalesOrderRepository orders;
    private final OrderLineRepository lines;
    private final VendorPoRepository vendorPos;
    private final RfqQuoting quoting;
    private final ReleasedDrawings released;
    private final VendorDirectory vendors;
    private final VendorOnboarding onboarding;
    private final FileContents contents;
    private final Watermarks watermarks;
    private final BusinessNumbers numbers;
    private final WorkflowEngine workflow;
    private final UserDirectory users;
    private final AuditTrail audit;
    private final NotificationSender notifications;
    private final JdbcTemplate jdbc;
    private final OrderProperties properties;
    private final OrderService orderService;

    VendorPoService(SalesOrderRepository orders, OrderLineRepository lines, VendorPoRepository vendorPos,
            RfqQuoting quoting, ReleasedDrawings released, VendorDirectory vendors, VendorOnboarding onboarding,
            FileContents contents, Watermarks watermarks, BusinessNumbers numbers, WorkflowEngine workflow,
            UserDirectory users, AuditTrail audit, NotificationSender notifications, JdbcTemplate jdbc,
            OrderProperties properties, @Lazy OrderService orderService) {
        this.orders = orders;
        this.lines = lines;
        this.vendorPos = vendorPos;
        this.quoting = quoting;
        this.released = released;
        this.vendors = vendors;
        this.onboarding = onboarding;
        this.contents = contents;
        this.watermarks = watermarks;
        this.numbers = numbers;
        this.workflow = workflow;
        this.users = users;
        this.audit = audit;
        this.notifications = notifications;
        this.jdbc = jdbc;
        this.properties = properties;
        this.orderService = orderService;
    }

    // ---- Operations (ST-20.2) -----------------------------------------------------------------------------

    /** The vendor POs still to issue: the order lines of each chosen vendor not yet on a live PO. */
    List<VendorPoDraft> drafts(SalesOrder order, List<OrderLine> current, List<VendorPo> pos,
            Map<UUID, VendorCandidate> vendorCards) {
        Set<UUID> covered = poNumberByLine(pos).keySet();
        Map<UUID, List<OrderLine>> open = current.stream().filter(line -> !covered.contains(line.getId()))
                .collect(Collectors.groupingBy(OrderLine::getVendorId, LinkedHashMap::new, Collectors.toList()));
        LocalDate today = LocalDate.now(OrderService.INDIA);
        List<String> releaseBlockers = releaseBlockers(order.getRfqId(), current);
        List<VendorPoDraft> drafts = new ArrayList<>();
        open.forEach((vendorId, vendorLines) -> {
            VendorCandidate vendor = vendorCards.get(vendorId);
            List<String> blockers = new ArrayList<>(releaseBlockers);
            if (!vendors.mayReceiveRfqs(vendorId)) {
                blockers.add("The vendor is not approved for jobs now (status "
                        + (vendor == null ? "unknown" : vendor.statusName()) + ")");
            }
            PaymentTerms terms = vendors.paymentTerms(vendorId).orElse(null);
            int lead = vendorLines.stream().mapToInt(OrderLine::getVendorLeadTimeDays).max().orElse(1);
            drafts.add(new VendorPoDraft(vendorId, vendor == null ? null : vendor.vendorNumber(),
                    vendor == null ? "Unknown vendor" : vendor.companyName(),
                    vendorLines.stream().map(OrderLine::getPartLabel).toList(),
                    vendorLines.stream().map(OrderLine::vendorAmount).reduce(BigDecimal.ZERO, BigDecimal::add),
                    today.plusDays(lead), terms == null ? null : terms.days(), terms == null ? null : terms.note(),
                    blockers));
        });
        return drafts;
    }

    /** Why the RFQ's anonymised drawings cannot go on a PO now: none released, or not of the locked revisions. */
    private List<String> releaseBlockers(UUID rfqId, List<OrderLine> current) {
        List<String> blockers = new ArrayList<>();
        ReleasedSet set = released.latest(rfqId).orElse(null);
        if (set == null) {
            blockers.add("No anonymised drawings are released for this RFQ");
            return blockers;
        }
        if (!set.current()) {
            blockers.add("The released drawings are out of date: release them again in Anonymisation");
        }
        Map<UUID, VendorPart> parts = quoting.vendorParts(rfqId).stream()
                .collect(Collectors.toMap(VendorPart::partId, Function.identity()));
        for (OrderLine line : current) {
            VendorPart part = parts.get(line.getPartId());
            if (part == null || part.revision() != line.getPartRevision()) {
                blockers.add(line.getPartLabel() + " changed after the order (ordered revision "
                        + line.getPartRevision() + ")");
            }
        }
        return blockers;
    }

    @Transactional
    public OrderViews.OrderDetail issue(UUID orderId, IssueVendorPoInput input) {
        SalesOrder order = orderService.staffOrder(orderId);
        Caller.requirePermission(Permissions.ORDER_OPERATE);
        if (order.getStatus() != SalesOrder.Status.ACCEPTED_BY_OPERATIONS) {
            throw new BusinessException("ORDER_NOT_ACCEPTED", HttpStatus.CONFLICT,
                    "Vendor POs are issued once Operations has accepted the order");
        }
        UUID vendorId = input.vendorId();
        if (!vendors.mayReceiveRfqs(vendorId)) {
            throw new BusinessException("VENDOR_NOT_APPROVED", HttpStatus.CONFLICT,
                    "No live job for a vendor that is not approved (FR-WF-02)");
        }
        List<OrderLine> current = lines.findByOrderIdOrderByPosition(orderId);
        Set<UUID> covered = poNumberByLine(vendorPos.findByOrderIdOrderByIssuedAt(orderId)).keySet();
        List<OrderLine> vendorLines = current.stream().filter(line -> line.getVendorId().equals(vendorId))
                .filter(line -> !covered.contains(line.getId())).toList();
        if (vendorLines.isEmpty()) {
            throw new BusinessException("NOTHING_TO_ORDER", HttpStatus.CONFLICT,
                    "This vendor has no parts on the order that are not on a PO already");
        }
        List<String> blockers = releaseBlockers(order.getRfqId(), current);
        if (!blockers.isEmpty()) {
            throw new BusinessException("RELEASE_NOT_CURRENT", HttpStatus.CONFLICT, blockers.getFirst(),
                    Map.of("missing", blockers));
        }
        LocalDate today = LocalDate.now(OrderService.INDIA);
        if (!input.dueDate().isAfter(today)) {
            throw new BusinessException("DUE_DATE_TOO_EARLY", HttpStatus.BAD_REQUEST, "The due date must be after today");
        }
        ReleasedSet set = released.latest(order.getRfqId()).orElseThrow();
        Map<UUID, VendorPart> parts = quoting.vendorParts(order.getRfqId()).stream()
                .collect(Collectors.toMap(VendorPart::partId, Function.identity()));
        Set<UUID> sources = vendorLines.stream().flatMap(line -> parts.get(line.getPartId()).fileIds().stream())
                .collect(Collectors.toSet());
        List<ReleasedFile> drawings = set.files().stream().filter(file -> sources.contains(file.sourceFileId()))
                .toList();
        PaymentTerms terms = vendors.paymentTerms(vendorId).orElse(null);
        BigDecimal total = vendorLines.stream().map(OrderLine::vendorAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        Instant now = Instant.now();
        VendorPo po = new VendorPo(numbers.next(NumberType.VENDOR_PO), orderId, vendorId, set.refNo(),
                set.releaseNo(), input.dueDate(), terms == null ? null : terms.days(),
                terms == null ? null : terms.note(), OrderService.clean(input.instructions()), total, now,
                Caller.requireUserId());
        vendorPos.saveAndFlush(po);
        for (OrderLine line : vendorLines) {
            VendorPart part = parts.get(line.getPartId());
            jdbc.update("""
                            insert into orders.vendor_po_line (id, vendor_po_id, order_line_id, part_label, part_revision,
                              description, material, quantity, unit_price, lead_time_days)
                            values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?)""",
                    Ids.newId(), po.getId(), line.getId(), line.getPartLabel(), line.getPartRevision(),
                    part.description() == null ? line.getPartLabel() : part.description(), part.material(),
                    line.getQuantity(), line.getVendorUnitCost(), line.getVendorLeadTimeDays());
        }
        for (ReleasedFile drawing : drawings) {
            jdbc.update("""
                            insert into orders.vendor_po_file (vendor_po_id, file_id, file_name, content_type)
                            values (?, ?, ?, ?)""",
                    po.getId(), drawing.file().id(), drawing.file().fileName(), drawing.file().contentType());
        }
        Map<String, Object> after = po.auditView();
        after.put("parts", vendorLines.stream().map(OrderLine::getPartLabel).toList());
        after.put("files", drawings.stream().map(drawing -> drawing.file().id()).toList());
        audit.record("VENDOR_PO_ISSUED", "order", orderId, order.getCustomerId(), null, after);
        VendorCandidate vendor = vendors.candidate(vendorId).orElse(null);
        workflow.openTask(OrderService.WORKFLOW, poRef(po, vendor), ACK_TASK, "Vendor to acknowledge PO "
                        + po.getPoNumber(), Permissions.VENDOR_MANAGE, properties.acknowledgeWithin(),
                List.of("FACTORY_HUB_ADMIN"));
        onboarding.tellVendor(vendorId, "Purchase order " + po.getPoNumber() + " for RFQ " + po.getRefNo(),
                "factoryHub has issued purchase order " + po.getPoNumber() + " for RFQ " + po.getRefNo() + ": "
                        + vendorLines.size() + " part" + (vendorLines.size() == 1 ? "" : "s") + ", INR "
                        + OrderService.money(total) + " excluding GST, due " + LONG_DATE.format(po.getDueDate())
                        + ".\n\nSign in to factoryHub and open Purchase orders to download the drawings and "
                        + "acknowledge the PO, or raise a query.");
        if (current.stream().allMatch(line -> covered.contains(line.getId()) || vendorLines.contains(line))) {
            QuotingRfq rfq = quoting.rfq(order.getRfqId());
            String next = workflow.performAsSystem(OrderService.WORKFLOW, "vendor-pos-issued",
                    OrderService.ref(order, rfq), order.getStatus().name(), "Every part is on a vendor PO");
            Map<String, Object> before = order.auditView();
            order.moveTo(SalesOrder.Status.valueOf(next));
            orders.save(order);
            audit.record("ORDER_VENDOR_POS_ISSUED", "order", orderId, order.getCustomerId(), before,
                    order.auditView());
            workflow.closeTasks(orderId, ISSUE_TASK, "Vendor POs issued");
        }
        return orderService.detail(orderId);
    }

    /** Operations answers a vendor's query; the PO waits for the vendor's acknowledgement again. */
    @Transactional
    public OrderViews.OrderDetail answer(UUID orderId, UUID vendorPoId, String text) {
        orderService.staffOrder(orderId);
        Caller.requirePermission(Permissions.ORDER_OPERATE);
        VendorPo po = vendorPos.findById(vendorPoId).filter(candidate -> candidate.getOrderId().equals(orderId))
                .orElseThrow(VendorPoService::poNotFound);
        if (po.getStatus() != VendorPo.Status.QUERY_RAISED) {
            throw new BusinessException("NO_OPEN_QUERY", HttpStatus.CONFLICT, "The vendor has no open query on this PO");
        }
        Map<String, Object> before = po.auditView();
        po.answer(text.trim(), Instant.now(), Caller.requireUserId());
        vendorPos.save(po);
        audit.record("VENDOR_PO_QUERY_ANSWERED", "vendor_po", po.getId(), po.getVendorId(), before, po.auditView());
        workflow.closeTasks(po.getId(), QUERY_TASK, "Answered");
        workflow.openTask(OrderService.WORKFLOW, poRef(po, vendors.candidate(po.getVendorId()).orElse(null)),
                ACK_TASK, "Vendor to acknowledge PO " + po.getPoNumber(), Permissions.VENDOR_MANAGE,
                properties.acknowledgeWithin(), List.of("FACTORY_HUB_ADMIN"));
        onboarding.tellVendor(po.getVendorId(), "Answer on purchase order " + po.getPoNumber(),
                "factoryHub answered your query on purchase order " + po.getPoNumber() + " (RFQ " + po.getRefNo()
                        + "):\n\n" + po.getAnswerText() + "\n\nPlease acknowledge the PO on the portal.");
        return orderService.detail(orderId);
    }

    VendorPoView view(VendorPo po, VendorCandidate vendor) {
        VendorCandidate card = vendor != null ? vendor : vendors.candidate(po.getVendorId()).orElse(null);
        return new VendorPoView(po.getId(), po.getPoNumber(), po.getVendorId(),
                card == null ? null : card.vendorNumber(), card == null ? "Unknown vendor" : card.companyName(),
                po.getRefNo(), po.getReleaseNo(), po.getStatus().name(), statusName(po.getStatus()), po.getDueDate(),
                po.getPaymentTermsDays(), po.getPaymentTermsNote(), po.getInstructions(), po.getTotal(),
                po.getIssuedAt(), users.find(po.getIssuedBy()).map(Contact::displayName).orElse(null),
                po.getAcknowledgedAt(), po.getQueryText(), po.getQueryAt(), po.getAnswerText(), po.getAnsweredAt(),
                poLines(po.getId()), poFiles(po.getId()),
                po.getStatus() == VendorPo.Status.QUERY_RAISED && Caller.hasPermission(Permissions.ORDER_OPERATE));
    }

    /** The PO Number each order line is on, for live (not cancelled) POs. */
    Map<UUID, String> poNumberByLine(List<VendorPo> pos) {
        Map<UUID, String> numberById = pos.stream().filter(po -> po.getStatus() != VendorPo.Status.CANCELLED)
                .collect(Collectors.toMap(VendorPo::getId, VendorPo::getPoNumber));
        Map<UUID, String> byLine = new HashMap<>();
        if (numberById.isEmpty()) {
            return byLine;
        }
        jdbc.query("select vendor_po_id, order_line_id from orders.vendor_po_line where vendor_po_id = any(?)",
                row -> {
                    String number = numberById.get(row.getObject(1, UUID.class));
                    if (number != null) {
                        byLine.put(row.getObject(2, UUID.class), number);
                    }
                }, (Object) numberById.keySet().toArray(UUID[]::new));
        return byLine;
    }

    // ---- Vendor side (ST-20.2) ----------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public List<VendorPoSummary> vendorList() {
        UUID vendorId = requireVendor();
        return vendorPos.findByVendorIdOrderByIssuedAtDesc(vendorId).stream()
                .map(po -> new VendorPoSummary(po.getPoNumber(), po.getRefNo(), po.getStatus().name(),
                        statusName(po.getStatus()), po.getDueDate(), po.getTotal(), po.getIssuedAt(),
                        poLines(po.getId()).size()))
                .toList();
    }

    @Transactional(readOnly = true)
    public VendorPoDetail vendorDetail(String poNumber) {
        return vendorView(vendorPo(requireVendor(), poNumber));
    }

    @Transactional
    public VendorPoDetail acknowledge(String poNumber) {
        UUID vendorId = requireVendor();
        VendorPo po = vendorPo(vendorId, poNumber);
        requireIssued(po);
        Map<String, Object> before = po.auditView();
        po.acknowledge(Instant.now(), Caller.requireUserId());
        vendorPos.save(po);
        audit.record("VENDOR_PO_ACKNOWLEDGED", "vendor_po", po.getId(), vendorId, before, po.auditView());
        workflow.closeTasks(po.getId(), ACK_TASK, "Acknowledged");
        tellOperations(po, "Vendor PO " + po.getPoNumber() + " acknowledged", vendorName(vendorId)
                + " acknowledged purchase order " + po.getPoNumber() + " (RFQ " + po.getRefNo() + "), due "
                + LONG_DATE.format(po.getDueDate()) + ".");
        return vendorView(po);
    }

    @Transactional
    public VendorPoDetail query(String poNumber, String text) {
        UUID vendorId = requireVendor();
        VendorPo po = vendorPo(vendorId, poNumber);
        requireIssued(po);
        Map<String, Object> before = po.auditView();
        po.query(text.trim(), Instant.now(), Caller.requireUserId());
        vendorPos.save(po);
        audit.record("VENDOR_PO_QUERY_RAISED", "vendor_po", po.getId(), vendorId, before, po.auditView());
        workflow.closeTasks(po.getId(), ACK_TASK, "Vendor raised a query");
        workflow.openTask(OrderService.WORKFLOW, poRef(po, vendors.candidate(vendorId).orElse(null)), QUERY_TASK,
                "Answer the vendor's query on PO " + po.getPoNumber(), Permissions.ORDER_OPERATE, Duration.ofDays(1),
                List.of("FACTORY_HUB_ADMIN"));
        tellOperations(po, "Query on vendor PO " + po.getPoNumber(), vendorName(vendorId) + " raised a query on "
                + "purchase order " + po.getPoNumber() + " (RFQ " + po.getRefNo() + "):\n\n" + po.getQueryText()
                + "\n\nAnswer it on the order in the back office.");
        return vendorView(po);
    }

    /** A drawing on the vendor's PO, watermarked with the Vendor ID and the time when it is a PDF or image. */
    @Transactional
    public Download download(String poNumber, UUID fileId) {
        UUID vendorId = requireVendor();
        VendorPo po = vendorPo(vendorId, poNumber);
        if (po.getStatus() == VendorPo.Status.CANCELLED) {
            throw new BusinessException("PO_CANCELLED", HttpStatus.CONFLICT, "This purchase order was cancelled");
        }
        VendorPoFileView file = poFiles(po.getId()).stream().filter(candidate -> candidate.fileId().equals(fileId))
                .findFirst().orElseThrow(() -> new BusinessException("FILE_NOT_FOUND", HttpStatus.NOT_FOUND,
                        "No such drawing on this purchase order"));
        byte[] bytes = contents.read(fileId);
        boolean stamp = Watermarks.STAMPABLE.contains(file.contentType());
        if (stamp) {
            String number = vendors.candidate(vendorId).map(VendorCandidate::vendorNumber).orElse(null);
            bytes = watermarks.stamp(bytes, file.contentType(), (number == null ? "Vendor " + vendorId : number)
                    + " - " + STAMP_TIME.format(Instant.now().atZone(OrderService.INDIA)) + " IST");
        }
        audit.record("VENDOR_PO_FILE_DOWNLOADED", "vendor_po", po.getId(), vendorId, null,
                OrderService.mapOf("fileId", fileId, "watermarked", stamp));
        return new Download(file.fileName(), file.contentType(), bytes);
    }

    record Download(String fileName, String contentType, byte[] bytes) {
    }

    private VendorPoDetail vendorView(VendorPo po) {
        boolean mayRespond = po.getStatus() == VendorPo.Status.ISSUED && Caller.hasPermission(Permissions.PO_RESPOND);
        return new VendorPoDetail(po.getPoNumber(), po.getRefNo(), po.getStatus().name(), statusName(po.getStatus()),
                po.getDueDate(), po.getPaymentTermsDays(), po.getPaymentTermsNote(), po.getInstructions(),
                po.getTotal(), po.getIssuedAt(), po.getAcknowledgedAt(), po.getQueryText(), po.getQueryAt(),
                po.getAnswerText(), po.getAnsweredAt(), mayRespond, poLines(po.getId()), poFiles(po.getId()));
    }

    // ---- Helpers ------------------------------------------------------------------------------------------

    private List<VendorPoLineView> poLines(UUID poId) {
        return jdbc.query("""
                        select part_label, part_revision, description, material, quantity, unit_price, lead_time_days
                        from orders.vendor_po_line where vendor_po_id = ? order by part_label""",
                (row, index) -> {
                    BigDecimal price = row.getBigDecimal(6);
                    int quantity = row.getInt(5);
                    return new VendorPoLineView(row.getString(1), row.getInt(2), row.getString(3), row.getString(4),
                            quantity, price, price.multiply(BigDecimal.valueOf(quantity))
                            .setScale(2, RoundingMode.HALF_UP), row.getInt(7));
                }, poId);
    }

    private List<VendorPoFileView> poFiles(UUID poId) {
        return jdbc.query("""
                        select file_id, file_name, content_type from orders.vendor_po_file where vendor_po_id = ?
                        order by file_name""",
                (row, index) -> new VendorPoFileView(row.getObject(1, UUID.class), row.getString(2),
                        row.getString(3)), poId);
    }

    static String statusName(VendorPo.Status status) {
        return switch (status) {
            case ISSUED -> "Issued: waiting for the vendor";
            case ACKNOWLEDGED -> "Acknowledged";
            case QUERY_RAISED -> "Query raised";
            case CANCELLED -> "Cancelled";
        };
    }

    /** The caller's vendor, which must hold po:respond and be approved for jobs (FR-WF-02). */
    private UUID requireVendor() {
        UUID vendorId = Caller.requireTenant(Audience.VENDOR);
        Caller.requirePermission(Permissions.PO_RESPOND);
        if (!vendors.mayReceiveRfqs(vendorId)) {
            throw new BusinessException("VENDOR_NOT_APPROVED", HttpStatus.FORBIDDEN,
                    "Purchase orders are open to active vendors only");
        }
        return vendorId;
    }

    private VendorPo vendorPo(UUID vendorId, String poNumber) {
        return vendorPos.findByPoNumberAndVendorId(poNumber, vendorId).orElseThrow(VendorPoService::poNotFound);
    }

    private static void requireIssued(VendorPo po) {
        if (po.getStatus() != VendorPo.Status.ISSUED) {
            throw new BusinessException("PO_NOT_OPEN", HttpStatus.CONFLICT,
                    "This purchase order is not waiting for your answer");
        }
    }

    private static BusinessException poNotFound() {
        return new BusinessException("PO_NOT_FOUND", HttpStatus.NOT_FOUND, "Purchase order not found");
    }

    private RecordRef poRef(VendorPo po, VendorCandidate vendor) {
        return new RecordRef(po.getId(), po.getVendorId(), po.getPoNumber() + " · "
                + (vendor == null ? "vendor" : vendor.companyName()), "/backoffice/orders/" + po.getOrderId());
    }

    private String vendorName(UUID vendorId) {
        return vendors.candidate(vendorId).map(vendor -> vendor.companyName() + " (" + vendor.vendorNumber() + ")")
                .orElse("A vendor");
    }

    private void tellOperations(VendorPo po, String subject, String body) {
        Set<String> to = new LinkedHashSet<>();
        users.activeStaffWithPermission(Permissions.ORDER_OPERATE).forEach(contact -> to.add(contact.email()));
        to.remove(null);
        to.forEach(address -> AfterCommit.run(() -> notifications.send(new EmailMessage(address, subject, body))));
    }
}
