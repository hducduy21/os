package com.orivo.OS.service.impl;

import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.PdfOverlayService;
import com.orivo.OS.service.PdfOverlayService.PreparedText;
import com.orivo.OS.service.PdfPlaceholderLocator;
import com.orivo.OS.service.PdfPlaceholderLocator.PlaceholderPosition;
import com.orivo.OS.service.SignOverlay;
import com.orivo.OS.service.SignedPdfStore;
import com.orivo.OS.service.StorageService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.springframework.stereotype.Service;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.List;
import java.util.Map;

/**
 * Default {@link SignedPdfStore}: one {@code getObject}, one PDF load, all tokens located before
 * anything is drawn, one save and one {@code putBytes} to the new key (SD-epic-3 §20.2, §24.3).
 *
 * @author Claude Code
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class SignedPdfStoreImpl implements SignedPdfStore {

    private static final String PDF_CONTENT_TYPE = "application/pdf";

    private final StorageService storageService;
    private final PdfPlaceholderLocator placeholderLocator;
    private final PdfOverlayService overlayService;

    /**
     * {@inheritDoc}
     */
    @Override
    public SignedPdf signAt(String sourceKey, String targetKey, SignOverlay overlay, String expectedSourceSha256) {
        log.info("signAt - start: imageToken={}, text={}", overlay.imageToken(), overlay.textOverlay() != null);
        if (sourceKey.equals(targetKey)) {
            throw new IllegalArgumentException("the signed PDF needs its own key");
        }
        byte[] source = storageService.getObject(sourceKey).content();
        String sourceSha256 = sha256(source);
        if (expectedSourceSha256 != null && !expectedSourceSha256.equals(sourceSha256)) {
            log.warn("signAt - the stored PDF is not the expected one; nothing applied");
            throw new AppException(ErrorCode.DOCUMENT_CHANGED);
        }
        byte[] signed = render(source, overlay);
        storageService.putBytes(targetKey, signed, PDF_CONTENT_TYPE);
        log.info("signAt - end: bytes={}", signed.length);
        return new SignedPdf(sourceSha256, sha256(signed));
    }

    private static String sha256(byte[] content) {
        try {
            return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 is not available", e);
        }
    }

    private byte[] render(byte[] source, SignOverlay overlay) {
        try (PDDocument document = Loader.loadPDF(source)) {
            List<String> tokens = overlay.tokens();
            Map<String, PlaceholderPosition> positions = placeholderLocator.findFirstTokens(document, tokens);
            for (String token : tokens) {
                if (!positions.containsKey(token)) {
                    log.warn("render - placeholder '{}' not found; nothing applied", token);
                    throw new AppException(ErrorCode.SIGN_PLACEHOLDER_NOT_FOUND);
                }
            }
            PreparedText text = overlay.textOverlay() == null ? null
                    : overlayService.prepareText(document, overlay.textOverlay().text(),
                            positions.get(overlay.textOverlay().token()));
            overlayService.drawImage(document, positions.get(overlay.imageToken()), overlay.png());
            if (text != null) {
                overlayService.drawText(document, positions.get(overlay.textOverlay().token()), text);
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream(source.length + 64 * 1024);
            document.save(out);
            return out.toByteArray();
        } catch (IOException e) {
            log.error("render - failed to read or write the PDF", e);
            throw new AppException(ErrorCode.CONTRACT_SIGNING_FAILED, e);
        }
    }
}
