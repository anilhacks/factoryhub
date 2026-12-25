package com.efactory.hub.quotation.internal;

import com.efactory.hub.quotation.internal.QuotationViews.NoQuoteInput;
import com.efactory.hub.quotation.internal.QuotationViews.RfqVendorPanel;
import com.efactory.hub.quotation.internal.QuotationViews.VendorDeclineInput;
import com.efactory.hub.quotation.internal.QuotationViews.VendorInviteInput;
import com.efactory.hub.quotation.internal.QuotationViews.VendorQuoteInput;
import com.efactory.hub.quotation.internal.QuotationViews.VendorRfqDetail;
import com.efactory.hub.quotation.internal.QuotationViews.VendorRfqSummary;
import com.efactory.hub.quotation.internal.QuotationViews.VendorSelectionsInput;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.ContentDisposition;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.UUID;

/**
 * Vendor RFQs (EP-17): the staff Vendors panel of an RFQ, and the vendor's own RFQs by Ref No.
 */
@Tag(name = "Vendor RFQs")
@RestController
class QuotationController {

    private static final String RFQ = ApiPaths.V1 + "/rfqs/{id}";
    private static final String VENDOR_RFQS = ApiPaths.V1 + "/vendor-rfqs";
    private static final String VENDOR_RFQ = VENDOR_RFQS + "/{refNo}";

    private final QuotationService staff;
    private final VendorRfqService vendor;

    QuotationController(QuotationService staff, VendorRfqService vendor) {
        this.staff = staff;
        this.vendor = vendor;
    }

    // ---- Staff ----------------------------------------------------------------------------------------

    @Operation(operationId = "getRfqVendorPanel", summary = "Vendor shortlist, invites, quotes and choices of an "
            + "RFQ (staff)")
    @GetMapping(RFQ + "/vendors")
    RfqVendorPanel panel(@PathVariable UUID id) {
        return staff.panel(id);
    }

    @Operation(operationId = "inviteRfqVendors", summary = "Send the RFQ to vendors with a quote due date, or send "
            + "it again. Refused until every part is reviewed and the anonymised drawings are released")
    @PostMapping(RFQ + "/vendor-invites")
    RfqVendorPanel invite(@PathVariable UUID id, @Valid @RequestBody VendorInviteInput input) {
        return staff.invite(id, input);
    }

    @Operation(operationId = "selectRfqVendors", summary = "Choose the vendor for each part from their quotes")
    @PutMapping(RFQ + "/vendor-selections")
    RfqVendorPanel select(@PathVariable UUID id, @Valid @RequestBody VendorSelectionsInput input) {
        return staff.select(id, input.parts());
    }

    @Operation(operationId = "noQuoteRfq", summary = "Close the RFQ as not quoted: the client and invited vendors "
            + "are told")
    @PostMapping(RFQ + "/no-quote")
    RfqVendorPanel noQuote(@PathVariable UUID id, @Valid @RequestBody NoQuoteInput input) {
        return staff.noQuote(id, input.reason());
    }

    // ---- Vendor ---------------------------------------------------------------------------------------

    @Operation(operationId = "listVendorRfqs", summary = "My company's RFQs, by Ref No., newest first")
    @GetMapping(VENDOR_RFQS)
    List<VendorRfqSummary> list() {
        return vendor.list();
    }

    @Operation(operationId = "getVendorRfq", summary = "One RFQ: parts, anonymised drawings and my quote")
    @GetMapping(VENDOR_RFQ)
    VendorRfqDetail detail(@PathVariable String refNo) {
        return vendor.detail(refNo);
    }

    @Operation(operationId = "submitVendorQuote", summary = "Submit or change my quote (price per unit in INR "
            + "excluding GST, lead time in days) until the due date; repeating the same request changes nothing")
    @PutMapping(VENDOR_RFQ + "/quote")
    VendorRfqDetail quote(@PathVariable String refNo, @Valid @RequestBody VendorQuoteInput input) {
        return vendor.quote(refNo, input);
    }

    @Operation(operationId = "declineVendorRfq", summary = "Decline to quote, with a reason")
    @PostMapping(VENDOR_RFQ + "/decline")
    VendorRfqDetail decline(@PathVariable String refNo, @Valid @RequestBody VendorDeclineInput input) {
        return vendor.decline(refNo, input.reason());
    }

    @Operation(operationId = "downloadVendorRfqFile", summary = "Download an anonymised drawing: PDFs and images "
            + "are watermarked with my Vendor ID and the time; every download is logged")
    @GetMapping(value = VENDOR_RFQ + "/files/{fileId}", produces = MediaType.APPLICATION_OCTET_STREAM_VALUE)
    ResponseEntity<byte[]> download(@PathVariable String refNo, @PathVariable UUID fileId,
            @RequestParam(defaultValue = "false") boolean inline) {
        VendorRfqService.Download file = vendor.download(refNo, fileId);
        ContentDisposition disposition = (inline ? ContentDisposition.inline() : ContentDisposition.attachment())
                .filename(file.fileName(), StandardCharsets.UTF_8).build();
        return ResponseEntity.ok().cacheControl(CacheControl.noStore())
                .header("Content-Disposition", disposition.toString())
                .contentType(MediaType.parseMediaType(file.contentType())).body(file.bytes());
    }
}
