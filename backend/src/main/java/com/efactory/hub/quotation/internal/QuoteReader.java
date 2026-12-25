package com.efactory.hub.quotation.internal;

import com.efactory.hub.quotation.internal.QuotationViews.QuoteLineView;
import com.efactory.hub.quotation.internal.QuotationViews.QuoteView;
import com.efactory.hub.rfq.RfqQuoting.VendorPart;
import org.springframework.stereotype.Component;

import java.util.Collection;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/** Reads vendor quotes with their lines, for staff and vendor views. */
@Component
class QuoteReader {

    private final VendorQuoteRepository quotes;
    private final VendorQuoteLineRepository lines;

    QuoteReader(VendorQuoteRepository quotes, VendorQuoteLineRepository lines) {
        this.quotes = quotes;
        this.lines = lines;
    }

    /** Quotes by invite ID, lines in part order. */
    Map<UUID, QuoteView> byInvite(Collection<UUID> inviteIds, List<VendorPart> parts) {
        if (inviteIds.isEmpty()) {
            return Map.of();
        }
        List<VendorQuote> found = quotes.findByInviteIdIn(inviteIds);
        Map<UUID, List<VendorQuoteLine>> linesByQuote = lines.findByQuoteIdIn(found.stream().map(VendorQuote::getId)
                .toList()).stream().collect(Collectors.groupingBy(VendorQuoteLine::getQuoteId));
        Map<UUID, VendorPart> partById = parts.stream().collect(Collectors.toMap(VendorPart::partId,
                Function.identity()));
        Map<UUID, Integer> order = parts.stream().collect(Collectors.toMap(VendorPart::partId,
                part -> parts.indexOf(part)));
        return found.stream().collect(Collectors.toMap(VendorQuote::getInviteId, quote -> new QuoteView(
                quote.getSubmittedAt(), quote.getEdition(), quote.getRemarks(),
                linesByQuote.getOrDefault(quote.getId(), List.of()).stream()
                        .sorted(Comparator.comparingInt(line -> order.getOrDefault(line.getPartId(),
                                Integer.MAX_VALUE)))
                        .map(line -> new QuoteLineView(line.getPartId(), line.getPartRevision(),
                                line.getFeasibility().name(), line.getUnitPrice(), line.getLeadTimeDays(),
                                line.getRemarks(), partById.containsKey(line.getPartId())
                                        && partById.get(line.getPartId()).revision() != line.getPartRevision()))
                        .toList())));
    }
}
