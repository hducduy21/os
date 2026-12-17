package com.orivo.OS.entity;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.databind.annotation.JsonDeserialize;
import com.fasterxml.jackson.databind.annotation.JsonSerialize;
import com.orivo.OS.entity.enums.SignerIdType;
import com.orivo.OS.entity.json.IsoLocalDateTimeJson;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import lombok.ToString;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * Information about the person who signs the contract for the customer (SD-epic-3 §7.2): stored on the
 * user profile ({@code users.signer_info}) and as an immutable snapshot on the contract
 * ({@code contracts.signer_info}). The ID title is derived from {@link #idType}, never stored.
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
public class SignerInfo implements Serializable {

    /** Full name of the signer. */
    private String name;

    /** Type of the identity document. */
    private SignerIdType idType;

    /** Number of the identity document. */
    @ToString.Exclude
    private String idNumber;

    /** Phone number of the signer. */
    private String phone;

    /** Email address of the signer. */
    private String email;

    /** Address of the signer. */
    private String address;

    /** When these values were last submitted (stored as ISO-8601 text, see {@link IsoLocalDateTimeJson}). */
    @JsonSerialize(using = IsoLocalDateTimeJson.Serializer.class)
    @JsonDeserialize(using = IsoLocalDateTimeJson.Deserializer.class)
    private LocalDateTime updatedAt;
}
