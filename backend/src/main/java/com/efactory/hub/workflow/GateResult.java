package com.efactory.hub.workflow;

import java.util.List;

/**
 * Outcome of a gate check.
 *
 * @param code    stable problem code when the gate fails, for example KYC_NOT_COMPLETE
 * @param message why it failed, for the user
 * @param missing items still missing, if the gate can list them
 */
public record GateResult(boolean passed, String code, String message, List<String> missing) {

    public GateResult {
        missing = missing == null ? List.of() : List.copyOf(missing);
    }

    public static GateResult pass() {
        return new GateResult(true, null, null, List.of());
    }

    public static GateResult fail(String code, String message) {
        return new GateResult(false, code, message, List.of());
    }

    public static GateResult fail(String code, String message, List<String> missing) {
        return new GateResult(false, code, message, missing);
    }
}
