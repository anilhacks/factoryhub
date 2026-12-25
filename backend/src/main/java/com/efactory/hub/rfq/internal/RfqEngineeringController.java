package com.efactory.hub.rfq.internal;

import com.efactory.hub.rfq.internal.RfqInputs.PartReviewInput;
import com.efactory.hub.rfq.internal.RfqInputs.QueryInput;
import com.efactory.hub.rfq.internal.RfqInputs.QueryMessageInput;
import com.efactory.hub.rfq.internal.RfqViews.RfqDetail;
import com.efactory.hub.rfq.internal.RfqViews.RfqPageSize;
import com.efactory.hub.rfq.internal.RfqViews.RfqQueries;
import com.efactory.hub.rfq.internal.RfqViews.RfqQueryMetrics;
import com.efactory.hub.rfq.internal.RfqViews.RfqSkillChoice;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/**
 * Engineering review and queries (EP-16). Part reviews are staff-only; query threads are between factoryHub
 * and the customer, never vendors.
 */
@Tag(name = "RFQ engineering")
@RestController
class RfqEngineeringController {

    private static final String RFQS = ApiPaths.V1 + "/rfqs";
    private static final String RFQ = RFQS + "/{id}";
    private static final String QUERY = RFQ + "/queries/{queryId}";

    private final RfqEngineeringService service;

    RfqEngineeringController(RfqEngineeringService service) {
        this.service = service;
    }

    @Operation(operationId = "listRfqSkillTags", summary = "Skills an engineer may require of a part's vendor")
    @GetMapping(RFQS + "/skill-tags")
    List<RfqSkillChoice> skillTags() {
        return service.skillTags();
    }

    @Operation(operationId = "reviewRfqPart", summary = "Record the engineer's review of a part: feasibility, DFM "
            + "notes, required skills and the description vendors read (rfq:engineer)")
    @PutMapping(RFQ + "/parts/{partId}/review")
    RfqDetail review(@PathVariable UUID id, @PathVariable UUID partId, @Valid @RequestBody PartReviewInput input) {
        return service.review(id, partId, input);
    }

    @Operation(operationId = "listRfqQueries", summary = "Query threads of an RFQ with counts and response times")
    @GetMapping(RFQ + "/queries")
    RfqQueries queries(@PathVariable UUID id) {
        return service.queries(id);
    }

    @Operation(operationId = "raiseRfqQuery", summary = "Start a query thread on the RFQ or one part; the RFQ "
            + "shows Queries open while any thread is open")
    @PostMapping(RFQ + "/queries")
    @ResponseStatus(HttpStatus.CREATED)
    RfqQueries raise(@PathVariable UUID id, @Valid @RequestBody QueryInput input) {
        return service.raise(id, input);
    }

    @Operation(operationId = "replyRfqQuery", summary = "Reply in a query thread, optionally with an attachment "
            + "and areas marked on a drawing")
    @PostMapping(QUERY + "/messages")
    RfqQueries reply(@PathVariable UUID id, @PathVariable UUID queryId,
            @Valid @RequestBody QueryMessageInput input) {
        return service.reply(id, queryId, input);
    }

    @Operation(operationId = "closeRfqQuery", summary = "Close a query thread (staff; or the customer for its own)")
    @PostMapping(QUERY + "/close")
    RfqQueries close(@PathVariable UUID id, @PathVariable UUID queryId) {
        return service.close(id, queryId);
    }

    @Operation(operationId = "reopenRfqQuery", summary = "Reopen a closed query thread (staff)")
    @PostMapping(QUERY + "/reopen")
    RfqQueries reopen(@PathVariable UUID id, @PathVariable UUID queryId) {
        return service.reopen(id, queryId);
    }

    @Operation(operationId = "getRfqQueryMetrics", summary = "Open and closed queries and response times per "
            + "engineer")
    @GetMapping(RFQS + "/query-metrics")
    List<RfqQueryMetrics> metrics() {
        return service.metrics();
    }

    @Operation(operationId = "getRfqFilePages", summary = "Page sizes of a PDF or image on the RFQ, in points")
    @GetMapping(RFQ + "/files/{fileId}/pages")
    List<RfqPageSize> pages(@PathVariable UUID id, @PathVariable UUID fileId) {
        return service.pages(id, fileId);
    }

    @Operation(operationId = "getRfqFilePageImage", summary = "A PNG of one page of a drawing on the RFQ, for "
            + "marking areas")
    @GetMapping(value = RFQ + "/files/{fileId}/pages/{page}/image", produces = MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<byte[]> pageImage(@PathVariable UUID id, @PathVariable UUID fileId, @PathVariable int page) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(service.page(id, fileId, page));
    }
}
