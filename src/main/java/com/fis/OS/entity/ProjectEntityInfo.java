package com.fis.OS.entity;

import com.fasterxml.jackson.annotation.JsonIgnore;
import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fis.OS.entity.enums.EntityType;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.io.Serializable;

/**
 * Entity / legal info of the project owner, stored as a single JSON column on {@link Project}.
 * Request/response payloads keep exposing these values as flat {@code entityXxx} fields.
 *
 * @author Claude Code
 */
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@EqualsAndHashCode
@Builder
@JsonIgnoreProperties(ignoreUnknown = true)
public class ProjectEntityInfo implements Serializable {

    /** Legal or organisational type of the owner. */
    private EntityType type;

    /** Legal or display name of the owner. */
    private String name;

    /** Contact phone number. */
    private String phone;

    /** Contact email address. */
    private String email;

    /** Business or mailing address. */
    private String address;

    /** Tax identification number. */
    private String taxId;

    /** IANA timezone, e.g. "Asia/Ho_Chi_Minh". */
    private String timezone;

    /**
     * Returns a new instance with the non-null values of {@code changes} applied over this one.
     * Null values in {@code changes} leave the current value unchanged.
     *
     * @param changes the values to apply; may be null
     * @return the merged entity info
     */
    public ProjectEntityInfo merge(ProjectEntityInfo changes) {
        if (changes == null) {
            return this;
        }
        return ProjectEntityInfo.builder()
                .type(changes.type != null ? changes.type : type)
                .name(changes.name != null ? changes.name : name)
                .phone(changes.phone != null ? changes.phone : phone)
                .email(changes.email != null ? changes.email : email)
                .address(changes.address != null ? changes.address : address)
                .taxId(changes.taxId != null ? changes.taxId : taxId)
                .timezone(changes.timezone != null ? changes.timezone : timezone)
                .build();
    }

    /**
     * Returns true when every field is null.
     *
     * @return whether this entity info holds no value
     */
    @JsonIgnore
    public boolean isEmpty() {
        return type == null && name == null && phone == null && email == null
                && address == null && taxId == null && timezone == null;
    }
}
