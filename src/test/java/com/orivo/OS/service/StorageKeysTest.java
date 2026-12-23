package com.orivo.OS.service;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of {@link StorageKeys}.
 *
 * @author Claude Code
 */
class StorageKeysTest {

    private static final UUID PROJECT = UUID.randomUUID();
    private static final UUID CR = UUID.randomUUID();
    private static final String UUID_REGEX = "[0-9a-f]{8}(-[0-9a-f]{4}){3}-[0-9a-f]{12}";

    @Test
    void projectReference_buildsUniqueKeyWithExtension() {
        String first = StorageKeys.projectReference(PROJECT, ".png");

        assertThat(first).matches("project/" + PROJECT + "/reference/" + UUID_REGEX + "\\.png");
        assertThat(StorageKeys.projectReference(PROJECT, ".png")).isNotEqualTo(first);
    }

    @ParameterizedTest
    @NullAndEmptySource
    @ValueSource(strings = {"png", ".", "./x", ".a/b", ".abcdefghijk"})
    void projectReference_unsafeOrMissingExtension_isDropped(String ext) {
        assertThat(StorageKeys.projectReference(PROJECT, ext))
                .matches("project/" + PROJECT + "/reference/" + UUID_REGEX);
    }

    @Test
    void projectContract_isNewOnEveryCall() {
        String first = StorageKeys.projectContract(PROJECT);

        assertThat(first).matches("project/" + PROJECT + "/contract/" + UUID_REGEX + "\\.pdf");
        assertThat(StorageKeys.projectContract(PROJECT)).isNotEqualTo(first);
    }

    @Test
    void changeRequestKeys_followTheLayout() {
        String root = "project/" + PROJECT + "/change-requests/" + CR + "/";

        assertThat(StorageKeys.changeRequestAttachment(PROJECT, CR, ".pdf"))
                .matches(root + "attachments/" + UUID_REGEX + "\\.pdf");
        String appendix = StorageKeys.changeRequestAppendix(PROJECT, CR);
        assertThat(appendix).matches(root + "appendix/" + UUID_REGEX + "\\.pdf");
        assertThat(StorageKeys.changeRequestAppendix(PROJECT, CR)).isNotEqualTo(appendix);
    }

    @Test
    void nullIds_areRejected() {
        assertThatThrownBy(() -> StorageKeys.projectReference(null, ".png"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StorageKeys.projectContract(null))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StorageKeys.changeRequestAttachment(PROJECT, null, ".png"))
                .isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> StorageKeys.changeRequestAppendix(null, CR))
                .isInstanceOf(IllegalArgumentException.class);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "NULL, ''",
            "'', ''",
            "noext, ''",
            "photo.png, .png",
            "archive.tar.GZ, .GZ",
            "a.abcdefghij, .abcdefghij",
            "a.abcdefghijk, ''",
            "trailing., ''",
            "x./../secret, ''",
            "x.p ng, ''"
    })
    void extensionOf_keepsOnlySafeExtensions(String filename, String expected) {
        assertThat(StorageKeys.extensionOf(filename)).isEqualTo(expected);
    }

    @ParameterizedTest
    @CsvSource(nullValues = "NULL", value = {
            "project/p/contract/contract.pdf, true",
            "projects/p/references/a.png, false",
            "contracts/p/contract.pdf, false",
            "users/avts/u.png, false",
            "NULL, false"
    })
    void isProjectAsset_matchesOnlyTheProjectPrefix(String key, boolean expected) {
        assertThat(StorageKeys.isProjectAsset(key)).isEqualTo(expected);
    }
}
