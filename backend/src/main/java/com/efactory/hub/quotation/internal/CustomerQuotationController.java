package com.efactory.hub.quotation.internal;

import com.efactory.hub.quotation.internal.CustomerQuotationViews.ClientQuoteDecisionInput;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.ClientQuotes;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.LostReasonInput;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.LostReasonView;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.MarkLostInput;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuotationInput;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuotationNoteInput;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuotationPanel;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuotationSettingsInput;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuotationSettingsView;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuotationSummary;
import com.efactory.hub.quotation.internal.CustomerQuotationViews.QuoteActivityInput;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Customer quotations (EP-18): the staff costing sheet and follow-up, and the client's decision. */
@Tag(name = "Quotations")
@RestController
class CustomerQuotationController {

    private static final String RFQ = ApiPaths.V1 + "/rfqs/{id}";
    private static final String QUOTATION = RFQ + "/quotations/{quotationId}";
    private static final String CLIENT = RFQ + "/client-quotations/{quotationId}";

    private final CustomerQuotationService staff;
    private final ClientQuotationService client;

    CustomerQuotationController(CustomerQuotationService staff, ClientQuotationService client) {
        this.staff = staff;
        this.client = client;
    }

    // ---- Staff ----------------------------------------------------------------------------------------------

    @Operation(operationId = "listQuotations", summary = "The latest quotation of each enquiry, newest change first; "
            + "status is a quotation status or EXPIRED (staff, rfq:view)")
    @GetMapping(ApiPaths.V1 + "/quotations")
    List<QuotationSummary> list(@RequestParam(required = false) String status,
            @RequestParam(required = false) String q) {
        return staff.list(status, q);
    }

    @Operation(operationId = "getQuotationPanel", summary = "Quotations of an RFQ with cost and margin, follow-ups "
            + "and what can be done next (staff)")
    @GetMapping(RFQ + "/quotations")
    QuotationPanel panel(@PathVariable UUID id) {
        return staff.panel(id);
    }

    @Operation(operationId = "startQuotation", summary = "Start a quotation, or the next revision, from the chosen "
            + "vendors' quotes (quote:prepare)")
    @PostMapping(RFQ + "/quotations")
    @ResponseStatus(HttpStatus.CREATED)
    QuotationPanel start(@PathVariable UUID id) {
        return staff.start(id);
    }

    @Operation(operationId = "updateQuotation", summary = "Change a draft quotation: costs, margins, GST, lead "
            + "times, validity and terms (quote:prepare)")
    @PutMapping(QUOTATION)
    QuotationPanel update(@PathVariable UUID id, @PathVariable UUID quotationId,
            @Valid @RequestBody QuotationInput input) {
        return staff.edit(id, quotationId, input);
    }

    @Operation(operationId = "discardQuotation", summary = "Discard a draft quotation (quote:prepare)")
    @DeleteMapping(QUOTATION)
    QuotationPanel discard(@PathVariable UUID id, @PathVariable UUID quotationId) {
        return staff.discard(id, quotationId);
    }

    @Operation(operationId = "sendQuotation", summary = "Send a draft to the client, or to an approver first when "
            + "a margin is below the threshold (quote:prepare)")
    @PostMapping(QUOTATION + "/send")
    QuotationPanel send(@PathVariable UUID id, @PathVariable UUID quotationId) {
        return staff.send(id, quotationId);
    }

    @Operation(operationId = "approveQuotation", summary = "Approve a quotation with a low margin and send it to "
            + "the client (quote:approve; not the one who asked)")
    @PostMapping(QUOTATION + "/approve")
    QuotationPanel approve(@PathVariable UUID id, @PathVariable UUID quotationId,
            @Valid @RequestBody QuotationNoteInput input) {
        return staff.approve(id, quotationId, input.note());
    }

    @Operation(operationId = "returnQuotation", summary = "Return a quotation for changes, with a note "
            + "(quote:approve)")
    @PostMapping(QUOTATION + "/return")
    QuotationPanel returnForChanges(@PathVariable UUID id, @PathVariable UUID quotationId,
            @Valid @RequestBody QuotationNoteInput input) {
        return staff.returnForChanges(id, quotationId, input.note());
    }

    @Operation(operationId = "logQuoteActivity", summary = "Log a call, email, meeting or note with the client "
            + "after a quotation (quote:prepare)")
    @PostMapping(RFQ + "/quote-activities")
    QuotationPanel logActivity(@PathVariable UUID id, @Valid @RequestBody QuoteActivityInput input) {
        return staff.logActivity(id, input);
    }

    @Operation(operationId = "markEnquiryLost", summary = "Close the enquiry as lost, with a reason from the list "
            + "(quote:prepare)")
    @PostMapping(RFQ + "/mark-lost")
    QuotationPanel markLost(@PathVariable UUID id, @Valid @RequestBody MarkLostInput input) {
        return staff.markLost(id, input);
    }

    // ---- Settings -------------------------------------------------------------------------------------------

    @Operation(operationId = "getQuotationSettings", summary = "Default margin, approval threshold, validity, GST "
            + "and terms for quotations")
    @GetMapping(ApiPaths.V1 + "/settings/quotation")
    QuotationSettingsView settings() {
        return staff.settingsView();
    }

    @Operation(operationId = "updateQuotationSettings", summary = "Change the quotation settings (masters:manage)")
    @PutMapping(ApiPaths.V1 + "/settings/quotation")
    QuotationSettingsView updateSettings(@Valid @RequestBody QuotationSettingsInput input) {
        return staff.saveSettings(input);
    }

    @Operation(operationId = "listLostReasons", summary = "Reasons an enquiry is lost")
    @GetMapping(ApiPaths.V1 + "/settings/lost-reasons")
    List<LostReasonView> lostReasons() {
        return staff.lostReasonList();
    }

    @Operation(operationId = "createLostReason", summary = "Add a lost reason (masters:manage)")
    @PostMapping(ApiPaths.V1 + "/settings/lost-reasons")
    @ResponseStatus(HttpStatus.CREATED)
    LostReasonView createLostReason(@Valid @RequestBody LostReasonInput input) {
        return staff.createLostReason(input);
    }

    @Operation(operationId = "updateLostReason", summary = "Rename or retire a lost reason (masters:manage)")
    @PutMapping(ApiPaths.V1 + "/settings/lost-reasons/{entryId}")
    LostReasonView updateLostReason(@PathVariable UUID entryId, @Valid @RequestBody LostReasonInput input) {
        return staff.updateLostReason(entryId, input);
    }

    // ---- Client ---------------------------------------------------------------------------------------------

    @Operation(operationId = "listClientQuotations", summary = "The quotations factoryHub sent for the own "
            + "company's RFQ (customer)")
    @GetMapping(RFQ + "/client-quotations")
    ClientQuotes clientQuotations(@PathVariable UUID id) {
        return client.list(id);
    }

    @Operation(operationId = "acceptQuotation", summary = "Accept the latest quotation before it expires "
            + "(customer, rfq:raise)")
    @PostMapping(CLIENT + "/accept")
    ClientQuotes accept(@PathVariable UUID id, @PathVariable UUID quotationId,
            @Valid @RequestBody ClientQuoteDecisionInput input) {
        return client.accept(id, quotationId, input.note());
    }

    @Operation(operationId = "rejectQuotation", summary = "Reject the latest quotation, saying why (customer)")
    @PostMapping(CLIENT + "/reject")
    ClientQuotes reject(@PathVariable UUID id, @PathVariable UUID quotationId,
            @Valid @RequestBody ClientQuoteDecisionInput input) {
        return client.reject(id, quotationId, input.note());
    }

    @Operation(operationId = "requestQuotationRevision", summary = "Ask for a revision of the latest quotation "
            + "(customer)")
    @PostMapping(CLIENT + "/request-revision")
    ClientQuotes requestRevision(@PathVariable UUID id, @PathVariable UUID quotationId,
            @Valid @RequestBody ClientQuoteDecisionInput input) {
        return client.requestRevision(id, quotationId, input.note());
    }
}
