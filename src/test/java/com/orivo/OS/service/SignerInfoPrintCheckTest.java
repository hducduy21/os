package com.orivo.OS.service;

import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.entry;
import static org.assertj.core.api.InstanceOfAssertFactories.type;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Unit tests of {@link SignerInfoPrintCheck}.
 *
 * @author Claude Code
 */
@ExtendWith(MockitoExtension.class)
class SignerInfoPrintCheckTest {

    @Mock
    private PdfOverlayService pdfOverlayService;
    @InjectMocks
    private SignerInfoPrintCheck check;

    @Test
    void requirePrintable_printableValues_passesAndTreatsLineBreaksAsSpaces() {
        when(pdfOverlayService.canRender(anyString())).thenReturn(true);
        SignerInfo signer = SignerInfo.builder().name("John Smith").idNumber("X123").address("1 Main St\r\n\tTown")
                .build();

        assertThatCode(() -> check.requirePrintable(signer)).doesNotThrowAnyException();

        verify(pdfOverlayService).canRender("1 Main St   Town");
    }

    @Test
    void requirePrintable_reportsEveryUnprintableFieldWithoutEchoingValues() {
        when(pdfOverlayService.canRender(anyString())).thenReturn(false);
        SignerInfo signer = SignerInfo.builder().name("山田太郎").idNumber("番号").address("東京").build();

        assertThatThrownBy(() -> check.requirePrintable(signer))
                .asInstanceOf(type(FieldValidationException.class))
                .satisfies(e -> {
                    org.assertj.core.api.Assertions.assertThat(e.getErrorCode())
                            .isEqualTo(ErrorCode.INVALID_SIGNER_INFO);
                    org.assertj.core.api.Assertions.assertThat(e.getFieldErrors()).containsOnly(
                            entry(SignerInfoValidator.NAME_FIELD, SignerInfoPrintCheck.REASON),
                            entry(SignerInfoValidator.ID_NUMBER_FIELD, SignerInfoPrintCheck.REASON),
                            entry(SignerInfoValidator.ADDRESS_FIELD, SignerInfoPrintCheck.REASON));
                });
    }

    @Test
    void requirePrintable_missingValuesAreNotChecked() {
        check.requirePrintable(new SignerInfo());

        verifyNoInteractions(pdfOverlayService);
    }

    /** The real overlay font: Latin with diacritics is fine, Japanese is not. */
    @Test
    void requirePrintable_withTheRealFont_acceptsVietnameseAndRejectsCjk() {
        SignerInfoPrintCheck real = new SignerInfoPrintCheck(
                new PdfOverlayService(360, 100, 40));

        assertThatCode(() -> real.requirePrintable(SignerInfo.builder().name("Nguyễn Thị Hồng Müller").build()))
                .doesNotThrowAnyException();
        assertThatThrownBy(() -> real.requirePrintable(SignerInfo.builder().name("山田").build()))
                .isInstanceOf(FieldValidationException.class);
    }
}
