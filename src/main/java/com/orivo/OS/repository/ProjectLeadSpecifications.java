package com.orivo.OS.repository;

import com.orivo.OS.entity.ProjectLead;
import com.orivo.OS.entity.enums.ProjectLeadSource;
import com.orivo.OS.entity.enums.ProjectLeadStatus;
import jakarta.persistence.criteria.Expression;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;

/**
 * Query filters of the admin lead list (US-101, SD-epic-10 §6.1).
 *
 * @author Claude Code
 */
public final class ProjectLeadSpecifications {

    private static final char ESCAPE = '\\';

    private ProjectLeadSpecifications() {
    }

    /**
     * Combines the optional filters with AND.
     *
     * @param status the exact status, or null
     * @param source the exact source, or null
     * @param q      text contained in the name, contact name, email or phone, case-insensitive; null for none
     * @return the specification
     */
    public static Specification<ProjectLead> matching(ProjectLeadStatus status, ProjectLeadSource source, String q) {
        return (root, query, cb) -> {
            List<Predicate> filters = new ArrayList<>();
            if (status != null) {
                filters.add(cb.equal(root.get("status"), status));
            }
            if (source != null) {
                filters.add(cb.equal(root.get("source"), source));
            }
            if (q != null) {
                // both sides are lower-cased by the database, so its collation rules apply to both
                Expression<String> pattern = cb.lower(cb.literal(containsPattern(q)));
                filters.add(cb.or(Stream.of("name", "contactName", "contactEmail", "contactPhone")
                        .map(field -> cb.like(cb.lower(root.get(field)), pattern, ESCAPE))
                        .toArray(Predicate[]::new)));
            }
            return cb.and(filters.toArray(Predicate[]::new));
        };
    }

    /**
     * Builds a LIKE "contains" pattern in which {@code %}, {@code _} and {@code \} of the text are literal.
     *
     * @param text the search text
     * @return the escaped pattern
     */
    static String containsPattern(String text) {
        return "%" + text.replace("\\", "\\\\").replace("%", "\\%").replace("_", "\\_") + "%";
    }
}
