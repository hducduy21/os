package com.fis.OS.service;

/**
 * Allocates unique project codes {@code FIS-{year}-{NNNN}} (BUG-060). The single entry point for project
 * codes: never derive a code from a row count (parallel creates collide on {@code projects_code_key}).
 *
 * @author Claude Code
 */
public interface ProjectCodeAllocator {

    /**
     * Allocates the next project code of the current year (Asia/Ho_Chi_Minh). Joins the caller's
     * transaction: the counter row stays locked until it ends, and a rollback releases the code.
     *
     * @return e.g. {@code FIS-2026-0001}
     */
    String next();

    /**
     * Formats a project code.
     *
     * @param year the code year
     * @param seq  the sequence within the year, from 1
     * @return {@code FIS-{year}-{seq}} with the sequence padded to at least 4 digits
     */
    static String format(int year, int seq) {
        return "FIS-" + year + "-" + String.format("%04d", seq);
    }
}
