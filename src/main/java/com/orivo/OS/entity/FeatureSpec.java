package com.orivo.OS.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.io.Serializable;

/**
 * One agreed feature of a project (US-34): its name, description and acceptance criteria. Stored as an
 * element of the {@code projects.feature_specs} JSON array; list order is the display order.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
@ToString
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class FeatureSpec implements Serializable {

    /** Feature name; required, trimmed, at most 255 characters. */
    private String name;

    /** Free-text description (multi-line, stored unchanged); optional, at most 5000 characters. */
    private String description;

    /** Acceptance criteria (multi-line, stored unchanged); optional, at most 5000 characters. */
    private String acceptance;
}
