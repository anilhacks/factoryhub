package com.efactory.hub.documents.internal;

import com.efactory.hub.documents.DrawingPages;
import com.efactory.hub.documents.Watermarks;
import com.efactory.hub.shared.web.BusinessException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.apache.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.util.Matrix;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import javax.imageio.ImageIO;
import java.awt.AlphaComposite;
import java.awt.Color;
import java.awt.Font;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.geom.AffineTransform;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/** Page previews and watermarks of PDF, JPEG and PNG drawings (ST-15.2, ST-15.5, ST-16.2). */
@Component
class DrawingImaging implements DrawingPages, Watermarks {

    /** Width of the page previews areas are marked on. */
    private static final int PREVIEW_WIDTH = 1100;
    /** Pixels an image may have at most, to bound memory. */
    private static final long MAX_IMAGE_PIXELS = 48_000_000L;
    /** Opacity of the diagonal watermark: visible, but the drawing stays readable. */
    private static final float WATERMARK_ALPHA = 0.16f;

    @Override
    public List<PageSize> sizes(byte[] source, String contentType) {
        requirePaged(contentType);
        if ("application/pdf".equals(contentType)) {
            try (PDDocument document = Loader.loadPDF(source)) {
                List<PageSize> sizes = new ArrayList<>();
                for (PDPage page : document.getPages()) {
                    PDRectangle box = page.getCropBox();
                    boolean turned = page.getRotation() % 180 != 0;
                    sizes.add(turned ? new PageSize(box.getHeight(), box.getWidth())
                            : new PageSize(box.getWidth(), box.getHeight()));
                    if (sizes.size() == MAX_PAGES) {
                        break;
                    }
                }
                return sizes;
            } catch (IOException failure) {
                throw unreadable();
            }
        }
        BufferedImage image = readImage(source);
        return List.of(new PageSize(image.getWidth(), image.getHeight()));
    }

    @Override
    public byte[] preview(byte[] source, String contentType, int pageNumber) {
        requirePaged(contentType);
        BufferedImage image;
        if ("application/pdf".equals(contentType)) {
            try (PDDocument document = Loader.loadPDF(source)) {
                if (pageNumber < 1 || pageNumber > Math.min(document.getNumberOfPages(), MAX_PAGES)) {
                    throw noSuchPage();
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
                throw noSuchPage();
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
        return write(image, "png");
    }

    @Override
    public byte[] stamp(byte[] source, String contentType, String text) {
        if (!STAMPABLE.contains(contentType)) {
            throw new BusinessException("NOT_STAMPABLE", HttpStatus.BAD_REQUEST, "Only PDF, JPG and PNG files are "
                    + "watermarked");
        }
        String line = ascii(text);
        return "application/pdf".equals(contentType) ? stampPdf(source, line)
                : stampImage(source, line, "image/png".equals(contentType) ? "png" : "jpg");
    }

    private static byte[] stampPdf(byte[] source, String text) {
        try (PDDocument document = Loader.loadPDF(source)) {
            PDType1Font bold = new PDType1Font(Standard14Fonts.FontName.HELVETICA_BOLD);
            PDType1Font regular = new PDType1Font(Standard14Fonts.FontName.HELVETICA);
            PDExtendedGraphicsState light = new PDExtendedGraphicsState();
            light.setNonStrokingAlphaConstant(WATERMARK_ALPHA);
            for (PDPage page : document.getPages()) {
                PDRectangle box = page.getCropBox();
                float width = box.getWidth();
                float height = box.getHeight();
                try (PDPageContentStream content = new PDPageContentStream(document, page,
                        PDPageContentStream.AppendMode.APPEND, true, true)) {
                    // Three parallel lines across the diagonal, spaced apart so they never overlap.
                    double diagonal = Math.hypot(width, height);
                    float size = Math.max(14, Math.min(width, height) / 18f);
                    float textWidth = bold.getStringWidth(text) / 1000f * size;
                    if (textWidth > diagonal * 0.5) {
                        size = (float) (size * diagonal * 0.5 / textWidth);
                        textWidth = (float) (diagonal * 0.5);
                    }
                    double angle = Math.atan2(height, width);
                    float spacing = Math.min(width, height) * 0.22f;
                    content.saveGraphicsState();
                    content.setGraphicsStateParameters(light);
                    content.setNonStrokingColor(0.75f, 0.1f, 0.1f);
                    for (int line = -1; line <= 1; line++) {
                        float centreX = (float) (box.getLowerLeftX() + width / 2f - line * spacing * height / diagonal);
                        float centreY = (float) (box.getLowerLeftY() + height / 2f + line * spacing * width / diagonal);
                        content.beginText();
                        content.setFont(bold, size);
                        Matrix matrix = Matrix.getRotateInstance(angle, centreX, centreY);
                        matrix.translate(-textWidth / 2f, -size / 3f);
                        content.setTextMatrix(matrix);
                        content.showText(text);
                        content.endText();
                    }
                    content.restoreGraphicsState();
                    // A solid line along the bottom edge.
                    float footer = Math.max(6, Math.min(10, height / 90f));
                    content.setNonStrokingColor(1f, 1f, 1f);
                    content.addRect(box.getLowerLeftX(), box.getLowerLeftY(), width, footer * 1.8f);
                    content.fill();
                    content.setNonStrokingColor(0.1f, 0.1f, 0.1f);
                    content.beginText();
                    content.setFont(regular, footer);
                    content.newLineAtOffset(box.getLowerLeftX() + footer, box.getLowerLeftY() + footer * 0.5f);
                    content.showText("Confidential - issued by factoryHub to " + text
                            + " - do not share or copy");
                    content.endText();
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            document.save(out);
            return out.toByteArray();
        } catch (IOException failure) {
            throw unreadable();
        }
    }

    private static byte[] stampImage(byte[] source, String text, String format) {
        BufferedImage original = readImage(source);
        BufferedImage image = new BufferedImage(original.getWidth(), original.getHeight(), BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.drawImage(original, 0, 0, Color.WHITE, null);
        graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        int width = image.getWidth();
        int height = image.getHeight();
        double diagonal = Math.hypot(width, height);
        int size = Math.max(14, Math.min(width, height) / 18);
        Font font = new Font(Font.SANS_SERIF, Font.BOLD, size);
        int textWidth = graphics.getFontMetrics(font).stringWidth(text);
        if (textWidth > diagonal * 0.5) {
            font = font.deriveFont((float) (size * diagonal * 0.5 / textWidth));
            textWidth = graphics.getFontMetrics(font).stringWidth(text);
        }
        graphics.setFont(font);
        AffineTransform plain = graphics.getTransform();
        graphics.setComposite(AlphaComposite.getInstance(AlphaComposite.SRC_OVER, WATERMARK_ALPHA));
        graphics.setColor(new Color(190, 25, 25));
        double angle = -Math.atan2(height, width);
        double spacing = Math.min(width, height) * 0.22;
        for (int line = -1; line <= 1; line++) {
            // Parallel lines across the diagonal (y grows downwards here), spaced so they never overlap.
            double centreX = width / 2.0 + line * spacing * height / diagonal;
            double centreY = height / 2.0 + line * spacing * width / diagonal;
            graphics.setTransform(plain);
            graphics.rotate(angle, centreX, centreY);
            graphics.drawString(text, (float) (centreX - textWidth / 2.0), (float) (centreY + font.getSize2D() / 3.0));
        }
        graphics.setTransform(plain);
        graphics.setComposite(AlphaComposite.SrcOver);
        int footer = Math.max(10, Math.min(28, height / 70));
        graphics.setColor(Color.WHITE);
        graphics.fillRect(0, height - footer * 2, width, footer * 2);
        graphics.setColor(new Color(25, 25, 25));
        graphics.setFont(new Font(Font.SANS_SERIF, Font.PLAIN, footer));
        graphics.drawString("Confidential - issued by factoryHub to " + text + " - do not share or copy", footer,
                height - footer / 2 - 2);
        graphics.dispose();
        return write(image, format);
    }

    private static String ascii(String text) {
        StringBuilder out = new StringBuilder();
        text.codePoints().forEach(point -> out.append(point >= 32 && point < 127 ? (char) point : '?'));
        return out.toString();
    }

    private static void requirePaged(String contentType) {
        if (!PAGED.contains(contentType)) {
            throw new BusinessException("NO_PAGE_IMAGES", HttpStatus.BAD_REQUEST,
                    "Only PDF, JPG and PNG drawings have page images");
        }
    }

    private static byte[] write(BufferedImage image, String format) {
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream();
            ImageIO.write(image, format, bytes);
            return bytes.toByteArray();
        } catch (IOException failure) {
            throw unreadable();
        }
    }

    private static BufferedImage readImage(byte[] source) {
        try {
            BufferedImage image = ImageIO.read(new ByteArrayInputStream(source));
            if (image == null) {
                throw unreadable();
            }
            if ((long) image.getWidth() * image.getHeight() > MAX_IMAGE_PIXELS) {
                throw new BusinessException("IMAGE_TOO_LARGE", HttpStatus.BAD_REQUEST, "The image is too large");
            }
            return image;
        } catch (IOException failure) {
            throw unreadable();
        }
    }

    private static BusinessException noSuchPage() {
        return new BusinessException("PAGE_NOT_FOUND", HttpStatus.NOT_FOUND, "No such page");
    }

    private static BusinessException unreadable() {
        return new BusinessException("DRAWING_UNREADABLE", HttpStatus.UNPROCESSABLE_CONTENT,
                "The drawing could not be read");
    }
}
