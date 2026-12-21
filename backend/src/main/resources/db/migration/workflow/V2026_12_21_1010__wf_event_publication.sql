-- Event outbox (Spring Modulith event publication registry, JDBC schema v2 for PostgreSQL).
-- Domain events are written here in the same transaction as the change that caused them,
-- then delivered to listeners and the queue, so events are never lost or sent for
-- rolled-back changes (architecture: "Inside one module").
-- Keep in step with spring-modulith-events-jdbc when upgrading Spring Modulith.

CREATE TABLE wf.event_publication
(
    id                     UUID                     NOT NULL,
    listener_id            TEXT                     NOT NULL,
    event_type             TEXT                     NOT NULL,
    serialized_event       TEXT                     NOT NULL,
    publication_date       TIMESTAMP WITH TIME ZONE NOT NULL,
    completion_date        TIMESTAMP WITH TIME ZONE,
    status                 TEXT,
    completion_attempts    INT,
    last_resubmission_date TIMESTAMP WITH TIME ZONE,
    PRIMARY KEY (id)
);

CREATE INDEX event_publication_serialized_event_hash_idx ON wf.event_publication USING hash (serialized_event);
CREATE INDEX event_publication_by_completion_date_idx ON wf.event_publication (completion_date);
