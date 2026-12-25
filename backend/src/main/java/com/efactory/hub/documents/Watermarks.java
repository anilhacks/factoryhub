package com.efactory.hub.documents;

import java.util.Set;

/**
 * Stamps a copy of a drawing for one recipient (ST-15.5): a light diagonal text across every page and a solid
 * line along the bottom edge, so a leaked copy shows whose it was. The input is not changed.
 */
public interface Watermarks {

    /** Content types that can be watermarked; other files (CAD models, DWG) are handed out as they are. */
    Set<String> STAMPABLE = Set.of("application/pdf", "image/jpeg", "image/png");

    /**
     * @param text one line in plain ASCII (other characters become "?"), for example "EFG-VND-0007 - 25-12-2026 10:42 IST"
     * @return the stamped copy, in the same content type
     */
    byte[] stamp(byte[] source, String contentType, String text);
}
