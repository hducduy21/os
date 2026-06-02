package com.fis.OS.entity.enums;

/**
 * Target market segment for the project.
 *
 * @author Claude Code
 */
public enum ProjectMarket {
    /** Business-to-business: customers are other companies. */
    B2B,
    /** Business-to-consumer: customers are individual end-users. */
    B2C,
    /** Business-to-business-to-consumer: platform serves both businesses and consumers. */
    B2B2C,
    /** Direct-to-consumer: brand sells directly without intermediaries. */
    D2C,
    /** Used solely within the commissioning organisation, not publicly accessible. */
    INTERNAL
}
