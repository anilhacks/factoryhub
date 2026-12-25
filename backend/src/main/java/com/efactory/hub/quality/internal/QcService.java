package com.efactory.hub.quality.internal;

import com.efactory.hub.documents.FileContents;
import com.efactory.hub.documents.FileInfo;
import com.efactory.hub.documents.FilePurpose;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.order.VendorPurchaseOrders.OrderInfo;
import com.efactory.hub.order.VendorPurchaseOrders.PurchaseOrder;
import com.efactory.hub.quality.internal.QualityViews.ClientDocument;
import com.efactory.hub.quality.internal.QualityViews.ClientInspection;
import com.efactory.hub.quality.internal.QualityViews.ClientQuality;
import com.efactory.hub.quality.internal.QualityViews.Concession;
import com.efactory.hub.quality.internal.QualityViews.EvidenceView;
import com.efactory.hub.quality.internal.QualityViews.InspectionView;
import com.efactory.hub.quality.internal.QualityViews.CtqResultView;
import com.efactory.hub.quality.internal.QualityViews.NcrView;
import com.efactory.hub.quality.internal.QualityViews.PackView;
import com.efactory.hub.quality.internal.QualityViews.PoRef;
import com.efactory.hub.quality.internal.QualityViews.QcDocumentInput;
import com.efactory.hub.quality.internal.QualityViews.QcDocumentView;
import com.efactory.hub.quality.internal.QualityViews.StaffQuality;
import com.efactory.hub.quality.internal.QualityViews.VendorDocument;
import com.efactory.hub.quality.internal.QualityViews.VendorDocumentInput;
import com.efactory.hub.quality.internal.QualityViews.VendorInspection;
import com.efactory.hub.quality.internal.QualityViews.VendorNcr;
import com.efactory.hub.quality.internal.QualityViews.VendorQuality;
import com.efactory.hub.quality.internal.QualityViews.VerifyInput;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * QC documents and the QC pack (ST-22.6, D-66), and the quality views of an order for staff, the client and the
 * vendor. Vendors add their QC documents to their PO; Quality verifies each (confirming the copy the client gets
 * shows nothing of the vendor, or putting a cleaned copy in its place), adds its own, and sends the pack once every
 * hold point is cleared; the client approves it ("QC docs approved") or returns it with a comment.
 */
@Service
class QcService {

    private final QualityService quality;
    private final QcDocumentRepository documents;
    private final QcPackRepository packs;
    private final InspectionRepository inspections;
    private final InspectionMeasurementRepository measurements;
    private final InspectionFileRepository evidence;
    private final NcrRepository ncrs;
    private final FileContents contents;
    private final AuditTrail audit;

    QcService(QualityService quality, QcDocumentRepository documents, QcPackRepository packs,
            InspectionRepository inspections, InspectionMeasurementRepository measurements,
            InspectionFileRepository evidence, NcrRepository ncrs, FileContents contents, AuditTrail audit) {
        this.quality = quality;
        this.documents = documents;
        this.packs = packs;
        this.inspections = inspections;
        this.measurements = measurements;
        this.evidence = evidence;
        this.ncrs = ncrs;
        this.contents = contents;
        this.audit = audit;
    }

    // ---- Documents ----------------------------------------------------------------------------------------

    /** A vendor adds a QC document to its PO (ST-22.6). */
    @Transactional
    public VendorQuality addVendorDocument(String poNumber, VendorDocumentInput input) {
        PurchaseOrder po = quality.vendorPo(poNumber);
        requireOpenForDocuments(po.orderId());
        if (po.cancelled()) {
            throw new BusinessException("PO_NOT_OPEN", HttpStatus.CONFLICT, "This purchase order is cancelled");
        }
        quality.requireFile(input.fileId(), FilePurpose.QC_DOCUMENT, po.vendorId());
        QcDocument document = documents.save(new QcDocument(po.orderId(), po.id(), input.kind(), input.title().trim(),
                input.fileId(), QcDocument.Source.VENDOR));
        audit.record("QC_DOCUMENT_ADDED", "qc_document", document.getId(), po.vendorId(), null, document.auditView());
        quality.tellQuality("QC document on " + po.poNumber() + ": " + document.getTitle(),
                quality.vendorName(po.vendorId()) + " added a QC document to purchase order " + po.poNumber()
                        + ": " + document.getTitle() + ".\n\nVerify it in the order's Quality section.");
        return vendorView(poNumber);
    }

    /** Quality adds factoryHub's own QC document (QC_REPORT), for the order or one of its POs. */
    @Transactional
    public void addStaffDocument(UUID orderId, QcDocumentInput input) {
        QualityService.requireStaff(Permissions.QUALITY_MANAGE);
        OrderInfo order = quality.openOrder(orderId);
        requireOpenForDocuments(order.id());
        if (input.vendorPoId() != null && quality.po(input.vendorPoId())
                .filter(po -> po.orderId().equals(order.id())).isEmpty()) {
            throw QualityService.invalid("PO_NOT_OF_ORDER", "The purchase order is not one of this order's");
        }
        quality.requireFile(input.fileId(), FilePurpose.QC_REPORT, null);
        QcDocument document = new QcDocument(order.id(), input.vendorPoId(), input.kind(), input.title().trim(),
                input.fileId(), QcDocument.Source.FACTORY_HUB);
        document.verify(null, Caller.requireUserId());
        documents.save(document);
        audit.record("QC_DOCUMENT_ADDED", "qc_document", document.getId(), order.customerId(), null,
                document.auditView());
    }

    /**
     * Quality verifies a document. For a vendor's, Quality confirms the copy the client gets shows nothing of the
     * vendor, uploading a cleaned QC_REPORT copy in its place when it does (FR-CF-02).
     */
    @Transactional
    public UUID verify(UUID documentId, VerifyInput input) {
        QualityService.requireStaff(Permissions.QUALITY_MANAGE);
        QcDocument document = find(documentId);
        requireOpenForDocuments(document.getOrderId());
        if (document.getStatus() == QcDocument.Status.VERIFIED) {
            throw new BusinessException("QC_DOCUMENT_VERIFIED", HttpStatus.CONFLICT, "Already verified");
        }
        if (input.clientFileId() != null) {
            quality.requireFile(input.clientFileId(), FilePurpose.QC_REPORT, null);
        }
        Map<String, Object> before = document.auditView();
        document.verify(input.clientFileId(), Caller.requireUserId());
        documents.save(document);
        audit.record("QC_DOCUMENT_VERIFIED", "qc_document", document.getId(), tenantOf(document), before,
                document.auditView());
        return document.getOrderId();
    }

    /** Quality rejects a vendor's document with a reason; the vendor adds a corrected one. */
    @Transactional
    public UUID reject(UUID documentId, String reason) {
        QualityService.requireStaff(Permissions.QUALITY_MANAGE);
        QcDocument document = find(documentId);
        requireOpenForDocuments(document.getOrderId());
        if (document.getStatus() == QcDocument.Status.REJECTED) {
            throw new BusinessException("QC_DOCUMENT_REJECTED", HttpStatus.CONFLICT, "Already rejected");
        }
        Map<String, Object> before = document.auditView();
        document.reject(reason.trim(), Caller.requireUserId());
        documents.save(document);
        audit.record("QC_DOCUMENT_REJECTED", "qc_document", document.getId(), tenantOf(document), before,
                document.auditView());
        if (document.getVendorPoId() != null && document.getSource() == QcDocument.Source.VENDOR) {
            quality.po(document.getVendorPoId()).ifPresent(po -> quality.tellVendor(po.vendorId(),
                    "QC document on " + po.poNumber() + " rejected: " + document.getTitle(),
                    "factoryHub Quality rejected \"" + document.getTitle() + "\" on purchase order " + po.poNumber()
                            + ":\n\n" + reason.trim() + "\n\nPlease add a corrected document."));
        }
        return document.getOrderId();
    }

    // ---- Pack ---------------------------------------------------------------------------------------------

    /** Quality sends the verified documents to the client once every hold point is cleared (ST-22.6). */
    @Transactional
    public void sendPack(UUID orderId) {
        QualityService.requireStaff(Permissions.QUALITY_MANAGE);
        OrderInfo order = quality.openOrder(orderId);
        List<String> missing = packMissing(order.id());
        if (!missing.isEmpty()) {
            throw new BusinessException("QC_PACK_NOT_READY", HttpStatus.CONFLICT, String.join("; ", missing),
                    Map.of("missing", missing));
        }
        QcPack pack = packs.findByOrderId(order.id()).orElseGet(() -> new QcPack(order.id()));
        Map<String, Object> before = pack.getStatus() == null ? null : pack.auditView();
        pack.send(Caller.requireUserId());
        packs.save(pack);
        Map<String, Object> after = pack.auditView();
        after.put("documents", documents.findByOrderIdOrderByCreatedAt(order.id()).stream()
                .filter(document -> document.getStatus() == QcDocument.Status.VERIFIED).map(QcDocument::getId)
                .toList());
        audit.record("QC_PACK_SENT", "qc_pack", pack.getId(), order.customerId(), before, after);
        quality.tellClient(order, "QC documents for order " + order.orderNumber() + " ready for your approval",
                "The inspections of order " + order.orderNumber() + " are complete. The QC documents (inspection "
                        + "reports, material test certificates, FAI) are ready for you to review.\n\nSign in to "
                        + "factoryHub and open the order to approve them or send us your comments.");
    }

    /** The client approves the QC documents ("QC docs approved") or returns them with a comment. */
    @Transactional
    public void decidePack(UUID orderId, boolean approved, String comment) {
        OrderInfo order = quality.clientOrder(orderId);
        Caller.requirePermission(Permissions.QUALITY_APPROVE);
        QcPack pack = packs.findByOrderId(order.id()).orElseThrow(() -> new BusinessException("QC_PACK_NOT_FOUND",
                HttpStatus.NOT_FOUND, "No QC documents have been sent yet"));
        if (pack.getStatus() != QcPack.Status.SENT) {
            throw new BusinessException("QC_PACK_DECIDED", HttpStatus.CONFLICT, "These QC documents are decided");
        }
        Map<String, Object> before = pack.auditView();
        pack.decide(approved, approved ? null : comment.trim(), Caller.requireUserId());
        packs.save(pack);
        audit.record(approved ? "QC_PACK_APPROVED" : "QC_PACK_RETURNED", "qc_pack", pack.getId(), order.customerId(),
                before, pack.auditView());
        quality.tellQuality("QC documents for order " + order.orderNumber()
                        + (approved ? " approved by the client" : " returned by the client"),
                approved ? "The client approved the QC documents of order " + order.orderNumber() + "."
                        : "The client returned the QC documents of order " + order.orderNumber() + ":\n\n"
                        + comment.trim());
    }

    /** What still stops the QC pack being sent, in words. */
    List<String> packMissing(UUID orderId) {
        List<String> missing = new ArrayList<>(quality.unclearedHoldPoints(orderId));
        List<QcDocument> all = documents.findByOrderIdOrderByCreatedAt(orderId);
        if (all.stream().noneMatch(document -> document.getStatus() == QcDocument.Status.VERIFIED)) {
            missing.add("No verified QC document");
        }
        long pending = all.stream().filter(document -> document.getStatus() == QcDocument.Status.SUBMITTED).count();
        if (pending > 0) {
            missing.add(pending + " QC document" + (pending == 1 ? "" : "s") + " to verify or reject");
        }
        packs.findByOrderId(orderId).filter(pack -> pack.getStatus() != QcPack.Status.RETURNED).ifPresent(pack ->
                missing.add(pack.getStatus() == QcPack.Status.SENT ? "The QC documents are with the client"
                        : "The client approved the QC documents"));
        return missing;
    }

    private void requireOpenForDocuments(UUID orderId) {
        packs.findByOrderId(orderId).filter(pack -> pack.getStatus() != QcPack.Status.RETURNED).ifPresent(pack -> {
            throw new BusinessException("QC_PACK_WITH_CLIENT", HttpStatus.CONFLICT,
                    pack.getStatus() == QcPack.Status.SENT
                            ? "The QC documents are with the client; wait for the answer"
                            : "The client approved the QC documents; they can no longer change");
        });
    }

    // ---- Client download ----------------------------------------------------------------------------------

    record Download(String fileName, String contentType, byte[] bytes) {
    }

    /** The client downloads a verified document of a pack that was sent (Quality's cleaned copy if there is one). */
    @Transactional
    public Download clientDownload(UUID orderId, UUID documentId) {
        OrderInfo order = quality.clientOrder(orderId);
        if (packs.findByOrderId(order.id()).isEmpty()) {
            throw documentNotFound();
        }
        QcDocument document = documents.findById(documentId).filter(found -> found.getOrderId().equals(order.id()))
                .filter(found -> found.getStatus() == QcDocument.Status.VERIFIED)
                .orElseThrow(QcService::documentNotFound);
        UUID fileId = document.clientFile();
        String fileName = quality.fileName(fileId);
        String contentType = quality.fileInfo(fileId).map(FileInfo::contentType).orElse("application/octet-stream");
        byte[] bytes = contents.read(fileId);
        audit.record("QC_DOCUMENT_DOWNLOADED", "qc_document", document.getId(), order.customerId(), null,
                Map.of("fileId", fileId));
        return new Download(fileName == null ? document.getTitle() : fileName, contentType, bytes);
    }

    // ---- Views --------------------------------------------------------------------------------------------

    @Transactional(readOnly = true)
    public StaffQuality staffView(UUID orderId) {
        QualityService.requireStaff(Permissions.ORDER_VIEW);
        OrderInfo order = quality.order(orderId);
        Map<UUID, PurchaseOrder> pos = quality.posOf(order.id());
        Map<UUID, String> vendorNames = new HashMap<>();
        java.util.function.Function<UUID, String> vendorOfPo = poId -> Optional.ofNullable(pos.get(poId))
                .or(() -> quality.po(poId)).map(po -> vendorNames.computeIfAbsent(po.vendorId(), quality::vendorName))
                .orElse("Vendor");
        java.util.function.Function<UUID, String> poNumber = poId -> poId == null ? null
                : Optional.ofNullable(pos.get(poId)).or(() -> quality.po(poId)).map(PurchaseOrder::poNumber)
                .orElse(null);

        List<Inspection> all = inspections.findByOrderIdOrderByCreatedAt(order.id());
        Map<UUID, List<CtqResultView>> results = measurementsOf(all);
        Map<UUID, List<EvidenceView>> files = evidence.findByInspectionIdIn(all.stream().map(Inspection::getId)
                .toList()).stream().collect(Collectors.groupingBy(InspectionFile::getInspectionId,
                Collectors.mapping(file -> new EvidenceView(file.getFileId(), quality.fileName(file.getFileId())),
                        Collectors.toList())));
        List<InspectionView> inspectionViews = all.stream().map(inspection -> new InspectionView(inspection.getId(),
                inspection.getVendorPoId(), poNumber.apply(inspection.getVendorPoId()),
                vendorOfPo.apply(inspection.getVendorPoId()), inspection.getHoldPoint(),
                inspection.getHoldPoint().label(), inspection.getAttempt(), inspection.getStatus().name(),
                inspection.getLocation(), inspection.getLocationReason(), inspection.getTpiaName(),
                inspection.getScheduledOn(), inspection.getInspectorId(), quality.userName(inspection.getInspectorId()),
                inspection.getInspectedAt(), quality.userName(inspection.getInspectedBy()),
                inspection.getResultNote(), results.getOrDefault(inspection.getId(), List.of()),
                files.getOrDefault(inspection.getId(), List.of()))).toList();
        List<NcrView> ncrViews = ncrs.findByOrderIdOrderByCreatedAt(order.id()).stream().map(ncr -> new NcrView(
                ncr.getId(), ncr.getNcrNumber(), ncr.getVendorPoId(), poNumber.apply(ncr.getVendorPoId()),
                vendorOfPo.apply(ncr.getVendorPoId()), ncr.getHoldPoint(), ncr.getHoldPoint().label(),
                ncr.getDescription(), ncr.getStatus().name(), name(ncr.getDisposition()), ncr.getDispositionReason(),
                ncr.getDecidedAt(), name(ncr.getClientDecision()), ncr.getClientComment(), ncr.getOutcome(),
                ncr.getCreatedAt())).toList();
        List<QcDocumentView> documentViews = documents.findByOrderIdOrderByCreatedAt(order.id()).stream()
                .map(document -> new QcDocumentView(document.getId(), document.getVendorPoId(),
                        poNumber.apply(document.getVendorPoId()), document.getVendorPoId() == null ? null
                        : vendorOfPo.apply(document.getVendorPoId()), document.getKind().name(), document.getTitle(),
                        document.getFileId(), quality.fileName(document.getFileId()), document.getClientFileId(),
                        quality.fileName(document.getClientFileId()), document.getSource().name(),
                        document.getStatus().name(), document.getReviewNote(), document.getCreatedAt())).toList();
        List<PoRef> poRefs = pos.values().stream().map(po -> new PoRef(po.id(), po.poNumber(),
                vendorOfPo.apply(po.id()))).toList();
        return new StaffQuality(order.id(), order.orderNumber(), order.status(),
                quality.qap(order.id()).map(qap -> quality.qapView(qap, true, true)).orElse(null), poRefs,
                inspectionViews, ncrViews, documentViews, packs.findByOrderId(order.id()).map(QcService::packView)
                .orElse(null), Caller.hasPermission(Permissions.QUALITY_MANAGE), packMissing(order.id()),
                quality.holdPointsCleared(order.id()));
    }

    /** The client's view: no vendor, PO, production-site reason, NCR other than concessions, or evidence photo. */
    @Transactional(readOnly = true)
    public ClientQuality clientView(UUID orderId) {
        OrderInfo order = quality.clientOrder(orderId);
        Optional<Qap> qap = quality.qap(order.id()).filter(found -> found.getStatus() != Qap.Status.DRAFT);
        List<Inspection> done = inspections.findByOrderIdOrderByCreatedAt(order.id()).stream()
                .sorted(Comparator.comparing(Inspection::getHoldPoint).thenComparing(Inspection::getCreatedAt))
                .toList();
        Map<UUID, List<CtqResultView>> results = measurementsOf(done);
        List<ClientInspection> clientInspections = done.stream().map(inspection -> new ClientInspection(
                inspection.getHoldPoint(), inspection.getHoldPoint().label(), inspection.getAttempt(),
                inspection.getStatus().name(), inspection.getLocation(), inspection.getTpiaName(),
                inspection.getScheduledOn(), inspection.getInspectedAt(), inspection.getResultNote(),
                results.getOrDefault(inspection.getId(), List.of()))).toList();
        List<Concession> concessions = ncrs.findByOrderIdOrderByCreatedAt(order.id()).stream()
                .filter(ncr -> ncr.getDisposition() == Ncr.Disposition.USE_AS_IS || ncr.getClientDecision() != null)
                .map(ncr -> new Concession(ncr.getId(), ncr.getNcrNumber(), ncr.getHoldPoint().label(),
                        ncr.getDescription(), ncr.getDispositionReason(), ncr.getStatus().name(),
                        name(ncr.getClientDecision()), ncr.getClientComment())).toList();
        Optional<QcPack> pack = packs.findByOrderId(order.id());
        List<ClientDocument> clientDocuments = pack.isEmpty() ? List.of()
                : documents.findByOrderIdOrderByCreatedAt(order.id()).stream()
                .filter(document -> document.getStatus() == QcDocument.Status.VERIFIED)
                .map(document -> new ClientDocument(document.getId(), document.getKind().name(), document.getTitle(),
                        quality.fileName(document.clientFile()))).toList();
        return new ClientQuality(qap.map(found -> quality.qapView(found, false, true)).orElse(null),
                clientInspections, concessions, pack.map(QcService::packView).orElse(null), clientDocuments,
                Caller.hasPermission(Permissions.QUALITY_APPROVE), quality.holdPointsCleared(order.id()));
    }

    /** The vendor's view of its PO: the approved QAP, its inspections, NCRs and QC documents; no client. */
    @Transactional(readOnly = true)
    public VendorQuality vendorView(String poNumber) {
        PurchaseOrder po = quality.vendorPo(poNumber);
        Optional<Qap> qap = quality.qap(po.orderId()).filter(found -> found.getStatus() == Qap.Status.APPROVED);
        List<Inspection> own = inspections.findByVendorPoIdOrderByCreatedAt(po.id());
        Map<UUID, List<CtqResultView>> results = measurementsOf(own);
        List<VendorInspection> vendorInspections = own.stream().map(inspection -> new VendorInspection(
                inspection.getId(), inspection.getHoldPoint(), inspection.getHoldPoint().label(),
                inspection.getAttempt(), inspection.getStatus().name(), inspection.getLocation(),
                inspection.getTpiaName(), inspection.getScheduledOn(), inspection.getInspectedAt(),
                inspection.getResultNote(), results.getOrDefault(inspection.getId(), List.of()))).toList();
        List<VendorNcr> vendorNcrs = ncrs.findByVendorPoIdOrderByCreatedAt(po.id()).stream().map(ncr -> new VendorNcr(
                ncr.getNcrNumber(), ncr.getHoldPoint().label(), ncr.getDescription(), ncr.getStatus().name(),
                name(ncr.getDisposition()), ncr.getDispositionReason(), ncr.getOutcome())).toList();
        List<VendorDocument> vendorDocuments = documents.findByVendorPoIdOrderByCreatedAt(po.id()).stream()
                .filter(document -> document.getSource() == QcDocument.Source.VENDOR)
                .map(document -> new VendorDocument(document.getId(), document.getKind().name(), document.getTitle(),
                        quality.fileName(document.getFileId()), document.getStatus().name(), document.getReviewNote(),
                        document.getCreatedAt())).toList();
        boolean mayUpload = !po.cancelled() && packs.findByOrderId(po.orderId())
                .map(pack -> pack.getStatus() == QcPack.Status.RETURNED).orElse(true);
        return new VendorQuality(po.poNumber(), qap.map(found -> quality.qapView(found, true, false)).orElse(null),
                vendorInspections, vendorNcrs, vendorDocuments, mayUpload);
    }

    private Map<UUID, List<CtqResultView>> measurementsOf(List<Inspection> list) {
        return measurements.findByInspectionIdInOrderByPosition(list.stream().map(Inspection::getId).toList())
                .stream().collect(Collectors.groupingBy(InspectionMeasurement::getInspectionId,
                        Collectors.mapping(row -> new CtqResultView(row.getPosition(), row.getName(),
                                row.getSpecification(), row.getLowerLimit(), row.getUpperLimit(), row.getUnit(),
                                row.getMeasuredValue(), row.isConforming(), row.getNote()), Collectors.toList())));
    }

    private static PackView packView(QcPack pack) {
        return new PackView(pack.getStatus().name(), pack.getSentAt(), pack.getDecidedAt(), pack.getClientComment());
    }

    private UUID tenantOf(QcDocument document) {
        if (document.getVendorPoId() != null) {
            return quality.po(document.getVendorPoId()).map(PurchaseOrder::vendorId).orElse(null);
        }
        return quality.order(document.getOrderId()).customerId();
    }

    private QcDocument find(UUID documentId) {
        return documents.findById(documentId).orElseThrow(QcService::documentNotFound);
    }

    private static String name(Enum<?> value) {
        return value == null ? null : value.name();
    }

    private static BusinessException documentNotFound() {
        return new BusinessException("QC_DOCUMENT_NOT_FOUND", HttpStatus.NOT_FOUND, "QC document not found");
    }
}
