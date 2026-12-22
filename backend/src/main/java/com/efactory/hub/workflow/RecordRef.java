package com.efactory.hub.workflow;

import java.util.UUID;

/**
 * The record an action is performed on.
 *
 * @param id       record ID
 * @param tenantId customer or vendor company the record belongs to (for COMPANY actions)
 * @param label    what staff see in the task inbox, for example "LEAD-000012 Acme Gears"
 * @param link     web app path of the record's back office page, for tasks
 */
public record RecordRef(UUID id, UUID tenantId, String label, String link) {
}
