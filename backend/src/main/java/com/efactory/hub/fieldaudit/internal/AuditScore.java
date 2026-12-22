package com.efactory.hub.fieldaudit.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Table;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/** The score, 0 to 5, an audit gave one checklist item (D-35). */
@Entity
@Table(name = "audit_score", schema = "field_audit")
class AuditScore extends AuditedEntity {

    @Column(nullable = false, updatable = false)
    private UUID auditId;

    @Column(nullable = false, updatable = false)
    private UUID itemId;

    private int score;
    private String note;
    private UUID photoFileId;

    protected AuditScore() {
    }

    AuditScore(UUID auditId, UUID itemId) {
        this.auditId = auditId;
        this.itemId = itemId;
    }

    void update(int score, String note, UUID photoFileId) {
        this.score = score;
        this.note = note;
        this.photoFileId = photoFileId;
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("itemId", itemId);
        view.put("score", score);
        view.put("note", note);
        view.put("photoFileId", photoFileId);
        return view;
    }

    UUID getAuditId() {
        return auditId;
    }

    UUID getItemId() {
        return itemId;
    }

    int getScore() {
        return score;
    }

    String getNote() {
        return note;
    }

    UUID getPhotoFileId() {
        return photoFileId;
    }
}
