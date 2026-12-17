package com.orivo.OS.service;

import com.orivo.OS.config.R2Properties;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Unit tests of {@link StorageBucketResolver}.
 *
 * @author Claude Code
 */
class StorageBucketResolverTest {

    @Test
    void bucketFor_everyStorageKeysOutput_isPrivate() {
        StorageBucketResolver resolver = new StorageBucketResolver(properties("pub", "priv"));
        UUID project = UUID.randomUUID();
        UUID cr = UUID.randomUUID();

        assertThat(List.of(
                StorageKeys.projectReference(project, ".png"),
                StorageKeys.projectContract(project),
                StorageKeys.changeRequestAttachment(project, cr, ".pdf"),
                StorageKeys.changeRequestAppendix(project, cr)))
                .allSatisfy(key -> assertThat(resolver.bucketFor(key)).isEqualTo("priv"));
    }

    @ParameterizedTest
    @ValueSource(strings = {"users/avts/1.png", "projects/1/references/a.png", "contracts/1/contract.pdf"})
    void bucketFor_avatarAndLegacyKeys_useExistingBucket(String key) {
        assertThat(new StorageBucketResolver(properties("pub", "priv")).bucketFor(key)).isEqualTo("pub");
    }

    @Test
    void bucketNames_areTrimmed() {
        StorageBucketResolver resolver = new StorageBucketResolver(properties(" pub ", " priv "));

        assertThat(resolver.bucketFor("users/a")).isEqualTo("pub");
        assertThat(resolver.bucketFor("project/a")).isEqualTo("priv");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void missingPrivateBucket_failsFast(String value) {
        assertThatThrownBy(() -> new StorageBucketResolver(properties("pub", value)))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("R2_PRIVATE_BUCKET");
    }

    @ParameterizedTest
    @NullSource
    @ValueSource(strings = {"", "   "})
    void missingExistingBucket_failsFast(String value) {
        assertThatThrownBy(() -> new StorageBucketResolver(properties(value, "priv")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("R2_BUCKET");
    }

    @Test
    void sameBucketTwice_failsFast() {
        assertThatThrownBy(() -> new StorageBucketResolver(properties("same", " same ")))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("must differ");
    }

    private R2Properties properties(String bucket, String privateBucket) {
        R2Properties properties = new R2Properties();
        properties.setBucket(bucket);
        properties.setPrivateBucket(privateBucket);
        return properties;
    }
}
