package com.orivo.OS.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * Per-year sequence counter for invoice numbers ({@code INV-{year}-{NNNN}}). Only advanced through the
 * atomic upsert in {@link com.orivo.OS.repository.InvoiceNumberCounterRepository#next(int)} (BUG-020).
 *
 * @author Claude Code
 */
@Entity
@Table(name = "invoice_number_counters")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class InvoiceNumberCounter {

    @Id
    @Column(name = "year")
    private Integer year;

    @Column(name = "last_seq", nullable = false)
    private Integer lastSeq;
}
