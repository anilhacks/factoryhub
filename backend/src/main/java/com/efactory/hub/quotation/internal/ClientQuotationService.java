package com.efactory.hub.quotation.internal;

import com.efactory.hub.iam.Audience;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.iam.Permissions;
import com.efactory.hub.quotation.QuotationAccepted;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.ClientQuote;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.ClientQuoteLine;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.ClientQuotes;
import com.efactory.hub.reporting.AuditTrail;
import com.efactory.hub.rfq.RfqQuoting;
import com.efactory.hub.rfq.RfqQuoting.QuotingRfq;
import com.efactory.hub.shared.web.BusinessException;
import com.efactory.hub.workflow.WorkflowEngine;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Quotations as the client sees them (ST-18.3): prices, lead times and terms only, never who makes the parts
 * or what they cost (FR-CF-02). The client accepts the latest version before it expires, rejects it or asks for a
 * revision. Every decision is audit-logged.
 */
@Service
class ClientQuotationService {

    private final QuotationRepository quotations;
    private final QuotationLineRepository lines;
    private final RfqQuoting quoting;
    private final WorkflowEngine workflow;
    private final AuditTrail audit;
    private final ApplicationEventPublisher events;

    ClientQuotationService(QuotationRepository quotations, QuotationLineRepository lines, RfqQuoting quoting,
            WorkflowEngine workflow, AuditTrail audit, ApplicationEventPublisher events) {
        this.quotations = quotations;
        this.lines = lines;
        this.quoting = quoting;
        this.workflow = workflow;
        this.audit = audit;
        this.events = events;
    }

    @Transactional(readOnly = true)
    public ClientQuotes list(UUID rfqId) {
        clientRfq(rfqId);
        List<Quotation> sent = quotations.findByRfqIdOrderByRevisionDescCreatedAtDesc(rfqId).stream()
                .filter(version -> Quotation.Status.SENT_TO_CLIENT.contains(version.getStatus())).toList();
        Map<UUID, List<QuotationLine>> byQuotation = lines.findByQuotationIdInOrderByPosition(sent.stream()
                .map(Quotation::getId).toList()).stream().collect(Collectors.groupingBy(QuotationLine::getQuotationId));
        LocalDate today = LocalDate.now(QuotationService.INDIA);
        boolean mayRaise = Caller.hasPermission(Permissions.RFQ_RAISE);
        UUID latest = sent.isEmpty() ? null : sent.getFirst().getId();
        return new ClientQuotes(rfqId, sent.stream().map(version -> {
            boolean expired = version.getStatus() == Quotation.Status.SENT && version.expired(today);
            List<ClientQuoteLine> priced = byQuotation.getOrDefault(version.getId(), List.of()).stream()
                    .map(line -> new ClientQuoteLine(line.getPartLabel(), line.getDescription(), line.getQuantity(),
                            line.getUnitPrice(), line.amount(), line.getGstPercent(), line.getLeadTimeDays()))
                    .toList();
            return new ClientQuote(version.getId(), version.displayNumber(), version.getRevision(),
                    version.getStatus().name(), expired ? "Expired" : CustomerQuotationService.statusName(
                    version.getStatus()), version.getSentAt(), version.getValidUntil(), expired,
                    version.getPartsTotal(), version.getLogisticsCharge(), version.getSubtotal(),
                    version.getGstAmount(), version.getTotal(), version.getPaymentTerms(),
                    version.getDeliveryTerms(), version.getNotes(), version.getPdfFileId(), version.getDecidedAt(),
                    version.getDecisionNote(), mayRaise && version.getId().equals(latest)
                    && version.getStatus() == Quotation.Status.SENT, priced);
        }).toList());
    }

    @Transactional
    public ClientQuotes accept(UUID rfqId, UUID quotationId, String note) {
        QuotingRfq rfq = clientRfq(rfqId);
        Quotation quotation = decidable(rfqId, quotationId);
        if (quotation.expired(LocalDate.now(QuotationService.INDIA))) {
            throw new BusinessException("QUOTATION_EXPIRED", HttpStatus.CONFLICT,
                    "This quotation has expired. Ask for a revision instead.");
        }
        decide(rfq, quotation, Quotation.Status.ACCEPTED, CustomerQuotationService.clean(note), "QUOTATION_ACCEPTED");
        workflow.openTask(CustomerQuotationService.ENQUIRY_WORKFLOW, CustomerQuotationService.ref(rfq),
                CustomerQuotationService.PO_TASK, "Collect the client's purchase order", Permissions.QUOTE_PREPARE,
                Duration.ofDays(2), List.of("FACTORY_HUB_ADMIN"));
        events.publishEvent(new QuotationAccepted(rfqId, quotation.getId(), quotation.getCustomerId(),
                quotation.displayNumber(), quotation.getTotal()));
        quoting.tellEngineering(rfqId, "Quotation " + quotation.displayNumber() + " accepted",
                rfq.companyName() + " accepted quotation " + quotation.displayNumber() + " for " + rfq.number()
                        + " (\"" + rfq.title() + "\"), INR " + CustomerQuotationService.money(quotation.getTotal())
                        + " including GST." + noteLine(quotation) + "\n\nCollect the client's purchase order.");
        return list(rfqId);
    }

    @Transactional
    public ClientQuotes reject(UUID rfqId, UUID quotationId, String note) {
        QuotingRfq rfq = clientRfq(rfqId);
        Quotation quotation = decidable(rfqId, quotationId);
        decide(rfq, quotation, Quotation.Status.REJECTED, required(note, "Tell us why, so we can do better"),
                "QUOTATION_REJECTED");
        askForRevision(rfq, quotation, "rejected");
        return list(rfqId);
    }

    @Transactional
    public ClientQuotes requestRevision(UUID rfqId, UUID quotationId, String note) {
        QuotingRfq rfq = clientRfq(rfqId);
        Quotation quotation = decidable(rfqId, quotationId);
        decide(rfq, quotation, Quotation.Status.REVISION_REQUESTED, required(note, "Say what should change"),
                "QUOTATION_REVISION_REQUESTED");
        askForRevision(rfq, quotation, "asked for a revision of");
        return list(rfqId);
    }

    private void decide(QuotingRfq rfq, Quotation quotation, Quotation.Status outcome, String note, String action) {
        Map<String, Object> before = quotation.auditView();
        quotation.decide(outcome, Instant.now(), Caller.requireUserId(), note);
        quotations.save(quotation);
        audit.record(action, "quotation", quotation.getId(), rfq.customerId(), before, quotation.auditView());
        workflow.closeTasks(rfq.id(), CustomerQuotationService.FOLLOW_UP_TASK, "Client decided");
    }

    private void askForRevision(QuotingRfq rfq, Quotation quotation, String verb) {
        workflow.openTask(CustomerQuotationService.ENQUIRY_WORKFLOW, CustomerQuotationService.ref(rfq),
                CustomerQuotationService.REVISE_TASK, "Revise the quotation or mark the enquiry lost",
                Permissions.QUOTE_PREPARE, Duration.ofDays(1), List.of("FACTORY_HUB_ADMIN"));
        quoting.tellEngineering(rfq.id(), "Quotation " + quotation.displayNumber() + ": client " + verb + " it",
                rfq.companyName() + " " + verb + " quotation " + quotation.displayNumber() + " for " + rfq.number()
                        + " (\"" + rfq.title() + "\")." + noteLine(quotation)
                        + "\n\nPrepare a revision or mark the enquiry lost.");
    }

    private static String noteLine(Quotation quotation) {
        return quotation.getDecisionNote() == null ? "" : "\n\nThe client wrote: " + quotation.getDecisionNote();
    }

    /** The latest version the client has, still with it. */
    private Quotation decidable(UUID rfqId, UUID quotationId) {
        Caller.requirePermission(Permissions.RFQ_RAISE);
        Quotation quotation = quotations.findByIdAndRfqId(quotationId, rfqId)
                .filter(version -> Quotation.Status.SENT_TO_CLIENT.contains(version.getStatus()))
                .orElseThrow(ClientQuotationService::notFound);
        Quotation latest = quotations.findByRfqIdOrderByRevisionDescCreatedAtDesc(rfqId).stream()
                .filter(version -> Quotation.Status.SENT_TO_CLIENT.contains(version.getStatus())).findFirst()
                .orElseThrow(ClientQuotationService::notFound);
        if (quotation.getStatus() != Quotation.Status.SENT || !latest.getId().equals(quotation.getId())) {
            throw new BusinessException("QUOTATION_NOT_OPEN", HttpStatus.CONFLICT,
                    "This quotation is no longer open for a decision");
        }
        return quotation;
    }

    /** The RFQ, only for a user of the customer it belongs to; anyone else is told it does not exist. */
    private QuotingRfq clientRfq(UUID rfqId) {
        UUID tenant = Caller.requireTenant(Audience.CUSTOMER);
        QuotingRfq rfq = quoting.rfq(rfqId);
        if (!tenant.equals(rfq.customerId())) {
            throw notFound();
        }
        return rfq;
    }

    private static String required(String note, String message) {
        String text = CustomerQuotationService.clean(note);
        if (text == null) {
            throw new BusinessException("NOTE_REQUIRED", HttpStatus.BAD_REQUEST, message);
        }
        return text;
    }

    private static BusinessException notFound() {
        return new BusinessException("QUOTATION_NOT_FOUND", HttpStatus.NOT_FOUND, "Quotation not found");
    }
}
