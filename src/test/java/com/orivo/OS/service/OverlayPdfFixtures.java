package com.orivo.OS.service;

import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.rendering.ImageType;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.pdfbox.text.PDFTextStripper;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * In-memory PDF/PNG fixtures for the overlay tests (A4 pages, DejaVu Serif 10.5 pt like the template).
 *
 * @author Claude Code
 */
public final class OverlayPdfFixtures {

    private OverlayPdfFixtures() {
    }

    /** One page; each token is written at x=100, the first at y=700 and the next ones 100 pt lower. */
    public static byte[] pdf(String... tokens) throws IOException {
        return pdfAt(100, tokens);
    }

    /** Like {@link #pdf(String...)} with the tokens starting at the given x. */
    public static byte[] pdfAt(float x, String... tokens) throws IOException {
        try (PDDocument document = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream();
             InputStream in = OverlayPdfFixtures.class.getClassLoader()
                     .getResourceAsStream(PdfOverlayService.FONT_RESOURCE)) {
            PDFont font = PDType0Font.load(document, in, true);
            PDPage page = new PDPage(PDRectangle.A4);
            document.addPage(page);
            try (PDPageContentStream content = new PDPageContentStream(document, page)) {
                for (int i = 0; i < tokens.length; i++) {
                    content.beginText();
                    content.setFont(font, 10.5f);
                    content.newLineAtOffset(x, 700 - 100f * i);
                    content.showText(tokens[i]);
                    content.endText();
                }
            }
            document.save(out);
            return out.toByteArray();
        }
    }

    public static byte[] png(int width, int height, Color color) throws IOException {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = image.createGraphics();
        graphics.setColor(color);
        graphics.fillRect(0, 0, width, height);
        graphics.dispose();
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ImageIO.write(image, "png", out);
        return out.toByteArray();
    }

    /** Text in content-stream order, so overlaid text is not interleaved with the covered token. */
    public static String text(byte[] pdf) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFTextStripper().getText(document);
        }
    }

    /** First page rendered at the given scale (pixels per pt). */
    public static BufferedImage render(byte[] pdf, float scale) throws IOException {
        try (PDDocument document = Loader.loadPDF(pdf)) {
            return new PDFRenderer(document).renderImage(0, scale, ImageType.RGB);
        }
    }

    /** Number of non-white pixels in a rectangle given in PDF user space (origin bottom-left). */
    public static int inkPixels(BufferedImage page, float scale, float left, float bottom, float right, float top) {
        int count = 0;
        float pageHeight = PDRectangle.A4.getHeight();
        for (int px = (int) Math.ceil(left * scale); px < (int) (right * scale); px++) {
            for (int py = (int) Math.ceil((pageHeight - top) * scale); py < (int) ((pageHeight - bottom) * scale); py++) {
                if ((page.getRGB(px, py) & 0xFFFFFF) != 0xFFFFFF) {
                    count++;
                }
            }
        }
        return count;
    }
}
