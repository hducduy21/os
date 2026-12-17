package com.orivo.OS.entity;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/**
 * One changed field of a project, stored inside the {@code changes} JSON column of {@link ProjectActivity}.
 * Nested values use a dotted path, e.g. {@code links.repoLink} or {@code entity.phone}.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
@Builder
public class ActivityFieldChange implements Serializable {

    /** Name of the changed field. */
    private String field;

    /** Value before the change; null when the field was empty. */
    private String oldValue;

    /** Value after the change; null when the field was cleared. */
    private String newValue;
}
