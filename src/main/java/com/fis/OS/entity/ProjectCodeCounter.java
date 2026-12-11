package com.fis.OS.entity;

import jakarta.persistence.*;
import lombok.*;

/**
 * Per-year sequence counter for project codes ({@code FIS-{year}-{NNNN}}). Only advanced through the
 * atomic upsert in {@link com.fis.OS.repository.ProjectCodeCounterRepository#next(int)} (BUG-060).
 *
 * @author Claude Code
 */
@Entity
@Table(name = "project_code_counters")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ProjectCodeCounter {

    @Id
    @Column(name = "year")
    private Integer year;

    @Column(name = "last_seq", nullable = false)
    private Integer lastSeq;
}
