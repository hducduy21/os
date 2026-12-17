package com.orivo.OS;

import com.orivo.OS.support.JvmZone;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.TimeZone;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Unit tests of the UTC default zone set up by {@link OsApplication#main} (SD-epic-3 §21.4).
 *
 * @author Claude Code
 */
class OsApplicationTimeZoneTest {

    private static final String PROPERTY = OsApplication.DETECTED_LEGACY_ZONE_PROPERTY;

    private String previousProperty;

    @BeforeEach
    void setUp() {
        previousProperty = System.clearProperty(PROPERTY);
    }

    @AfterEach
    void tearDown() {
        System.clearProperty(PROPERTY);
        if (previousProperty != null) {
            System.setProperty(PROPERTY, previousProperty);
        }
    }

    @Test
    void forceUtcDefaultZone_recordsPreviousZoneAndSwitchesToUtc() {
        try (JvmZone zone = JvmZone.vietnam()) {
            OsApplication.forceUtcDefaultZone();

            assertThat(System.getProperty(PROPERTY)).isEqualTo("Asia/Ho_Chi_Minh");
            assertThat(TimeZone.getDefault().getID()).isEqualTo("UTC");
        }
    }

    @Test
    void forceUtcDefaultZone_calledAgain_keepsFirstDetectedZone() {
        try (JvmZone zone = JvmZone.vietnam()) {
            OsApplication.forceUtcDefaultZone();
            OsApplication.forceUtcDefaultZone();

            assertThat(System.getProperty(PROPERTY)).isEqualTo("Asia/Ho_Chi_Minh");
        }
    }
}
