package com.efactory.hub.anonymisation.internal;

import com.efactory.hub.shared.web.BusinessException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDDocumentInformation;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.graphics.image.LosslessFactory;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.BasicStroke;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Makes the anonymised copy of a PDF, JPEG or PNG drawing (FR-OR-04, D-41). Each page is rendered to an image,
 * masked areas are painted over, the title block is replaced with factoryHub's block and the Ref No., and a new
 * PDF is built from the images. The text, layers, annotations, attachments and metadata of the original do not
 * survive, so nothing under a mask can be recovered.
 */
@Component
class DrawingFlattener {

    static final Set<String> FLATTENABLE = Set.of("application/pdf", "image/jpeg", "image/png");

    /** Resolution of the anonymised copy: sharp enough for dimensions and tolerances. */
    private static final float DPI = 150;
    /** Pixels per page at most, to bound memory on A0 sheets (the resolution drops for larger pages). */
    private static final long MAX_PIXELS = 24_000_000L;
    private static final int MAX_PAGES = 40;
    /** Width of the page previews engineers mark areas on. */
    private static final int PREVIEW_WIDTH = 1100;

    record PageSize(float width, float height) {
    }

    /** A rendered page and its size in points. */
    private record Rendered(BufferedImage image, float width, float height) {
    }

    /**
     * @param stampLines lines written in the factoryHub title block, for example the Ref No. and part label
     * @param titleBlock area replaced on every page, or null to replace none
     * @param masks      areas painted over on one page each
     */
    byte[] flatten(byte[] source, String contentType, Area titleBlock, List<Area> masks, List<String> stampLines) {
        List<Rendered> pages = render(source, contentType);
        try (PDDocument out = new PDDocument()) {
            out.setDocumentInformation(new PDDocumentInformation());
            for (int index = 0; index < pages.size(); index++) {
                BufferedImage image = pages.get(index).image();
                int pageNumber = index + 1;
                Graphics2D graphics = image.createGraphics();
                try {
                    graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING,
                            RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                    graphics.setColor(Color.WHITE);
                    for (Area mask : masks) {
                        if (mask.page() == pageNumber) {
                            fill(graphics, image, mask);
                        }
                    }
                    if (titleBlock != null) {
                        List<String> lines = new ArrayList<>(stampLines);
                        lines.add("Sheet " + pageNumber + " of " + pages.size());
                        stamp(graphics, image, titleBlock, lines);
                    }
                } finally {
                    graphics.dispose();
                }
                PDPage page = new PDPage(new PDRectangle(pages.get(index).width(), pages.get(index).height()));
                out.addPage(page);
                PDImageXObject picture = LosslessFactory.createFromImage(out, image);
                try (PDPageContentStream content = new PDPageContentStream(out, page)) {
                    content.drawImage(picture, 0, 0, page.getMediaBox().getWidth(), page.getMediaBox().getHeight());
                }
            }
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            out.save(bytes);
            return bytes.toByteArray();
        } catch (IOException failure) {
            throw unreadable();
        }
    }

    /** Page sizes in points, for the area editor to keep each page's shape. */
    List<PageSize> pageSizes(byte[] source, String contentType) {
        if ("application/pdf".equals(contentType)) {
            try (PDDocument document = Loader.loadPDF(source)) {
                List<PageSize> sizes = new ArrayList<>();
                for (PDPage page : document.getPages()) {
                    PDRectangle box = page.getCropBox();
                    boolean turned = page.getRotation() % 180 != 0;
                    sizes.add(turned ? new PageSize(box.getHeight(), box.getWidth())
                            : new PageSize(box.getWidth(), box.getHeight()));
                }
                return sizes.subList(0, Math.min(sizes.size(), MAX_PAGES));
            } catch (IOException failure) {
                throw unreadable();
            }
        }
        BufferedImage image = readImage(source);
        return List.of(new PageSize(image.getWidth(), image.getHeight()));
    }

    /** One page as a PNG about {@value #PREVIEW_WIDTH} pixels wide, for marking areas. */
    byte[] preview(byte[] source, String contentType, int pageNumber) {
        BufferedImage image;
        if ("application/pdf".equals(contentType)) {
            try (PDDocument document = Loader.loadPDF(source)) {
                if (pageNumber < 1 || pageNumber > Math.min(document.getNumberOfPages(), MAX_PAGES)) {
                    throw new BusinessException("PAGE_NOT_FOUND", HttpStatus.NOT_FOUND, "No such page");
                }
                PDPage page = document.getPage(pageNumber - 1);
                boolean turned = page.getRotation() % 180 != 0;
                float widthPoints = turned ? page.getCropBox().getHeight() : page.getCropBox().getWidth();
                float dpi = Math.max(20, Math.min(200, PREVIEW_WIDTH / (widthPoints / 72f)));
                image = new PDFRenderer(document).renderImageWithDPI(pageNumber - 1, dpi, ImageType.RGB);
            } catch (IOException failure) {
                throw unreadable();
            }
        } else {
            if (pageNumber != 1) {
                throw new BusinessException("PAGE_NOT_FOUND", HttpStatus.NOT_FOUND, "No such page");
            }
            BufferedImage original = readImage(source);
            int width = Math.min(PREVIEW_WIDTH, original.getWidth());
            int height = Math.max(1, Math.round(original.getHeight() * (width / (float) original.getWidth())));
            image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BILINEAR);
            graphics.drawImage(original, 0, 0, width, height, Color.WHITE, null);
            graphics.dispose();
        }
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(image, "png", bytes);
            return bytes.toByteArray();
        } catch (IOException failure) {
            throw unreadable();
        }
    }

    private List<Rendered> render(byte[] source, String contentType) {
        if (!FLATTENABLE.contains(contentType)) {
            throw new BusinessException("NOT_FLATTENABLE", HttpStatus.BAD_REQUEST,
                    "Only PDF, JPG and PNG drawings are anonymised here; upload a cleaned copy of other files");
        }
        if ("application/pdf".equals(contentType)) {
            try (PDDocument document = Loader.loadPDF(source)) {
                if (document.getNumberOfPages() > MAX_PAGES) {
                    throw new BusinessException("TOO_MANY_PAGES", HttpStatus.BAD_REQUEST,
                            "The drawing has more than " + MAX_PAGES + " pages: split it into separate files");
                }
                PDFRenderer renderer = new PDFRenderer(document);
                List<Rendered> pages = new ArrayList<>();
                for (int index = 0; index < document.getNumberOfPages(); index++) {
                    PDRectangle box = document.getPage(index).getCropBox();
                    double pixels = (box.getWidth() / 72.0 * DPI) * (box.getHeight() / 72.0 * DPI);
                    float dpi = pixels > MAX_PIXELS ? (float) (DPI * Math.sqrt(MAX_PIXELS / pixels)) : DPI;
                    BufferedImage page = renderer.renderImageWithDPI(index, dpi, ImageType.RGB);
                    // The page keeps its size; a very large sheet just has fewer pixels per inch.
                    pages.add(new Rendered(page, page.getWidth() * 72f / dpi, page.getHeight() * 72f / dpi));
                }
                return pages;
            } catch (IOException failure) {
                throw unreadable();
            }
        }
        BufferedImage original = readImage(source);
        BufferedImage page = new BufferedImage(original.getWidth(), original.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = page.createGraphics();
        graphics.drawImage(original, 0, 0, Color.WHITE, null);
        graphics.dispose();
        // A photo or scan is taken as 150 dpi.
        return List.of(new Rendered(page, page.getWidth() * 72f / DPI, page.getHeight() * 72f / DPI));
    }

    private static void fill(Graphics2D graphics, BufferedImage image, Area area) {
        graphics.fillRect((int) Math.floor(area.x() * image.getWidth()), (int) Math.floor(area.y() * image.getHeight()),
                (int) Math.ceil(area.width() * image.getWidth()) + 1,
                (int) Math.ceil(area.height() * image.getHeight()) + 1);
    }

    private static void stamp(Graphics2D graphics, BufferedImage image, Area area, List<String> lines) {
        int x = (int) Math.floor(area.x() * image.getWidth());
        int y = (int) Math.floor(area.y() * image.getHeight());
        int width = (int) Math.ceil(area.width() * image.getWidth());
        int height = (int) Math.ceil(area.height() * image.getHeight());
        graphics.setColor(Color.WHITE);
        graphics.fillRect(x, y, width + 1, height + 1);
        graphics.setColor(Color.BLACK);
        int border = Math.max(2, Math.round(Math.min(width, height) / 120f));
        graphics.setStroke(new BasicStroke(border));
        graphics.drawRect(x + border, y + border, width - 2 * border, height - 2 * border);
        int padding = border * 4;
        int lineHeight = Math.max(8, (height - 2 * padding) / Math.max(1, lines.size()));
        int fontSize = (int) (lineHeight * 0.72);
        for (String line : lines) {
            fontSize = Math.min(fontSize, fitting(graphics, line, width - 2 * padding, fontSize));
        }
        for (int index = 0; index < lines.size(); index++) {
            graphics.setFont(new Font(Font.SANS_SERIF, index == 0 ? Font.BOLD : Font.PLAIN, fontSize));
            graphics.drawString(lines.get(index), x + padding, y + padding + lineHeight * index
                    + (int) (lineHeight * 0.78));
        }
    }

    private static int fitting(Graphics2D graphics, String text, int width, int size) {
        int fitted = size;
        while (fitted > 6 && graphics.getFontMetrics(new Font(Font.SANS_SERIF, Font.BOLD, fitted))
                .stringWidth(text) > width) {
            fitted--;
        }
        return fitted;
    }

    private static BufferedImage readImage(byte[] source) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(source));
            if (image == null) {
                throw unreadable();
            }
            if ((long) image.getWidth() * image.getHeight() > MAX_PIXELS * 2) {
                throw new BusinessException("IMAGE_TOO_LARGE", HttpStatus.BAD_REQUEST, "The image is too large");
            }
            return image;
        } catch (IOException failure) {
            throw unreadable();
        }
    }

    private static BusinessException unreadable() {
        return new BusinessException("DRAWING_UNREADABLE", HttpStatus.UNPROCESSABLE_CONTENT,
                "The drawing could not be read. Upload a cleaned copy instead");
    }
}
