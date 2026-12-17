package com.orivo.OS.service;

/**
 * Allocates unique project codes {@code ORV-{year}-{NNNN}} (BUG-060). The single entry point for project
 * codes: never derive a code from a row count (parallel creates collide on {@code projects_code_key}).
 *
 * @author Claude Code
 */
public interface ProjectCodeAllocator {

    /**
     * Allocates the next project code of the current year (Asia/Ho_Chi_Minh). Joins the caller's
     * transaction: the counter row stays locked until it ends, and a rollback releases the code.
     *
     * @return e.g. {@code ORV-2026-0001}
     */
    String next();

    /**
     * Formats a project code.
     *
     * @param year the code year
     * @param seq  the sequence within the year, from 1
     * @return {@code ORV-{year}-{seq}} with the sequence padded to at least 4 digits
     */
    static String format(int year, int seq) {
        return "ORV-" + year + "-" + String.format("%04d", seq);
    }
}
