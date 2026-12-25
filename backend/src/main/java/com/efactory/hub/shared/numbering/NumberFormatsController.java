package com.efactory.hub.shared.numbering;

import com.efactory.hub.shared.numbering.BusinessNumbers.NumberFormatView;
import com.efactory.hub.shared.security.CurrentActor;
import com.efactory.hub.shared.web.ApiPaths;
import com.efactory.hub.shared.web.BusinessException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * Read-only view of the number formats for Settings. Formats live in configuration
 * ({@code factoryhub.numbering.formats}) and change with a release, like the workflows.
 */
@Tag(name = "Settings")
@RestController
class NumberFormatsController {

    /** Staff audience, as issued in the token (iam's {@code Audience.FACTORY_HUB}); shared does not depend on iam. */
    private static final String STAFF = "FACTORY_HUB";

    private final BusinessNumbers numbers;

    NumberFormatsController(BusinessNumbers numbers) {
        this.numbers = numbers;
    }

    @Operation(operationId = "listNumberFormats",
            summary = "Number formats with the last number issued and the next one (staff, read-only)")
    @GetMapping(ApiPaths.V1 + "/settings/number-formats")
    List<NumberFormatView> list() {
        if (!CurrentActor.audience().filter(STAFF::equals).isPresent()) {
            throw new BusinessException("FORBIDDEN", HttpStatus.FORBIDDEN, "You are not allowed to do this");
        }
        return numbers.formats();
    }
}
