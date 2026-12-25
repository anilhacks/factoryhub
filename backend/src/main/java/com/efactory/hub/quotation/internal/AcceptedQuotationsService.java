package com.efactory.hub.quotation.internal;

import com.efactory.hub.quotation.AcceptedQuotations;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Service
class AcceptedQuotationsService implements AcceptedQuotations {

    private final QuotationRepository quotations;
    private final QuotationLineRepository lines;
    private final VendorInviteRepository invites;

    AcceptedQuotationsService(QuotationRepository quotations, QuotationLineRepository lines,
            VendorInviteRepository invites) {
        this.quotations = quotations;
        this.lines = lines;
        this.invites = invites;
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<AcceptedQuotation> accepted(UUID rfqId) {
        return quotations.findByRfqIdOrderByRevisionDescCreatedAtDesc(rfqId).stream()
                .filter(quotation -> quotation.getStatus() == Quotation.Status.ACCEPTED).findFirst()
                .map(quotation -> {
                    List<AcceptedLine> accepted = lines.findByQuotationIdOrderByPosition(quotation.getId()).stream()
                            .map(line -> new AcceptedLine(line.getPartId(), line.getPartLabel(), line.getPartRevision(),
                                    line.getDescription(), line.getQuantity(), line.getUnitPrice(),
                                    line.getGstPercent(), line.getLeadTimeDays(),
                                    invites.findById(line.getInviteId()).map(VendorInvite::getVendorId).orElseThrow(),
                                    line.getVendorUnitCost(), line.getVendorLeadTimeDays()))
                            .toList();
                    return new AcceptedQuotation(quotation.getId(), rfqId, quotation.getCustomerId(),
                            quotation.displayNumber(), quotation.getPartsTotal(), quotation.getLogisticsCharge(),
                            quotation.getSubtotal(), quotation.getGstAmount(), quotation.getTotal(),
                            quotation.getPaymentTerms(), quotation.getDeliveryTerms(), accepted);
                });
    }
}
