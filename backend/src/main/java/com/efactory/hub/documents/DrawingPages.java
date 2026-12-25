package com.efactory.hub.documents;

import java.util.List;
import java.util.Set;

/**
 * Page images of a PDF, JPEG or PNG drawing, for marking areas on it: areas to mask when anonymising
 * (ST-15.2) and areas a query points at (ST-16.2). Works on bytes the caller has already read and may read.
 * Unreadable drawings fail with DRAWING_UNREADABLE (422), a missing page with PAGE_NOT_FOUND (404).
 */
public interface DrawingPages {

    /** Content types that have page images. */
    Set<String> PAGED = Set.of("application/pdf", "image/jpeg", "image/png");

    /** Pages read at most; drawings with more pages are split into files first. */
    int MAX_PAGES = 40;

    /** Page sizes in points (an image counts as one page, its size in pixels), at most {@link #MAX_PAGES}. */
    List<PageSize> sizes(byte[] source, String contentType);

    /** One page, numbered from 1, as a PNG about 1100 pixels wide. */
    byte[] preview(byte[] source, String contentType, int pageNumber);

    record PageSize(float width, float height) {
    }
}
