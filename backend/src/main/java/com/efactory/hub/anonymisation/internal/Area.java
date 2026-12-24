package com.efactory.hub.anonymisation.internal;

import com.efactory.hub.shared.web.BusinessException;
import org.springframework.http.HttpStatus;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * A rectangle on a page, as fractions of the page from its top left (0..1), so it fits any rendering size.
 *
 * @param page page number from 1, or 0 for every page (the title block)
 */
record Area(int page, double x, double y, double width, double height) {

    private static final double SLACK = 0.0001;

    Area {
        if (!(x >= 0 && y >= 0 && width > 0.002 && height > 0.002 && x + width <= 1 + SLACK
                && y + height <= 1 + SLACK) || page < 0) {
            throw new BusinessException("AREA_INVALID", HttpStatus.BAD_REQUEST,
                    "An area must lie on the page and be larger than a dot");
        }
    }

    /** "x,y,w,h" */
    String format() {
        return String.format(Locale.ROOT, "%.5f,%.5f,%.5f,%.5f", x, y, width, height);
    }

    static Area parse(int page, String text) {
        String[] parts = text.split(",");
        return new Area(page, Double.parseDouble(parts[0]), Double.parseDouble(parts[1]),
                Double.parseDouble(parts[2]), Double.parseDouble(parts[3]));
    }

    /** "page:x,y,w,h;page:x,y,w,h" */
    static String formatAll(List<Area> areas) {
        return areas.isEmpty() ? null : String.join(";", areas.stream()
                .map(area -> area.page() + ":" + area.format()).toList());
    }

    static List<Area> parseAll(String text) {
        List<Area> areas = new ArrayList<>();
        if (text == null || text.isBlank()) {
            return areas;
        }
        for (String item : text.split(";")) {
            String[] pageAndArea = item.split(":", 2);
            areas.add(parse(Integer.parseInt(pageAndArea[0]), pageAndArea[1]));
        }
        return areas;
    }
}
