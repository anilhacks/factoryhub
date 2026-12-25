package com.efactory.hub.rfq.internal;

import com.efactory.hub.shared.persistence.AssignedIdEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;

import java.time.Instant;
import java.util.UUID;

/** One message of a query thread; never changed once sent (ST-16.2). */
@Entity
@Table(name = "query_message", schema = "rfq")
class RfqQueryMessage extends AssignedIdEntity {

    @Column(nullable = false, updatable = false)
    private UUID queryId;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, updatable = false)
    private RfqQuery.Side side;

    @Column(updatable = false)
    private UUID authorId;

    @Column(nullable = false, updatable = false)
    private String body;

    @Column(updatable = false)
    private UUID attachmentFileId;

    @Column(updatable = false)
    private UUID markupFileId;

    @Column(updatable = false)
    private Integer markupPage;

    /** "x,y,w,h;x,y,w,h" as fractions of the page. */
    @Column(updatable = false)
    private String markupAreas;

    @Column(nullable = false, updatable = false)
    private Instant sentAt;

    protected RfqQueryMessage() {
    }

    RfqQueryMessage(UUID queryId, RfqQuery.Side side, UUID authorId, String body, UUID attachmentFileId,
            UUID markupFileId, Integer markupPage, String markupAreas, Instant sentAt) {
        this.queryId = queryId;
        this.side = side;
        this.authorId = authorId;
        this.body = body;
        this.attachmentFileId = attachmentFileId;
        this.markupFileId = markupFileId;
        this.markupPage = markupPage;
        this.markupAreas = markupAreas;
        this.sentAt = sentAt;
    }

    UUID getQueryId() {
        return queryId;
    }

    RfqQuery.Side getSide() {
        return side;
    }

    UUID getAuthorId() {
        return authorId;
    }

    String getBody() {
        return body;
    }

    UUID getAttachmentFileId() {
        return attachmentFileId;
    }

    UUID getMarkupFileId() {
        return markupFileId;
    }

    Integer getMarkupPage() {
        return markupPage;
    }

    String getMarkupAreas() {
        return markupAreas;
    }

    Instant getSentAt() {
        return sentAt;
    }
}
