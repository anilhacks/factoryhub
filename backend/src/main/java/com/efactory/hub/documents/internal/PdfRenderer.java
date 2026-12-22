package com.efactory.hub.documents.internal;

import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;

import java.util.UUID;
import java.util.function.Function;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Renders template text to an A4 PDF (D-32). The text is plain: a line starting {@code # } is the
 * title, {@code ## } a heading, {@code - } a bullet; every other line is a paragraph, wrapped to the
 * page; an empty line adds space. A line {@code !image:<file ID> caption} places a photo when an image
 * loader is given (reports). Each page gets a footer naming the template version.
 */
final class PdfRenderer {

    private static final float MARGIN = 56;
    private static final float BODY_SIZE = 10.5f;
    private static final float HEADING_SIZE = 12;
    private static final float TITLE_SIZE = 16;
    private static final float FOOTER_SIZE = 8;
    private static final float IMAGE_MAX_WIDTH = 320;
    private static final float IMAGE_MAX_HEIGHT = 240;
    private static final float CAPTION_SIZE = 8.5f;

    private final PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
    private final PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);

    private final Function<UUID, byte[]> images;

    private PDDocument document;
    private PDPageContentStream stream;
    private float y;

    PdfRenderer() {
        this(null);
    }

    /** A renderer that places photos: {@code images} returns an image's bytes, or null if it cannot. */
    PdfRenderer(Function<UUID, byte[]> images) {
        this.images = images;
    }

    /** The PDF bytes of {@code text}; {@code footer} goes at the bottom of each page with the page number. */
    byte[] render(String text, String footer) {
        try (PDDocument pdf = new PDDocument()) {
            document = pdf;
            newPage();
            for (String raw : text.replace("\r", "").split("\n", -1)) {
                String line = raw.stripTrailing();
                if (line.isBlank()) {
                    y -= BODY_SIZE * 0.8f;
                } else if (line.startsWith("## ")) {
                    y -= 6;
                    paragraph(line.substring(3).trim(), bold, HEADING_SIZE, 0);
                    y -= 2;
                } else if (line.startsWith("# ")) {
                    paragraph(line.substring(2).trim(), bold, TITLE_SIZE, 0);
                    y -= 8;
                } else if (images != null && line.startsWith("!image:")) {
                    image(line.substring(7).trim());
                } else if (line.startsWith("- ")) {
                    paragraph("\u2022  " + line.substring(2).trim(), regular, BODY_SIZE, 14);
                } else {
                    paragraph(line.trim(), regular, BODY_SIZE, 0);
                }
            }
            stream.close();
            footers(footer);
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            pdf.save(out);
            return out.toByteArray();
        } catch (IOException failure) {
            throw new UncheckedIOException(failure);
        } finally {
            document = null;
            stream = null;
        }
    }

    private void paragraph(String text, PDType1Font font, float size, float indent) throws IOException {
        float width = PDRectangle.A4.getWidth() - 2 * MARGIN - indent;
        float leading = size * 1.4f;
        for (String line : wrap(printable(text, font), font, size, width)) {
            if (y - leading < MARGIN + 20) {
                stream.close();
                newPage();
            }
            y -= leading;
            stream.beginText();
            stream.setFont(font, size);
            stream.newLineAtOffset(MARGIN + indent, y);
            stream.showText(line);
            stream.endText();
        }
    }

    private void image(String spec) throws IOException {
        int space = spec.indexOf(' ');
        String id = space < 0 ? spec : spec.substring(0, space);
        String caption = space < 0 ? "" : spec.substring(space + 1).trim();
        byte[] bytes = null;
        try {
            bytes = images.apply(UUID.fromString(id));
        } catch (IllegalArgumentException notAnId) {
            // Shown as unavailable below.
        }
        if (bytes == null) {
            paragraph("[Photo not available] " + caption, regular, CAPTION_SIZE, 0);
            return;
        }
        PDImageXObject picture;
        try {
            picture = PDImageXObject.createFromByteArray(document, bytes, id);
        } catch (IOException | IllegalArgumentException unreadable) {
            paragraph("[Photo could not be read] " + caption, regular, CAPTION_SIZE, 0);
            return;
        }
        float scale = Math.min(1f, Math.min(IMAGE_MAX_WIDTH / picture.getWidth(), IMAGE_MAX_HEIGHT / picture.getHeight()));
        float width = picture.getWidth() * scale;
        float height = picture.getHeight() * scale;
        if (y - height - 24 < MARGIN + 20) {
            stream.close();
            newPage();
        }
        y -= height + 4;
        stream.drawImage(picture, MARGIN, y, width, height);
        if (!caption.isEmpty()) {
            paragraph(caption, regular, CAPTION_SIZE, 0);
        }
        y -= 6;
    }

    private void newPage() throws IOException {
        PDPage page = new PDPage(PDRectangle.A4);
        document.addPage(page);
        stream = new PDPageContentStream(document, page);
        y = PDRectangle.A4.getHeight() - MARGIN;
    }

    private void footers(String footer) throws IOException {
        int total = document.getNumberOfPages();
        for (int index = 0; index < total; index++) {
            PDPage page = document.getPage(index);
            try (PDPageContentStream out = new PDPageContentStream(document, page,
                    PDPageContentStream.AppendMode.APPEND, true)) {
                out.beginText();
                out.setFont(regular, FOOTER_SIZE);
                out.newLineAtOffset(MARGIN, MARGIN / 2);
                out.showText(printable(footer + "  \u00b7  Page " + (index + 1) + " of " + total, regular));
                out.endText();
            }
        }
    }

    private static List<String> wrap(String text, PDType1Font font, float size, float width) throws IOException {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : text.split(" ")) {
            String candidate = line.isEmpty() ? word : line + " " + word;
            if (font.getStringWidth(candidate) / 1000 * size <= width || line.isEmpty()) {
                line.setLength(0);
                line.append(candidate);
            } else {
                lines.add(line.toString());
                line.setLength(0);
                line.append(word);
            }
        }
        lines.add(line.toString());
        return lines;
    }

    /** The standard fonts cover Western European text only; anything else is replaced, never dropped silently. */
    private static String printable(String text, PDType1Font font) {
        StringBuilder out = new StringBuilder(text.length());
        text.codePoints().forEach(codePoint -> {
            String character = codePoint == '\u20b9' ? "Rs." : Character.toString(codePoint);
            if (codePoint == '\t') {
                character = "    ";
            }
            try {
                font.encode(character);
                out.append(character);
            } catch (IOException | IllegalArgumentException notInFont) {
                out.append('?');
            }
        });
        return out.toString();
    }
}
