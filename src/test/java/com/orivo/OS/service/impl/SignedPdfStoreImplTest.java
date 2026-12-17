package com.orivo.OS.service.impl;

import com.orivo.OS.exception.AppException;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.service.PdfOverlayService;
import com.orivo.OS.service.PdfPlaceholderLocator;
import com.orivo.OS.service.SignOverlay;
import com.orivo.OS.service.StorageService;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.awt.Color;
import java.io.IOException;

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

    private final StorageService storage = mock(StorageService.class);
    private final SignedPdfStoreImpl store = new SignedPdfStoreImpl(storage, new PdfPlaceholderLocator(),
            new PdfOverlayService(360, 120, 46));

    @Test
    void signAt_imageAndText_overwritesTheSameKeyOnce() throws IOException {
        stored(pdf("cus_sign_place", "orivo_sign_place", "sign_place"));

        byte[] signed = store.signAt(KEY, withPlace(png(), "Đà Nẵng"));

        ArgumentCaptor<byte[]> written = ArgumentCaptor.forClass(byte[].class);
        verify(storage, times(1)).getObject(KEY);
        verify(storage, times(1)).putBytes(eq(KEY), written.capture(), eq("application/pdf"));
        assertThat(written.getValue()).isEqualTo(signed);
        assertThat(text(signed)).contains("Đà Nẵng", "orivo_sign_place");
        assertThat(inkPixels(render(signed, 1f), 1f, 100, 680, 160, 695)).isPositive();
    }

    @Test
    void signAt_imageOnly_doesNotNeedSignPlace() throws IOException {
        stored(pdf("orivo_sign_place"));

        store.signAt(KEY, SignOverlay.image(png(), "orivo_sign_place"));

        verify(storage).putBytes(eq(KEY), any(), eq("application/pdf"));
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

        store.signAt(KEY, withPlace(png(), "W".repeat(30)));

        verify(storage).putBytes(eq(KEY), any(), eq("application/pdf"));
    }

    private void stored(byte[] pdf) {
        when(storage.getObject(KEY)).thenReturn(new StorageService.StoredObject(pdf, "application/pdf"));
    }

    private static byte[] png() throws IOException {
        return com.orivo.OS.service.OverlayPdfFixtures.png(240, 92, Color.BLUE);
    }

    private static SignOverlay withPlace(byte[] png, String place) {
        return new SignOverlay(png, "cus_sign_place", new SignOverlay.TextOverlay("sign_place", place));
    }

    private void assertError(SignOverlay overlay, ErrorCode code) {
        assertThatThrownBy(() -> store.signAt(KEY, overlay))
                .isInstanceOf(AppException.class)
                .extracting(e -> ((AppException) e).getErrorCode())
                .isEqualTo(code);
        verify(storage, never()).putBytes(anyString(), any(), anyString());
    }
}
