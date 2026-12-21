/**
 * Workflow engine module. Status machines, gates, approval levels, SLAs, escalations, task inbox.
 * <p>
 * PostgreSQL schema: wf. Other modules use only the public types in this package
 * or the events it publishes; sub-packages are internal.
 */
@ApplicationModule(displayName = "Workflow engine")
package com.efactory.hub.workflow;

import org.springframework.modulith.ApplicationModule;
