-- ============================================================
-- FIS Ordering System — Test database schema
-- Mirrors the Liquibase migrations exactly.
-- ============================================================

CREATE TABLE IF NOT EXISTS users (
    id          BIGSERIAL PRIMARY KEY,
    email       VARCHAR(255) NOT NULL UNIQUE,
    password    VARCHAR(255) NOT NULL,
    full_name   VARCHAR(255),
    phone       VARCHAR(50),
    company_name  VARCHAR(255),
    display_title VARCHAR(255),
    avatar_hue  INTEGER,
    role        VARCHAR(50)  NOT NULL,
    status      VARCHAR(50)  NOT NULL,
    created_at  TIMESTAMP    NOT NULL,
    updated_at  TIMESTAMP
);

CREATE TABLE IF NOT EXISTS projects (
    id            BIGSERIAL PRIMARY KEY,
    code          VARCHAR(50) UNIQUE,
    name          VARCHAR(255) NOT NULL,
    type          VARCHAR(50)  NOT NULL,
    package_type  VARCHAR(50)  NOT NULL,
    description   TEXT,
    target_launch DATE,
    audience      VARCHAR(255),
    stage         VARCHAR(50)  NOT NULL DEFAULT 'REQUIREMENTS',
    status        VARCHAR(50)  NOT NULL DEFAULT 'ACTIVE',
    price         DECIMAL(12, 2),
    paid          DECIMAL(12, 2) DEFAULT 0,
    due_date      DATE,
    customer_id   BIGINT       NOT NULL REFERENCES users(id),
    lead_id       BIGINT                REFERENCES users(id),
    created_at    TIMESTAMP    NOT NULL,
    updated_at    TIMESTAMP
);

CREATE TABLE IF NOT EXISTS project_features (
    project_id  BIGINT       NOT NULL REFERENCES projects(id),
    feature     VARCHAR(100) NOT NULL
);

CREATE TABLE IF NOT EXISTS proposals (
    id          BIGSERIAL PRIMARY KEY,
    project_id  BIGINT       NOT NULL REFERENCES projects(id),
    version     INTEGER      NOT NULL,
    uploaded_by BIGINT       NOT NULL REFERENCES users(id),
    status      VARCHAR(50)  NOT NULL DEFAULT 'PENDING_REVIEW',
    preview_url VARCHAR(512),
    note        TEXT,
    created_at  TIMESTAMP    NOT NULL,
    updated_at  TIMESTAMP
);

CREATE TABLE IF NOT EXISTS proposal_comments (
    id          BIGSERIAL PRIMARY KEY,
    proposal_id BIGINT    NOT NULL REFERENCES proposals(id),
    author_id   BIGINT    NOT NULL REFERENCES users(id),
    text        TEXT      NOT NULL,
    created_at  TIMESTAMP NOT NULL
);

CREATE TABLE IF NOT EXISTS invoices (
    id             BIGSERIAL PRIMARY KEY,
    invoice_number VARCHAR(50)    UNIQUE,
    project_id     BIGINT         NOT NULL REFERENCES projects(id),
    kind           VARCHAR(50)    NOT NULL,
    amount         DECIMAL(12, 2) NOT NULL,
    status         VARCHAR(50)    NOT NULL DEFAULT 'PENDING',
    payment_method VARCHAR(100),
    paid_at        TIMESTAMP,
    due_at         TIMESTAMP,
    created_at     TIMESTAMP      NOT NULL
);

CREATE TABLE IF NOT EXISTS notifications (
    id           BIGSERIAL PRIMARY KEY,
    user_id      BIGINT        NOT NULL REFERENCES users(id),
    title        VARCHAR(255)  NOT NULL,
    body         VARCHAR(1000) NOT NULL,
    kind         VARCHAR(50)   NOT NULL,
    project_name VARCHAR(255),
    read         BOOLEAN       NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMP     NOT NULL
);

CREATE TABLE IF NOT EXISTS notification_preferences (
    id                    BIGSERIAL PRIMARY KEY,
    user_id               BIGINT  NOT NULL UNIQUE REFERENCES users(id),
    proposal_ready        BOOLEAN NOT NULL DEFAULT TRUE,
    proposal_ready_email  BOOLEAN NOT NULL DEFAULT TRUE,
    stage_changes         BOOLEAN NOT NULL DEFAULT TRUE,
    stage_changes_email   BOOLEAN NOT NULL DEFAULT TRUE,
    payment_receipts      BOOLEAN NOT NULL DEFAULT TRUE,
    payment_receipts_email BOOLEAN NOT NULL DEFAULT TRUE,
    team_messages         BOOLEAN NOT NULL DEFAULT TRUE,
    product_updates       BOOLEAN NOT NULL DEFAULT FALSE,
    product_updates_email BOOLEAN NOT NULL DEFAULT FALSE
);

CREATE TABLE IF NOT EXISTS project_activities (
    id         BIGSERIAL PRIMARY KEY,
    project_id BIGINT       NOT NULL REFERENCES projects(id),
    actor_id   BIGINT       NOT NULL REFERENCES users(id),
    action     VARCHAR(500) NOT NULL,
    created_at TIMESTAMP    NOT NULL
);

CREATE TABLE IF NOT EXISTS project_references (
    id         BIGSERIAL    PRIMARY KEY,
    project_id BIGINT       NOT NULL REFERENCES projects(id),
    name       VARCHAR(255) NOT NULL,
    kind       VARCHAR(50)  NOT NULL,
    file_size  VARCHAR(50),
    url        VARCHAR(1000) NOT NULL,
    created_at TIMESTAMP    NOT NULL
);

CREATE TABLE IF NOT EXISTS refresh_tokens (
    id          BIGSERIAL PRIMARY KEY,
    token       VARCHAR(512) NOT NULL UNIQUE,
    user_id     BIGINT       NOT NULL REFERENCES users(id),
    expiry_date TIMESTAMP    NOT NULL,
    created_at  TIMESTAMP    NOT NULL
);
