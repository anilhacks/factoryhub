package com.efactory.hub.anonymisation.internal;

import com.efactory.hub.shared.persistence.AuditedEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import java.util.stream.Collectors;

/** A release of an RFQ's anonymised files to vendors, with its checklist and second check (ST-15.3). */
@Entity
@Table(name = "release", schema = "anon")
class Release extends AuditedEntity {

    enum Status { AWAITING_CHECK, RELEASED, REJECTED, WITHDRAWN }

    @Column(nullable = false, updatable = false)
    private UUID rfqId;

    @Column(nullable = false, updatable = false)
    private int releaseNo;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Status status;

    @Column(nullable = false, updatable = false)
    private String checklist;

    @Column(nullable = false, updatable = false)
    private String sourceFileIds;

    @Column(nullable = false, updatable = false)
    private UUID preparedBy;

    @Column(nullable = false, updatable = false)
    private Instant preparedAt;

    private UUID checkedBy;
    private Instant checkedAt;
    private String checkNote;
    private Instant releasedAt;

    protected Release() {
    }

    Release(UUID rfqId, int releaseNo, List<String> checklist, Set<UUID> sourceFileIds, UUID preparedBy,
            Instant preparedAt) {
        this.rfqId = rfqId;
        this.releaseNo = releaseNo;
        this.status = Status.AWAITING_CHECK;
        this.checklist = String.join(",", checklist);
        this.sourceFileIds = new TreeSet<>(sourceFileIds.stream().map(UUID::toString).toList()).stream()
                .collect(Collectors.joining(","));
        this.preparedBy = preparedBy;
        this.preparedAt = preparedAt;
    }

    void release(UUID checkedBy, Instant at, String note) {
        this.status = Status.RELEASED;
        this.checkedBy = checkedBy;
        this.checkedAt = checkedBy == null ? null : at;
        this.checkNote = note;
        this.releasedAt = at;
    }

    void reject(UUID checkedBy, Instant at, String note) {
        this.status = Status.REJECTED;
        this.checkedBy = checkedBy;
        this.checkedAt = at;
        this.checkNote = note;
    }

    void withdraw(String note) {
        this.status = Status.WITHDRAWN;
        this.checkNote = note;
    }

    Set<UUID> sourceFiles() {
        return sourceFileIds.isBlank() ? Set.of() : Arrays.stream(sourceFileIds.split(",")).map(UUID::fromString)
                .collect(Collectors.toSet());
    }

    List<String> checklistItems() {
        return checklist.isBlank() ? List.of() : List.of(checklist.split(","));
    }

    Map<String, Object> auditView() {
        Map<String, Object> view = new LinkedHashMap<>();
        view.put("releaseNo", releaseNo);
        view.put("status", status);
        view.put("checklist", checklist);
        view.put("sourceFileIds", sourceFileIds);
        view.put("preparedBy", preparedBy);
        view.put("checkedBy", checkedBy);
        view.put("checkNote", checkNote);
        view.put("releasedAt", releasedAt);
        return view;
    }

    UUID getRfqId() {
        return rfqId;
    }

    int getReleaseNo() {
        return releaseNo;
    }

    Status getStatus() {
        return status;
    }

    UUID getPreparedBy() {
        return preparedBy;
    }

    Instant getPreparedAt() {
        return preparedAt;
    }

    UUID getCheckedBy() {
        return checkedBy;
    }

    Instant getCheckedAt() {
        return checkedAt;
    }

    String getCheckNote() {
        return checkNote;
    }

    Instant getReleasedAt() {
        return releasedAt;
    }
}
