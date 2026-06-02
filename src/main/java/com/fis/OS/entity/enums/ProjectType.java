package com.fis.OS.entity.enums;

/**
 * Categorises the type of website/system being built for a project.
 *
 * @author Claude Code
 */
public enum ProjectType {
    /** Software-as-a-Service product sold to multiple tenants. */
    SAAS,
    /** Internal tool or back-office system used within one organisation. */
    INTERNAL,
    /** Public-facing marketing or branding website. */
    MARKETING,
    /** Online store or marketplace with cart and checkout. */
    ECOMMERCE,
    /** Custom web application with business logic beyond a content site. */
    WEBAPP,
    /** Company or organisation presentation website. */
    CORPORATE,
    /** Personal or agency portfolio site. */
    PORTFOLIO,
    /** Multi-vendor marketplace platform. */
    MARKETPLACE,
    OTHER
}
