package com.orivo.OS.repository;

import com.orivo.OS.entity.SwiftSettings;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Repository of the single {@link SwiftSettings} row (US-130).
 *
 * @author Claude Code
 */
public interface SwiftSettingsRepository extends JpaRepository<SwiftSettings, Short> {
}
