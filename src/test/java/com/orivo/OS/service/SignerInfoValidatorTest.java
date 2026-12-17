package com.orivo.OS.service;

import com.orivo.OS.dto.request.SignerInfoRequest;
import com.orivo.OS.entity.SignerInfo;
import com.orivo.OS.entity.enums.SignerIdType;
import com.orivo.OS.exception.ErrorCode;
import com.orivo.OS.exception.FieldValidationException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;

import java.util.function.BiConsumer;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.junit.jupiter.params.provider.Arguments.arguments;

/**
 * Unit tests of {@link SignerInfoValidator} (SD-epic-3 §13).
 *
 * @author Claude Code
 */
class SignerInfoValidatorTest {

    @Test
    void normalize_valid_trimsEveryField() {
        SignerInfo info = SignerInfoValidator.normalize(new SignerInfoRequest(" A ", " CCCD ",
                " 012345678901 ", " +84 901-234.567 ", " a@example.com ", " Ha Noi "));

        assertThat(info).isEqualTo(SignerInfo.builder().name("A").idType(SignerIdType.CCCD)
                .idNumber("012345678901").phone("+84 901-234.567").email("a@example.com").address("Ha Noi")
                .build());
    }

    @Test
    void normalize_maximumLengths_areAccepted() {
        SignerInfoRequest request = valid();
        request.setName("n".repeat(255));
        request.setIdType("OTHER");
        request.setIdNumber("1".repeat(50));
        request.setPhone("1".repeat(20));
        request.setEmail("a".repeat(243) + "@example.com");
        request.setAddress("a".repeat(500));

        assertThat(SignerInfoValidator.normalize(request).getIdType()).isEqualTo(SignerIdType.OTHER);
    }

    @ParameterizedTest
    @CsvSource({"PASSPORT, B12345", "PASSPORT, B12345678", "OTHER, X"})
    void normalize_validIdNumberPerType_isAccepted(String type, String number) {
        SignerInfoRequest request = valid();
        request.setIdType(type);
        request.setIdNumber(number);

        assertThat(SignerInfoValidator.normalize(request).getIdNumber()).isEqualTo(number);
    }

    static Stream<Object> invalidFields() {
        return Stream.of(
                invalid("name", SignerInfoRequest::setName, null),
                invalid("name", SignerInfoRequest::setName, "   "),
                invalid("name", SignerInfoRequest::setName, "n".repeat(256)),
                invalid("idType", SignerInfoRequest::setIdType, null),
                invalid("idType", SignerInfoRequest::setIdType, "cccd"),
                invalid("idNumber", SignerInfoRequest::setIdNumber, " "),
                invalid("idNumber", SignerInfoRequest::setIdNumber, "01234567890"),
                invalid("idNumber", SignerInfoRequest::setIdNumber, "0123456789012"),
                invalid("idNumber", SignerInfoRequest::setIdNumber, "01234567890A"),
                invalid("phone", SignerInfoRequest::setPhone, null),
                invalid("phone", SignerInfoRequest::setPhone, "1234567"),
                invalid("phone", SignerInfoRequest::setPhone, "1".repeat(21)),
                invalid("phone", SignerInfoRequest::setPhone, "09012abc67"),
                invalid("email", SignerInfoRequest::setEmail, null),
                invalid("email", SignerInfoRequest::setEmail, "a@example"),
                invalid("email", SignerInfoRequest::setEmail, "a..b@example.com"),
                invalid("email", SignerInfoRequest::setEmail, "a".repeat(244) + "@example.com"),
                invalid("address", SignerInfoRequest::setAddress, ""),
                invalid("address", SignerInfoRequest::setAddress, "a".repeat(501)));
    }

    @ParameterizedTest
    @MethodSource("invalidFields")
    void normalize_invalidField_reportsOnlyThatField(String field, BiConsumer<SignerInfoRequest, String> setter,
                                                     String value) {
        SignerInfoRequest request = valid();
        setter.accept(request, value);

        FieldValidationException error = error(request);

        assertThat(error.getErrorCode()).isEqualTo(ErrorCode.INVALID_SIGNER_INFO);
        assertThat(error.getFieldErrors()).containsOnlyKeys(field);
    }

    @ParameterizedTest
    @CsvSource({"PASSPORT, B1234", "PASSPORT, B123456789", "PASSPORT, B12-4567",
            "OTHER, 123456789012345678901234567890123456789012345678901"})
    void normalize_invalidIdNumberPerType_isRejectedWithoutEchoingIt(String type, String number) {
        SignerInfoRequest request = valid();
        request.setIdType(type);
        request.setIdNumber(number);

        FieldValidationException error = error(request);

        assertThat(error.getFieldErrors()).containsOnlyKeys("idNumber");
        assertThat(error.getFieldErrors().get("idNumber")).doesNotContain(number);
    }

    @Test
    void normalize_nullRequest_reportsEveryField() {
        assertThat(error(null).getFieldErrors())
                .containsOnlyKeys("name", "idType", "idNumber", "phone", "email", "address");
    }

    @Test
    void requestToString_hidesIdNumber() {
        assertThat(valid().toString()).doesNotContain("012345678901");
    }

    private static Object invalid(String field, BiConsumer<SignerInfoRequest, String> setter, String value) {
        return arguments(field, setter, value);
    }

    private static SignerInfoRequest valid() {
        return new SignerInfoRequest("A", "CCCD", "012345678901", "0901234567", "a@example.com", "Ha Noi");
    }

    private static FieldValidationException error(SignerInfoRequest request) {
        return catchThrowableOfType(FieldValidationException.class,
                () -> SignerInfoValidator.normalize(request));
    }
}
