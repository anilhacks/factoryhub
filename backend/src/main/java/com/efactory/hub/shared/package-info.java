/**
 * Shared kernel used by every module: API path constants, RFC 9457 error handling and
 * other small building blocks. Holds no business rules and owns no schema.
 */
@ApplicationModule(displayName = "Shared kernel", type = ApplicationModule.Type.OPEN)
package com.efactory.hub.shared;

import org.springframework.modulith.ApplicationModule;
