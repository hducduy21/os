package com.orivo.OS.service.impl;

import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.PdfOverlayService;
import com.orivo.OS.service.PdfPlaceholderLocator;
import com.orivo.OS.service.SignOverlay;
import com.orivo.OS.service.SignedPdfStore;
import com.orivo.OS.service.StorageService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.awt.Color;
import java.io.IOException;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;

import static com.orivo.OS.service.OverlayPdfFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * Unit tests of {@link SignedPdfStoreImpl} with a mocked storage and real PDF components.
 *
 * @author Claude Code
 */
class SignedPdfStoreImplTest {

    private static final String KEY = "projects/1/contract.pdf";
    private static final String TARGET = "projects/1/contract/signed.pdf";

    private final StorageService storage = mock(StorageService.class);
    private final SignedPdfStoreImpl store = new SignedPdfStoreImpl(storage, new PdfPlaceholderLocator(),
            new PdfOverlayService(360, 120, 46));

    @Test
    void signAt_imageAndText_writesTheNewKeyOnceAndReturnsBothHashes() throws Exception {
        byte[] source = pdf("cus_sign_place", "orivo_sign_place", "sign_place");
        stored(source);

        SignedPdfStore.SignedPdf result = store.signAt(KEY, TARGET, withPlace(png(), "Đà Nẵng"), null);

        ArgumentCaptor<byte[]> written = ArgumentCaptor.forClass(byte[].class);
        verify(storage, times(1)).getObject(KEY);
        verify(storage, times(1)).putBytes(eq(TARGET), written.capture(), eq("application/pdf"));
        verify(storage, never()).putBytes(eq(KEY), any(), anyString());
        byte[] signed = written.getValue();
        assertThat(result.sourceSha256()).isEqualTo(sha256(source));
        assertThat(result.signedSha256()).isEqualTo(sha256(signed)).isNotEqualTo(result.sourceSha256());
        assertThat(text(signed)).contains("Đà Nẵng", "orivo_sign_place");
        assertThat(inkPixels(render(signed, 1f), 1f, 100, 680, 160, 695)).isPositive();
    }

    @Test
    void signAt_expectedSourceHashMatches_isSigned() throws Exception {
        byte[] source = pdf("orivo_sign_place");
        stored(source);

        store.signAt(KEY, TARGET, SignOverlay.image(png(), "orivo_sign_place"), sha256(source));

        verify(storage).putBytes(eq(TARGET), any(), eq("application/pdf"));
    }

    @Test
    void signAt_expectedSourceHashDiffers_isDocumentChangedAndNothingWritten() throws Exception {
        stored(pdf("orivo_sign_place"));

        assertThatThrownBy(() -> store.signAt(KEY, TARGET, SignOverlay.image(png(), "orivo_sign_place"),
                "0".repeat(64)))
                .isInstanceOfSatisfying(AppException.class,
                        e -> assertThat(e.getErrorCode()).isEqualTo(ErrorCode.DOCUMENT_CHANGED));

        verify(storage, never()).putBytes(anyString(), any(), anyString());
    }

    @Test
    void signAt_sameSourceAndTargetKey_isRefused() {
        assertThatThrownBy(() -> store.signAt(KEY, KEY, SignOverlay.image(png(), "orivo_sign_place"), null))
                .isInstanceOf(IllegalArgumentException.class);

        verifyNoInteractions(storage);
    }

    @Test
    void signAt_imageOnly_doesNotNeedSignPlace() throws IOException {
        stored(pdf("orivo_sign_place"));

        store.signAt(KEY, TARGET, SignOverlay.image(png(), "orivo_sign_place"), null);

        verify(storage).putBytes(eq(TARGET), any(), eq("application/pdf"));
    }

    @Test
    void signAt_missingImageToken_is422AndNothingWritten() throws IOException {
        stored(pdf("orivo_sign_place", "sign_place"));

        assertError(withPlace(png(), "Hanoi"), ErrorCode.SIGN_PLACEHOLDER_NOT_FOUND);
    }

    @Test
    void signAt_signPlaceOnlyInsideLongerTokens_is422AndNothingWritten() throws IOException {
        stored(pdf("cus_sign_place", "orivo_sign_place"));

        assertError(withPlace(png(), "Hanoi"), ErrorCode.SIGN_PLACEHOLDER_NOT_FOUND);
    }

    @Test
    void signAt_unprintableText_isInvalidSignPlaceAndNothingWritten() throws IOException {
        stored(pdf("cus_sign_place", "sign_place"));

        assertError(withPlace(png(), "東京"), ErrorCode.INVALID_SIGN_PLACE);
    }

    @Test
    void signAt_badImage_isSigningFailedAndNothingWritten() throws IOException {
        stored(pdf("cus_sign_place", "sign_place"));

        assertError(withPlace(new byte[]{1, 2, 3}, "Hanoi"), ErrorCode.CONTRACT_SIGNING_FAILED);
    }

    @Test
    void signAt_unreadablePdf_isSigningFailedAndNothingWritten() throws IOException {
        stored(new byte[]{1, 2, 3});

        assertError(withPlace(png(), "Hanoi"), ErrorCode.CONTRACT_SIGNING_FAILED);
    }

    @Test
    void signAt_missingObject_propagatesAndNothingWritten() throws IOException {
        when(storage.getObject(KEY)).thenThrow(new AppException(ErrorCode.STORAGE_OBJECT_NOT_FOUND));

        assertError(withPlace(png(), "Hanoi"), ErrorCode.STORAGE_OBJECT_NOT_FOUND);
    }

    @Test
    void signAt_placeTooWideForTheSpaceUpToTheLeftPageEdge_isInvalidSignPlaceAndNothingWritten()
            throws IOException {
        stored(pdfAt(30, "cus_sign_place", "sign_place"));

        // fits the 360 pt maximum but not the ~65 pt between the left page margin and the token end
        assertError(withPlace(png(), "W".repeat(30)), ErrorCode.INVALID_SIGN_PLACE);
    }

    @Test
    void signAt_longPlaceWithTokenNearTheRightEdge_isWrittenBecauseTheTextGrowsLeft() throws IOException {
        stored(pdfAt(500, "cus_sign_place", "sign_place"));

        store.signAt(KEY, TARGET, withPlace(png(), "W".repeat(30)), null);

        verify(storage).putBytes(eq(TARGET), any(), eq("application/pdf"));
    }

    private void stored(byte[] pdf) {
        when(storage.getObject(KEY)).thenReturn(new StorageService.StoredObject(pdf, "application/pdf"));
    }

    private static String sha256(byte[] content) throws NoSuchAlgorithmException {
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(content));
    }

    private static byte[] png() throws IOException {
        return com.orivo.OS.service.OverlayPdfFixtures.png(240, 92, Color.BLUE);
    }

    private static SignOverlay withPlace(byte[] png, String place) {
        return new SignOverlay(png, "cus_sign_place", new SignOverlay.TextOverlay("sign_place", place));
    }

    private void assertError(SignOverlay overlay, ErrorCode code) {
        assertThatThrownBy(() -> store.signAt(KEY, TARGET, overlay, null))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(code);
        verify(storage, never()).putBytes(anyString(), any(), anyString());
    }
}
