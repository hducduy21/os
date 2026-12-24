package com.orivo.OS.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

/**
 * Bank details for international (SWIFT) transfers (075, US-130, SD-epic-15 §6). At most one row, id
 * {@link #SINGLETON_ID}; no row means "not configured".
 *
 * @author Claude Code
 */
@Entity
@Table(name = "swift_settings")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class SwiftSettings {

    /** Id of the only row. */
    public static final short SINGLETON_ID = 1;

    @Id
    @Builder.Default
    private Short id = SINGLETON_ID;

    @Column(name = "beneficiary_name", nullable = false)
    private String beneficiaryName;

    @Column(name = "beneficiary_address", nullable = false, length = 500)
    private String beneficiaryAddress;

    /** Account number or IBAN, stored as entered (trimmed). */
    @Column(name = "account_number", nullable = false, length = 64)
    private String accountNumber;

    @Column(name = "bank_name", nullable = false)
    private String bankName;

    @Column(name = "bank_address", nullable = false, length = 500)
    private String bankAddress;

    /** BIC, upper case, 8 or 11 letters or digits. */
    @Column(name = "swift_code", nullable = false, length = 11)
    private String swiftCode;

    @Column(name = "intermediary_bank", length = 500)
    private String intermediaryBank;

    @Column(length = 1000)
    private String note;

    /** Admin who saved the current values; shown to admins only. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "updated_by", nullable = false)
    private User updatedBy;

    @Column(name = "updated_at", nullable = false)
    private LocalDateTime updatedAt;
}
