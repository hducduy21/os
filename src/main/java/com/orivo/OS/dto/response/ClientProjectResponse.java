package com.orivo.OS.dto.response;

import com.orivo.OS.entity.enums.ProjectStep;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Lightweight project reference shown inside a client's card on the admin clients screen.
 *
 * @author Claude Code
 */
@Getter
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class ClientProjectResponse {

    private java.util.UUID id;
    private String name;
    /** Lifecycle step, never null; the stage is its prefix (US-67). */
    private ProjectStep step;
}
