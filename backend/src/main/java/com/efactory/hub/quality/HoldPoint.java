package com.efactory.hub.quality;

/** The hold points a QAP may have (FR-PS-14): raw material, in-process (semi-finished) and final inspection. */
public enum HoldPoint {
    RAW("Raw material"),
    IN_PROCESS("In-process"),
    FINAL("Final");

    private final String label;

    HoldPoint(String label) {
        this.label = label;
    }

    public String label() {
        return label;
    }
}
