package com.efactory.hub.rfq.internal;

import com.efactory.hub.rfq.internal.RfqInputs.EnquiryInput;
import com.efactory.hub.rfq.internal.RfqInputs.PartRevisionInput;
import com.efactory.hub.rfq.internal.RfqInputs.RfqActionInput;
import com.efactory.hub.rfq.internal.RfqInputs.RfqClientInput;
import com.efactory.hub.rfq.internal.RfqInputs.RfqCustomerLinkInput;
import com.efactory.hub.rfq.internal.RfqInputs.RfqDetailsInput;
import com.efactory.hub.rfq.internal.RfqInputs.RfqEngineerInput;
import com.efactory.hub.rfq.internal.RfqInputs.RfqPartInput;
import com.efactory.hub.rfq.internal.RfqViews.RfqCustomerChoice;
import com.efactory.hub.rfq.internal.RfqViews.RfqDetail;
import com.efactory.hub.rfq.internal.RfqViews.RfqEngineerChoice;
import com.efactory.hub.rfq.internal.RfqViews.RfqSummary;
import com.efactory.hub.rfq.internal.RfqViews.PartChoiceFieldView;
import com.efactory.hub.iam.Caller;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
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

/** Enquiries and RFQs (EP-14). Customers see only their own company's; staff need rfq:view. */
@Tag(name = "RFQs")
@RestController
class RfqController {

    private static final String RFQS = ApiPaths.V1 + "/rfqs";
    private static final String RFQ = RFQS + "/{id}";

    private final RfqService rfqs;
    private final PartSelections selections;

    RfqController(RfqService rfqs, PartSelections selections) {
        this.rfqs = rfqs;
        this.selections = selections;
    }

    @Operation(operationId = "listPartSelections", summary = "The configured part selections (material, process "
            + "…) and their options, for the part form and Settings (customers and staff; D-67)")
    @GetMapping(RFQS + "/part-selections")
    List<PartChoiceFieldView> partSelections() {
        if (!RfqRules.isCustomer() && !Caller.isStaff()) {
            throw Caller.forbidden();
        }
        return selections.catalogue();
    }

    @Operation(operationId = "listMyRfqs", summary = "My company's RFQs and enquiries, newest first")
    @GetMapping(RFQS + "/mine")
    List<RfqSummary> mine() {
        return rfqs.mine();
    }

    @Operation(operationId = "createRfq", summary = "Start a draft RFQ (customer). Refused until KYC, NDA and MSA "
            + "are done: KYC_NOT_VERIFIED, AGREEMENTS_NOT_SIGNED, AGREEMENT_EXPIRED or ACCOUNT_NOT_ACTIVE (409)")
    @PostMapping(RFQS)
    @ResponseStatus(HttpStatus.CREATED)
    RfqDetail create() {
        return rfqs.createDraft();
    }

    @Operation(operationId = "listRfqs", summary = "Enquiries and RFQs for the back office, newest first")
    @GetMapping(RFQS)
    List<RfqSummary> list(@RequestParam(required = false) RfqStatus status,
            @Parameter(description = "Free text: Lead Number, title, company, GSTIN, contact name, email or mobile")
            @RequestParam(required = false) String q,
            @Parameter(description = "Only RFQs where I am the engineer or the Sales owner")
            @RequestParam(defaultValue = "false") boolean mine) {
        return rfqs.list(status, q, mine);
    }

    @Operation(operationId = "createEnquiry", summary = "Capture an enquiry for a client (Sales); gets a Lead Number")
    @PostMapping(RFQS + "/enquiries")
    @ResponseStatus(HttpStatus.CREATED)
    RfqDetail createEnquiry(@Valid @RequestBody EnquiryInput input) {
        return rfqs.createEnquiry(input);
    }

    @Operation(operationId = "listRfqEngineers", summary = "Engineers with their number of RFQs in review")
    @GetMapping(RFQS + "/engineers")
    List<RfqEngineerChoice> engineers() {
        return rfqs.engineers();
    }

    @Operation(operationId = "searchRfqCustomers", summary = "Customers to link an enquiry to")
    @GetMapping(RFQS + "/customer-choices")
    List<RfqCustomerChoice> customerChoices(@RequestParam(required = false) String q) {
        return rfqs.customerChoices(q);
    }

    @Operation(operationId = "getRfq", summary = "An RFQ with parts, revisions, files, history and allowed actions")
    @GetMapping(RFQ)
    RfqDetail detail(@PathVariable UUID id) {
        return rfqs.detail(id);
    }

    @Operation(operationId = "deleteRfqDraft", summary = "Delete a draft RFQ (customer)")
    @DeleteMapping(RFQ)
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void delete(@PathVariable UUID id) {
        rfqs.deleteDraft(id);
    }

    @Operation(operationId = "saveRfqDetails", summary = "Title, requirements and optional PO")
    @PutMapping(RFQ + "/details")
    RfqDetail saveDetails(@PathVariable UUID id, @Valid @RequestBody RfqDetailsInput input) {
        return rfqs.saveDetails(id, input);
    }

    @Operation(operationId = "saveRfqClient", summary = "Client details of a Sales enquiry")
    @PutMapping(RFQ + "/client")
    RfqDetail saveClient(@PathVariable UUID id, @Valid @RequestBody RfqClientInput input) {
        return rfqs.saveClient(id, input);
    }

    @Operation(operationId = "linkRfqCustomer", summary = "Link a Sales enquiry to the client's customer account")
    @PutMapping(RFQ + "/customer")
    RfqDetail linkCustomer(@PathVariable UUID id, @RequestBody RfqCustomerLinkInput input) {
        return rfqs.linkCustomer(id, input.customerId());
    }

    @Operation(operationId = "assignRfqEngineer", summary = "Assign the reviewing engineer")
    @PutMapping(RFQ + "/engineer")
    RfqDetail assignEngineer(@PathVariable UUID id, @Valid @RequestBody RfqEngineerInput input) {
        return rfqs.assignEngineer(id, input.userId());
    }

    @Operation(operationId = "addRfqPart", summary = "Add a part (in engineering this is a change to the RFQ)")
    @PostMapping(RFQ + "/parts")
    RfqDetail addPart(@PathVariable UUID id, @Valid @RequestBody RfqPartInput input) {
        return rfqs.addPart(id, input);
    }

    @Operation(operationId = "updateRfqPart", summary = "Edit a part in place, before engineering")
    @PutMapping(RFQ + "/parts/{partId}")
    RfqDetail updatePart(@PathVariable UUID id, @PathVariable UUID partId, @Valid @RequestBody RfqPartInput input) {
        return rfqs.updatePart(id, partId, input);
    }

    @Operation(operationId = "reviseRfqPart", summary = "A new revision of a part in engineering, with a change note")
    @PostMapping(RFQ + "/parts/{partId}/revisions")
    RfqDetail revisePart(@PathVariable UUID id, @PathVariable UUID partId,
            @Valid @RequestBody PartRevisionInput input) {
        return rfqs.revisePart(id, partId, input);
    }

    @Operation(operationId = "removeRfqPart", summary = "Remove a part")
    @DeleteMapping(RFQ + "/parts/{partId}")
    RfqDetail removePart(@PathVariable UUID id, @PathVariable UUID partId) {
        return rfqs.removePart(id, partId);
    }

    @Operation(operationId = "performRfqAction", summary = "Submit, verify, return, resubmit, withdraw or archive")
    @PostMapping(RFQ + "/actions")
    RfqDetail act(@PathVariable UUID id, @Valid @RequestBody RfqActionInput input) {
        return rfqs.act(id, input.action().trim(), input.reason());
    }
}
