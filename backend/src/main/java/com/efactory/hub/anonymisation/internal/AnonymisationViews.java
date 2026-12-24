package com.efactory.hub.anonymisation.internal;

import com.efactory.hub.documents.FileInfo;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

/** Views and inputs of the anonymisation API (EP-15). Staff only. */
final class AnonymisationViews {

    private AnonymisationViews() {
    }

    @Schema(requiredProperties = {"page", "x", "y", "width", "height"})
    record AreaView(int page, double x, double y, double width, double height) {
    }

    /**
     * One original file and what was done with it.
     *
     * @param state       TO_DO, FLATTENED, CLEANED_UPLOAD or EXCLUDED
     * @param flattenable a PDF, JPEG or PNG the server can anonymise itself
     */
    @Schema(requiredProperties = {"partId", "partLabel", "partName", "revision", "kind", "file", "state",
            "flattenable", "masks"})
    record SourceView(UUID partId, String partLabel, String partName, int revision, String kind, FileInfo file,
            String state, boolean flattenable, FileInfo anonymised, AreaView titleBlock, List<AreaView> masks,
            String excludedReason) {
    }

    @Schema(requiredProperties = {"code", "label"})
    record AnonymisationChecklistItem(String code, String label) {
    }

    @Schema(requiredProperties = {"id", "releaseNo", "status", "checklist", "fileCount", "preparedAt",
            "outdated"})
    record ReleaseView(UUID id, int releaseNo, String status, List<String> checklist, int fileCount,
            String preparedBy, Instant preparedAt, String checkedBy, Instant checkedAt, String checkNote,
            Instant releasedAt, boolean outdated) {
    }

    /**
     * Anonymisation of one RFQ.
     *
     * @param released whether the current files are released to vendors (the gate passes)
     * @param missing  what stops a release now
     * @param canCheck the caller may approve or return the release awaiting its second check
     */
    @Schema(requiredProperties = {"rfqId", "inEngineering", "sources", "checklist", "releases", "released",
            "secondCheckRequired", "missing", "canAnonymise", "canRelease", "canCheck"})
    record AnonymisationView(UUID rfqId, String refNo, boolean inEngineering, List<SourceView> sources,
            List<AnonymisationChecklistItem> checklist, List<ReleaseView> releases, ReleaseView awaitingCheck,
            boolean released, boolean secondCheckRequired, List<String> missing, boolean canAnonymise,
            boolean canRelease, boolean canCheck) {
    }

    @Schema(requiredProperties = {"width", "height"})
    record PageSizeView(float width, float height) {
    }

    /** An area as fractions of the page from its top left; {@code page} counts from 1 (masks only). */
    @Schema(requiredProperties = {"x", "y", "width", "height"})
    record AreaInput(double x, double y, double width, double height, Integer page) {
    }

    record FlattenInput(@Valid AreaInput titleBlock, @NotNull @Size(max = 200) List<@Valid AreaInput> masks) {
    }

    record CleanedCopyInput(@NotNull UUID fileId) {
    }

    record ExcludeInput(@NotBlank @Size(max = 500) String reason) {
    }

    record ReleaseInput(@NotNull @Size(max = 20) List<@NotBlank String> checklist) {
    }

    record CheckDecisionInput(@Size(max = 2000) String note) {
    }

    @Schema(requiredProperties = {"secondCheckRequired"})
    record AnonymisationSettings(@NotNull Boolean secondCheckRequired) {
    }
}
