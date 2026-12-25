package com.efactory.hub.quality.internal;

/**
 * Where a hold point is inspected (FR-CF-04): the eFactory Hub by default; a third-party agency (TPIA, by name
 * until O-06 is decided); or the production site, only with a recorded reason. The client sees the code, never
 * whose site it is.
 */
enum Location { HUB, TPIA, PRODUCTION_SITE }
