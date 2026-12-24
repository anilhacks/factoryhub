package com.efactory.hub.anonymisation.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** What was done with one original file of an RFQ so vendors can have it, or why they will not (FR-OR-04). */
@Entity
@Table(name = "anonymised_file", schema = "anon")
class AnonymisedFile extends AuditedEntity {

    enum Method { FLATTENED, CLEANED_UPLOAD, EXCLUDED }

    @Column(nullable = false, updatable = false)
    private UUID rfqId;

    @Column(nullable = false, updatable = false)
    private UUID sourceFileId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Method method;

    private UUID anonymisedFileId;
    private String titleBlock;
    private String masks;
    private String excludedReason;

    protected AnonymisedFile() {
    }

    AnonymisedFile(UUID rfqId, UUID sourceFileId) {
        this.rfqId = rfqId;
        this.sourceFileId = sourceFileId;
    }

    void flattened(UUID anonymisedFileId, String titleBlock, String masks) {
        this.method = Method.FLATTENED;
        this.anonymisedFileId = anonymisedFileId;
        this.titleBlock = titleBlock;
        this.masks = masks;
        this.excludedReason = null;
    }

    void cleaned(UUID anonymisedFileId) {
        this.method = Method.CLEANED_UPLOAD;
        this.anonymisedFileId = anonymisedFileId;
        this.titleBlock = null;
        this.masks = null;
        this.excludedReason = null;
    }

    void excluded(String reason) {
        this.method = Method.EXCLUDED;
        this.anonymisedFileId = null;
        this.titleBlock = null;
        this.masks = null;
        this.excludedReason = reason;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("sourceFileId", sourceFileId);
        view.put("method", method);
        view.put("anonymisedFileId", anonymisedFileId);
        view.put("titleBlock", titleBlock);
        view.put("masks", masks);
        view.put("excludedReason", excludedReason);
        return view;
    }

    UUID getRfqId() {
        return rfqId;
    }

    UUID getSourceFileId() {
        return sourceFileId;
    }

    Method getMethod() {
        return method;
    }

    UUID getAnonymisedFileId() {
        return anonymisedFileId;
    }

    String getTitleBlock() {
        return titleBlock;
    }

    String getMasks() {
        return masks;
    }

    String getExcludedReason() {
        return excludedReason;
    }
}
