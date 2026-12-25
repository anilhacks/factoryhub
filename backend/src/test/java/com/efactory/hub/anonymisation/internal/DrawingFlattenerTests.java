package com.efactory.hub.anonymisation.internal;

import com.efactory.hub.shared.web.BusinessException;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/** Masks must always land on the vendor copy: page 0 covers every page, an unknown page is refused. */
class DrawingFlattenerTests {

    private final DrawingFlattener flattener = new DrawingFlattener();

    @Test
    void aMaskOnPageZeroCoversEveryPage() throws IOException {
        byte[] flattened = flattener.flatten(blackPng(), "image/png", null,
                List.of(new Area(0, 0.1, 0.1, 0.4, 0.4)), List.of("EFG-REF-2026-00001"));
        try (PDDocument document = Loader.loadPDF(flattened)) {
            BufferedImage page = new PDFRenderer(document).renderImage(0);
            assertThat(new Color(page.getRGB(page.getWidth() / 4, page.getHeight() / 4))).isEqualTo(Color.WHITE);
            assertThat(new Color(page.getRGB(page.getWidth() * 3 / 4, page.getHeight() * 3 / 4))).isEqualTo(Color.BLACK);
        }
    }

    @Test
    void aMaskOnAPageTheDrawingDoesNotHaveIsRefused() {
        assertThatThrownBy(() -> flattener.flatten(blackPng(), "image/png", null,
                List.of(new Area(2, 0.1, 0.1, 0.4, 0.4)), List.of("EFG-REF-2026-00001")))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("page 2");
    }

    private static byte[] blackPng() throws IOException {
        BufferedImage image = new BufferedImage(400, 300, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(Color.BLACK);
        graphics.fillRect(0, 0, 400, 300);
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }
}
