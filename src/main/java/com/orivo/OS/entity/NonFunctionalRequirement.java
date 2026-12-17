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
 * One agreed non-functional requirement of a project (US-34): the item, the requirement and how it is
 * tested. Stored as an element of the {@code projects.non_functional} JSON array; list order is kept.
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
public class NonFunctionalRequirement implements Serializable {

    /** Requirement item (e.g. "Performance"); required, trimmed, at most 255 characters. */
    private String item;

    /** The requirement itself (multi-line, stored unchanged); optional, at most 5000 characters. */
    private String requirement;

    /** How the requirement is verified (multi-line, stored unchanged); optional, at most 5000 characters. */
    private String testMethod;
}
