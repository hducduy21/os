package com.orivo.OS.dto.response;

import java.util.List;

/**
 * One page of the admin lead list (US-101, SD-epic-10 §6.1).
 *
 * @param items         the leads of this page
 * @param page          the zero-based page index
 * @param size          the requested page size
 * @param totalElements number of matching leads
 * @param totalPages    number of pages
 * @author Claude Code
 */
public record ProjectLeadPage(List<ProjectLeadSummary> items, int page, int size, long totalElements,
                              int totalPages) {
}
