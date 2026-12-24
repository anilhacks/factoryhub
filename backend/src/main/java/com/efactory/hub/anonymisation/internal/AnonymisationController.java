package com.efactory.hub.anonymisation.internal;

import com.efactory.hub.anonymisation.internal.AnonymisationViews.AnonymisationSettings;
import com.efactory.hub.anonymisation.internal.AnonymisationViews.AnonymisationView;
import com.efactory.hub.anonymisation.internal.AnonymisationViews.CheckDecisionInput;
import com.efactory.hub.anonymisation.internal.AnonymisationViews.CleanedCopyInput;
import com.efactory.hub.anonymisation.internal.AnonymisationViews.ExcludeInput;
import com.efactory.hub.anonymisation.internal.AnonymisationViews.FlattenInput;
import com.efactory.hub.anonymisation.internal.AnonymisationViews.PageSizeView;
import com.efactory.hub.anonymisation.internal.AnonymisationViews.ReleaseInput;
import com.efactory.hub.shared.web.ApiPaths;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

/** Anonymisation of an RFQ's drawings and their release to vendors (EP-15). Staff only. */
@Tag(name = "Anonymisation")
@RestController
class AnonymisationController {

    private static final String BASE = ApiPaths.V1 + "/rfqs/{id}/anonymisation";
    private static final String SOURCE = BASE + "/sources/{fileId}";

    private final AnonymisationService service;

    AnonymisationController(AnonymisationService service) {
        this.service = service;
    }

    @Operation(operationId = "getAnonymisation", summary = "The RFQ's original files, what was done with each, "
            + "its Ref No., releases and what stops a release")
    @GetMapping(BASE)
    AnonymisationView view(@PathVariable UUID id) {
        return service.view(id);
    }

    @Operation(operationId = "getSourcePages", summary = "Page sizes of a PDF or image, in points")
    @GetMapping(SOURCE + "/pages")
    List<PageSizeView> pages(@PathVariable UUID id, @PathVariable UUID fileId) {
        return service.pages(id, fileId);
    }

    @Operation(operationId = "getSourcePageImage", summary = "A PNG preview of one page, for marking areas")
    @GetMapping(value = SOURCE + "/pages/{page}/image", produces = MediaType.IMAGE_PNG_VALUE)
    ResponseEntity<byte[]> pageImage(@PathVariable UUID id, @PathVariable UUID fileId, @PathVariable int page) {
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).contentType(MediaType.IMAGE_PNG)
                .body(service.pagePreview(id, fileId, page));
    }

    @Operation(operationId = "flattenSource", summary = "Anonymise a PDF or image: cover the title block with "
            + "factoryHub's block and the Ref No., mask the marked areas and strip the metadata")
    @PostMapping(SOURCE + "/flatten")
    AnonymisationView flatten(@PathVariable UUID id, @PathVariable UUID fileId,
            @Valid @RequestBody FlattenInput input) {
        return service.flatten(id, fileId, input.titleBlock(), input.masks());
    }

    @Operation(operationId = "uploadCleanedCopy", summary = "Use an engineer's cleaned copy (purpose "
            + "ANONYMISATION_SOURCE) as the anonymised file")
    @PostMapping(SOURCE + "/cleaned")
    AnonymisationView cleaned(@PathVariable UUID id, @PathVariable UUID fileId,
            @Valid @RequestBody CleanedCopyInput input) {
        return service.cleanedCopy(id, fileId, input.fileId());
    }

    @Operation(operationId = "excludeSource", summary = "Keep a file from vendors, with the reason. Not for 2D "
            + "drawings")
    @PostMapping(SOURCE + "/exclude")
    AnonymisationView exclude(@PathVariable UUID id, @PathVariable UUID fileId,
            @Valid @RequestBody ExcludeInput input) {
        return service.exclude(id, fileId, input.reason());
    }

    @Operation(operationId = "resetSource", summary = "Start a file's anonymisation over")
    @DeleteMapping(SOURCE)
    AnonymisationView reset(@PathVariable UUID id, @PathVariable UUID fileId) {
        return service.reset(id, fileId);
    }

    @Operation(operationId = "releaseDrawings", summary = "Confirm the checklist and release the anonymised "
            + "files; waits for a second engineer's check when that setting is on")
    @PostMapping(BASE + "/release")
    AnonymisationView release(@PathVariable UUID id, @Valid @RequestBody ReleaseInput input) {
        return service.release(id, input.checklist());
    }

    @Operation(operationId = "approveRelease", summary = "Second check: release the drawings. Not by the "
            + "engineer who prepared them")
    @PostMapping(BASE + "/releases/{releaseId}/approve")
    AnonymisationView approve(@PathVariable UUID id, @PathVariable UUID releaseId,
            @Valid @RequestBody CheckDecisionInput input) {
        return service.approve(id, releaseId, input.note());
    }

    @Operation(operationId = "rejectRelease", summary = "Second check: return the release with what to fix")
    @PostMapping(BASE + "/releases/{releaseId}/reject")
    AnonymisationView reject(@PathVariable UUID id, @PathVariable UUID releaseId,
            @Valid @RequestBody CheckDecisionInput input) {
        return service.reject(id, releaseId, input.note());
    }

    @Operation(operationId = "getAnonymisationSettings", summary = "Whether releases need a second check")
    @GetMapping(ApiPaths.V1 + "/settings/anonymisation")
    AnonymisationSettings settings() {
        return new AnonymisationSettings(service.secondCheckRequired());
    }

    @Operation(operationId = "saveAnonymisationSettings", summary = "Turn the second check on or off "
            + "(masters:manage)")
    @PutMapping(ApiPaths.V1 + "/settings/anonymisation")
    AnonymisationSettings saveSettings(@Valid @RequestBody AnonymisationSettings input) {
        return new AnonymisationSettings(service.saveSecondCheckRequired(input.secondCheckRequired()));
    }
}
