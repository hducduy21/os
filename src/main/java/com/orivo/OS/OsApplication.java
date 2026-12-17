package com.orivo.OS;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;

import java.util.TimeZone;

/**
 * Application entry point.
 *
 * @author Claude Code
 */
@SpringBootApplication
public class OsApplication {

	/** System property holding the JVM default zone seen before it is forced to UTC (SD-epic-3 §21.4). */
	public static final String DETECTED_LEGACY_ZONE_PROPERTY = "app.timestamps.detected-legacy-zone";

	/**
	 * Captures the previous JVM default zone (read by migration 050 as its legacy zone unless
	 * {@code APP_LEGACY_TIMESTAMP_ZONE} overrides it), forces the default zone to UTC, then starts Spring.
	 *
	 * @param args command-line arguments
	 */
	public static void main(String[] args) {
		forceUtcDefaultZone();
		SpringApplication.run(OsApplication.class, args);
	}

	/**
	 * Records the current default zone id in {@link #DETECTED_LEGACY_ZONE_PROPERTY} (unless already set)
	 * and sets the JVM default zone to UTC.
	 */
	static void forceUtcDefaultZone() {
		if (System.getProperty(DETECTED_LEGACY_ZONE_PROPERTY) == null) {
			System.setProperty(DETECTED_LEGACY_ZONE_PROPERTY, TimeZone.getDefault().getID());
		}
		TimeZone.setDefault(TimeZone.getTimeZone("UTC"));
	}

}
