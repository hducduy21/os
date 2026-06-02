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
    /** Single-page, conversion-focused landing site. */
    LANDING_PAGE,
    /** Online store or marketplace with cart and checkout. */
    ECOMMERCE,
    /** Custom web application with business logic beyond a content site. */
    WEBAPP,
    /** Company or organisation presentation website. */
    CORPORATE,
    /** Personal or agency portfolio/showcase site. */
    PORTFOLIO,
    /** Multi-vendor marketplace platform. */
    MARKETPLACE,
    /** News portal, blog network, or online magazine. */
    NEWS_MEDIA,
    /** Forum, community, or social platform. */
    COMMUNITY,
    /** LMS or e-learning/course delivery platform. */
    EDUCATION_PLATFORM,
    /** Appointment, reservation, or ticketing system. */
    BOOKING_PLATFORM,
    /** Property listing or real-estate platform. */
    REAL_ESTATE,
    /** Event management and ticketing site. */
    EVENT,
    /** Charity, NGO, or nonprofit organisation site. */
    NONPROFIT,
    /** Government or public-sector portal. */
    GOVERNMENT,
    /** API-only or headless backend (no customer-facing UI). */
    API_BACKEND,
    OTHER
}
