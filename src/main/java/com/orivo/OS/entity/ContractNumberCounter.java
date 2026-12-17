package com.orivo.OS.entity;

import jakarta.persistence.*;
import lombok.*;

import java.io.Serializable;

/**
 * Per (contract type, year) sequence counter for contract numbers. Only advanced through the atomic
 * upsert in {@link com.orivo.OS.repository.ContractNumberCounterRepository#next(String, int)}.
 *
 * @author Claude Code
 */
@Entity
@Table(name = "contract_number_counters")
@IdClass(ContractNumberCounter.Key.class)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ContractNumberCounter {

    @Id
    @Column(name = "contract_type", length = 30)
    private String contractType;

    @Id
    @Column(name = "year")
    private Integer year;

    @Column(name = "last_seq", nullable = false)
    private Integer lastSeq;

    /**
     * Composite primary key {@code (contract_type, year)}.
     *
     * @author Claude Code
     */
    @Getter
    @Setter
    @NoArgsConstructor
    @AllArgsConstructor
    @EqualsAndHashCode
    public static class Key implements Serializable {
        private String contractType;
        private Integer year;
    }
}
