package com.orivo.OS.service;

import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.PdfPlaceholderLocator.PlaceholderPosition;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.PDPageContentStream.AppendMode;
import org.apache.pdfbox.pdmodel.common.PDRectangle;
import org.apache.pdfbox.pdmodel.font.PDFont;
import org.apache.pdfbox.pdmodel.font.PDType0Font;
import org.apache.pdfbox.pdmodel.graphics.image.PDImageXObject;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.awt.Color;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;

/**
 * Draws overlays on an open {@link PDDocument} at placeholder positions found by
 * {@link PdfPlaceholderLocator} (SD-epic-3 §12, §20.2):
 * <ul>
 *   <li>a signature PNG at a fixed size, centered on the token box (aspect ratio kept);</li>
 *   <li>a text (place of signing): a white filled rectangle over the token box (+1 pt) so the token
 *       never shows, then the text in black, DejaVu Serif (embedded subset, Unicode/Vietnamese),
 *       right-aligned so it ends at the right edge of the token text, on the token baseline (BUG-037:
 *       the template puts the right-aligned token just before the signature date, so a long place grows
 *       to the left instead of running into the date), 10.5 pt shrinking by 0.5 pt to fit the available
 *       width, minimum 6 pt. The available width is the smaller of
 *       {@code app.contract.sign-place.max-width} (default 360 pt) and the space from the left page edge
 *       plus {@value #PAGE_EDGE_MARGIN} pt to the token's right edge, so an accepted text never leaves the
 *       page (BUG-033).</li>
 * </ul>
 * The text may extend beyond the template's {@code sign_place} element (decision 2026-12-05: the
 * 76 pt element is not a limit; overlap with other text is allowed). Nothing here saves the document.
 *
 * @author Claude Code
 */
@Slf4j
@Component
public class PdfOverlayService {

    /** Classpath location of DejaVu Serif inside the jasperreports-fonts jar. */
    public static final String FONT_RESOURCE = "net/sf/jasperreports/fonts/dejavu/DejaVuSerif.ttf";
    /** Starting text size (template body size). */
    public static final float START_FONT_SIZE = 10.5f;
    /** Smallest text size before the text is rejected. */
    public static final float MIN_FONT_SIZE = 6f;
    /** Step used when shrinking the text. */
    public static final float FONT_SIZE_STEP = 0.5f;
    /** Space kept free between the text and the page edge (BUG-033). */
    public static final float PAGE_EDGE_MARGIN = 20f;
    /** Margin of the white box drawn over the token. */
    public static final float COVER_MARGIN = 1f;
    /** Share of the glyph height assumed below the baseline when covering the token. */
    private static final float DESCENT_RATIO = 0.3f;

    private final String fontResource;
    private final float maxTextWidth;
    private final float signatureWidth;
    private final float signatureHeight;
    private volatile byte[] fontBytes;

    /**
     * Creates the service.
     *
     * @param maxTextWidth    maximum text width in pt ({@code app.contract.sign-place.max-width})
     * @param signatureWidth  width of the signature box in pt ({@code app.contract.signature.width})
     * @param signatureHeight height of the signature box in pt ({@code app.contract.signature.height})
     */
    @Autowired
    public PdfOverlayService(@Value("${app.contract.sign-place.max-width:360}") float maxTextWidth,
                             @Value("${app.contract.signature.width:120}") float signatureWidth,
                             @Value("${app.contract.signature.height:46}") float signatureHeight) {
        this(FONT_RESOURCE, maxTextWidth, signatureWidth, signatureHeight);
    }

    /**
     * Creates the service with an explicit font resource (tests).
     *
     * @param fontResource    classpath location of the TrueType font
     * @param maxTextWidth    maximum text width in pt
     * @param signatureWidth  width of the signature box in pt
     * @param signatureHeight height of the signature box in pt
     */
    public PdfOverlayService(String fontResource, float maxTextWidth, float signatureWidth, float signatureHeight) {
        this.fontResource = fontResource;
        this.maxTextWidth = maxTextWidth;
        this.signatureWidth = signatureWidth;
        this.signatureHeight = signatureHeight;
    }

    /**
     * Text ready to be drawn: font loaded into the target document and the size that fits.
     *
     * @param text the text
     * @param font the font, loaded into the target document
     * @param size the font size in pt
     */
    public record PreparedText(String text, PDFont font, float size) {
    }

    /**
     * Tells whether every character of {@code text} can be printed with the overlay font
     * (used to validate the place of signing before any change, e.g. CJK/emoji are rejected).
     *
     * @param text the text
     * @return true if the font can encode the whole text
     * @throws AppException {@code CONTRACT_SIGNING_FAILED} if the font is not available
     */
    public boolean canRender(String text) {
        log.info("canRender - start");
        try (PDDocument scratch = new PDDocument()) {
            boolean ok = encodable(loadFont(scratch), text);
            log.info("canRender - end: renderable={}", ok);
            return ok;
        } catch (IOException e) {
            log.error("canRender - failed to load the overlay font", e);
            throw new AppException(ErrorCode.CONTRACT_SIGNING_FAILED, e);
        }
    }

    /**
     * Loads the font into {@code document} and picks the largest size (10.5 pt down to 6 pt in
     * 0.5 pt steps) at which {@code text} fits the configured maximum width.
     *
     * @param document the target document
     * @param text     the text
     * @return the prepared text
     * @throws AppException {@code INVALID_SIGN_PLACE} if the text cannot be encoded or is too wide
     *         at 6 pt; {@code CONTRACT_SIGNING_FAILED} if the font cannot be loaded
     */
    public PreparedText prepareText(PDDocument document, String text) {
        return prepareText(document, text, maxTextWidth);
    }

    /**
     * Like {@link #prepareText(PDDocument, String)}, but the text must also fit between the token x and
     * the right edge of the token's page minus {@link #PAGE_EDGE_MARGIN} (BUG-033), so the whole text
     * stays on the page.
     *
     * @param document the target document
     * @param text     the text
     * @param at       the position the text will be drawn at
     * @return the prepared text
     * @throws AppException {@code INVALID_SIGN_PLACE} if the text cannot be encoded or does not fit at
     *         6 pt; {@code CONTRACT_SIGNING_FAILED} if the font cannot be loaded
     */
    public PreparedText prepareText(PDDocument document, String text, PlaceholderPosition at) {
        PDRectangle box = document.getPage(at.pageIndex()).getCropBox();
        float available = availableWidthEndingAt(box.getLowerLeftX(), at.x() + at.width(), maxTextWidth);
        return prepareText(document, text, available);
    }

    /**
     * Width available to a right-aligned text that ends at {@code end} (BUG-037): the smaller of
     * {@code maxWidth} and the space from {@code pageLeft} plus {@link #PAGE_EDGE_MARGIN} to {@code end};
     * never negative.
     *
     * @param pageLeft x of the left page edge in pt
     * @param end      x where the text ends in pt
     * @param maxWidth configured maximum width in pt
     * @return the width in pt
     */
    public static float availableWidthEndingAt(float pageLeft, float end, float maxWidth) {
        return Math.max(0f, Math.min(maxWidth, end - pageLeft - PAGE_EDGE_MARGIN));
    }

    /**
     * X at which a text of {@code textWidth} starts so that it ends at the right edge of the token
     * (BUG-037).
     *
     * @param at        the token position
     * @param textWidth the width of the text in pt
     * @return the start x in pt
     */
    public static float rightAlignedX(PlaceholderPosition at, float textWidth) {
        return at.x() + at.width() - textWidth;
    }

    /**
     * Width available to a text that starts at {@code x}: the smaller of {@code maxWidth} and the space
     * up to {@code pageRight} minus {@link #PAGE_EDGE_MARGIN}; never negative.
     *
     * @param pageRight x of the right page edge in pt
     * @param x         x where the text starts in pt
     * @param maxWidth  configured maximum width in pt
     * @return the width in pt
     */
    public static float availableWidth(float pageRight, float x, float maxWidth) {
        return Math.max(0f, Math.min(maxWidth, pageRight - PAGE_EDGE_MARGIN - x));
    }

    private PreparedText prepareText(PDDocument document, String text, float widthLimit) {
        log.info("prepareText - start: length={}, widthLimit={}", text.length(), widthLimit);
        PDFont font;
        try {
            font = loadFont(document);
        } catch (IOException e) {
            log.error("prepareText - failed to load the overlay font", e);
            throw new AppException(ErrorCode.CONTRACT_SIGNING_FAILED, e);
        }
        if (!encodable(font, text)) {
            log.warn("prepareText - text contains characters the overlay font cannot print");
            throw new AppException(ErrorCode.INVALID_SIGN_PLACE);
        }
        float size;
        try {
            size = fitFontSize(font, text, widthLimit);
        } catch (IOException e) {
            throw new AppException(ErrorCode.CONTRACT_SIGNING_FAILED, e);
        }
        if (size < 0) {
            log.warn("prepareText - text wider than {} pt at {} pt", widthLimit, MIN_FONT_SIZE);
            throw new AppException(ErrorCode.INVALID_SIGN_PLACE);
        }
        log.info("prepareText - end: size={}", size);
        return new PreparedText(text, font, size);
    }

    /**
     * Returns the largest size from {@link #START_FONT_SIZE} down to {@link #MIN_FONT_SIZE}
     * (step {@link #FONT_SIZE_STEP}) at which the text is not wider than {@code maxWidth}.
     *
     * @param font     the font
     * @param text     the text (must be encodable by the font)
     * @param maxWidth the maximum width in pt
     * @return the size, or {@code -1} if the text is too wide even at the minimum size
     * @throws IOException if the font cannot measure the text
     */
    public static float fitFontSize(PDFont font, String text, float maxWidth) throws IOException {
        float units = font.getStringWidth(text);
        for (float size = START_FONT_SIZE; size >= MIN_FONT_SIZE; size -= FONT_SIZE_STEP) {
            if (units / 1000f * size <= maxWidth) {
                return size;
            }
        }
        return -1;
    }

    /**
     * Covers the token box with a white rectangle and writes the prepared text in black on the token
     * baseline, right-aligned to the token's right edge (BUG-037).
     *
     * @param document the document
     * @param at       the token position
     * @param prepared the text from {@link #prepareText(PDDocument, String)} on the same document
     * @throws IOException if the page content cannot be written
     */
    public void drawText(PDDocument document, PlaceholderPosition at, PreparedText prepared) throws IOException {
        log.info("drawText - start: page={}", at.pageIndex());
        PDPage page = document.getPage(at.pageIndex());
        float descent = at.height() * DESCENT_RATIO;
        try (PDPageContentStream content = new PDPageContentStream(document, page, AppendMode.APPEND, true, true)) {
            content.setNonStrokingColor(Color.WHITE);
            content.addRect(at.x() - COVER_MARGIN, at.y() - descent - COVER_MARGIN,
                    at.width() + 2 * COVER_MARGIN, at.height() + descent + 2 * COVER_MARGIN);
            content.fill();
            content.setNonStrokingColor(Color.BLACK);
            content.beginText();
            content.setFont(prepared.font(), prepared.size());
            float textWidth = prepared.font().getStringWidth(prepared.text()) / 1000f * prepared.size();
            content.newLineAtOffset(rightAlignedX(at, textWidth), at.y());
            content.showText(prepared.text());
            content.endText();
        }
        log.info("drawText - end");
    }

    /**
     * Draws the PNG inside a fixed box ({@code app.contract.signature.width x height}), scaled to
     * fit with its aspect ratio kept and centered on the token box.
     *
     * @param document the document
     * @param at       the token position
     * @param png      the PNG bytes
     * @throws AppException {@code CONTRACT_SIGNING_FAILED} if the image cannot be decoded or drawn
     */
    public void drawImage(PDDocument document, PlaceholderPosition at, byte[] png) {
        log.info("drawImage - start: page={}", at.pageIndex());
        try {
            PDImageXObject image = PDImageXObject.createFromByteArray(document, png, "signature");
            float scale = Math.min(signatureWidth / image.getWidth(), signatureHeight / image.getHeight());
            float width = image.getWidth() * scale;
            float height = image.getHeight() * scale;
            float centerX = at.x() + at.width() / 2f;
            float centerY = at.y() + at.height() / 2f;
            PDPage page = document.getPage(at.pageIndex());
            try (PDPageContentStream content = new PDPageContentStream(document, page, AppendMode.APPEND, true, true)) {
                content.drawImage(image, centerX - width / 2f, centerY - height / 2f, width, height);
            }
        } catch (IOException | IllegalArgumentException e) {
            log.error("drawImage - failed to draw the signature image", e);
            throw new AppException(ErrorCode.CONTRACT_SIGNING_FAILED, e);
        }
        log.info("drawImage - end");
    }

    private PDFont loadFont(PDDocument document) throws IOException {
        try (InputStream in = new ByteArrayInputStream(fontBytes())) {
            return PDType0Font.load(document, in, true);
        }
    }

    private byte[] fontBytes() throws IOException {
        byte[] bytes = fontBytes;
        if (bytes == null) {
            ClassLoader loader = PdfOverlayService.class.getClassLoader();
            try (InputStream in = loader.getResourceAsStream(fontResource)) {
                if (in == null) {
                    log.error("fontBytes - overlay font {} is not on the classpath", fontResource);
                    throw new AppException(ErrorCode.CONTRACT_SIGNING_FAILED);
                }
                bytes = in.readAllBytes();
            }
            fontBytes = bytes;
        }
        return bytes;
    }

    private static boolean encodable(PDFont font, String text) {
        try {
            font.encode(text);
            return true;
        } catch (IllegalArgumentException | IOException e) {
            return false;
        }
    }
}
