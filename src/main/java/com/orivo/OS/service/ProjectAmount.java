package com.orivo.OS.service;

import java.math.BigDecimal;
import java.util.UUID;

/**
 * An amount summed per project, e.g. the issued Change Request deposit invoices of a project (US-30 dashboard).
 *
 * @param projectId the project id
 * @param amount    the summed amount (never null for a returned row)
 * @author Claude Code
 */
public record ProjectAmount(UUID projectId, BigDecimal amount) {
}
