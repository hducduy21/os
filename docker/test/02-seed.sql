-- ============================================================
-- FIS Ordering System — Mock seed data
-- All passwords are BCrypt("password") — local development only.
-- ============================================================

-- ── USERS ───────────────────────────────────────────────────
-- 2 admins, 4 customers
INSERT INTO users (email, password, full_name, phone, company_name, display_title, avatar_hue, role, status, created_at, updated_at) VALUES
('alice.nguyen@fis.dev',       '$2a$10$92IXUNpkjO0rOQ5byMi.Ye4oKoEa3Ro9llC/.og/at2.uheWG/igi', 'Alice Nguyen',  '0901234567', 'FIS Team',        'Project Lead',      45,  'ADMIN',    'ACTIVE', '2025-01-10 08:00:00', '2025-01-10 08:00:00'),
('bob.tran@fis.dev',           '$2a$10$92IXUNpkjO0rOQ5byMi.Ye4oKoEa3Ro9llC/.og/at2.uheWG/igi', 'Bob Tran',      '0912345678', 'FIS Team',        'Senior Developer',  120, 'ADMIN',    'ACTIVE', '2025-01-10 08:05:00', '2025-01-10 08:05:00'),
('minh.cafe@example.com',      '$2a$10$92IXUNpkjO0rOQ5byMi.Ye4oKoEa3Ro9llC/.og/at2.uheWG/igi', 'Nguyen Van Minh','0923456789','Minh Cafe Co.',   'Owner',             200, 'CUSTOMER', 'ACTIVE', '2025-02-01 09:00:00', '2025-02-01 09:00:00'),
('hoa.le@techstart.io',        '$2a$10$92IXUNpkjO0rOQ5byMi.Ye4oKoEa3Ro9llC/.og/at2.uheWG/igi', 'Le Thi Hoa',    '0934567890', 'TechStart Ltd.',  'CEO',               260, 'CUSTOMER', 'ACTIVE', '2025-02-15 10:00:00', '2025-02-15 10:00:00'),
('long.pham@greenmarket.vn',   '$2a$10$92IXUNpkjO0rOQ5byMi.Ye4oKoEa3Ro9llC/.og/at2.uheWG/igi', 'Pham Duc Long', '0945678901', 'Green Market',    'Founder',           320, 'CUSTOMER', 'ACTIVE', '2025-03-01 11:00:00', '2025-03-01 11:00:00'),
('an.do@sunrise.edu.vn',       '$2a$10$92IXUNpkjO0rOQ5byMi.Ye4oKoEa3Ro9llC/.og/at2.uheWG/igi', 'Do Thi An',     '0956789012', 'Sunrise Academy', 'Director',          30,  'CUSTOMER', 'ACTIVE', '2025-03-20 09:30:00', '2025-03-20 09:30:00');

-- ── PROJECTS ─────────────────────────────────────────────────
-- customer_id: 3=Minh  4=Hoa  5=Long  6=An
-- lead_id:     1=Alice 2=Bob
INSERT INTO projects (code, name, type, package_type, description, target_launch, audience, stage, status, price, paid, due_date, customer_id, lead_id, created_at, updated_at) VALUES
('FIS-2025-0001', 'Minh Cafe Website',
 'MARKETING',  'STARTER',
 'A modern marketing site with menu, brand story, and online table reservation.',
 '2025-05-01', 'Local coffee enthusiasts aged 18–40',
 'DESIGN',    'ACTIVE',    12000000.00,  6000000.00, '2025-04-25', 3, 1, '2025-02-05 10:00:00', '2025-03-10 14:30:00'),

('FIS-2025-0002', 'TechStart SaaS Platform',
 'WEBAPP',     'PREMIUM',
 'B2B SaaS platform with multi-tenant dashboards, analytics, and Stripe integration.',
 '2025-07-01', 'Small business owners across Southeast Asia',
 'BUILD',      'ACTIVE',    85000000.00, 42500000.00, '2025-06-28', 4, 2, '2025-02-20 09:00:00', '2025-04-15 11:00:00'),

('FIS-2025-0003', 'Green Market E-Commerce',
 'ECOMMERCE',  'STANDARD',
 'Online shop for organic produce with VNPay checkout and inventory admin panel.',
 '2025-04-01', 'Health-conscious shoppers in Ho Chi Minh City',
 'HANDOVER',   'COMPLETED', 35000000.00, 35000000.00, '2025-04-01', 5, 1, '2025-01-15 08:00:00', '2025-04-02 17:00:00'),

('FIS-2025-0004', 'Sunrise Academy Portal',
 'WEBAPP',     'STANDARD',
 'Online learning portal with courses, video lessons, quizzes, and progress tracking.',
 '2025-09-01', 'K-12 students and educators across Vietnam',
 'REQUIREMENTS','ACTIVE',   48000000.00,         0.00, '2025-08-28', 6, 2, '2025-03-25 10:00:00', '2025-03-25 10:00:00');

-- ── PROJECT FEATURES ─────────────────────────────────────────
INSERT INTO project_features (project_id, feature) VALUES
(1, 'CONTACT'), (1, 'BOOKING'),  (1, 'ANALYTICS'),
(2, 'AUTH'),    (2, 'ANALYTICS'), (2, 'SEARCH'), (2, 'I18N'),
(3, 'SHOP'),    (3, 'AUTH'),      (3, 'SEARCH'), (3, 'NEWSLETTER'),
(4, 'AUTH'),    (4, 'CMS'),       (4, 'ANALYTICS');

-- ── PROPOSALS ────────────────────────────────────────────────
INSERT INTO proposals (project_id, version, uploaded_by, status, preview_url, note, created_at, updated_at) VALUES
-- Project 1: first draft pending review
(1, 1, 1, 'PENDING_REVIEW',
 'https://figma.com/proto/minh-cafe-v1',
 'Homepage and menu page mockup. Warm brown tones to match cafe brand. Mobile-first.',
 '2025-03-10 14:00:00', '2025-03-10 14:00:00'),

-- Project 2: v1 sent back for revision
(2, 1, 2, 'REVISION_REQUESTED',
 'https://figma.com/proto/techstart-v1',
 'First draft of the dashboard and onboarding flows.',
 '2025-03-05 10:00:00', '2025-03-12 09:00:00'),

-- Project 2: v2 approved
(2, 2, 2, 'APPROVED',
 'https://figma.com/proto/techstart-v2',
 'Revised dashboard — slimmer sidebar, dark mode, and role-based views.',
 '2025-03-20 11:00:00', '2025-03-25 15:00:00'),

-- Project 3: approved on first look
(3, 1, 1, 'APPROVED',
 'https://figma.com/proto/greenmarket-v1',
 'E-commerce homepage, product listing, and cart. Green & white palette.',
 '2025-02-01 10:00:00', '2025-02-05 14:00:00');

-- ── PROPOSAL COMMENTS ────────────────────────────────────────
-- proposal_id: 1=cafe-v1  2=techstart-v1  3=techstart-v2  4=greenmarket-v1
INSERT INTO proposal_comments (proposal_id, author_id, text, created_at) VALUES
(2, 4, 'The layout is a good start but the dashboard feels cluttered. Can we simplify the left sidebar?',                           '2025-03-12 09:00:00'),
(2, 2, 'Understood — we will slim the sidebar to 6 primary items and add dark mode in v2.',                                         '2025-03-12 10:30:00'),
(3, 4, 'This is exactly what I envisioned. Dark mode looks great, sidebar is clean. Approved!',                                     '2025-03-25 15:00:00'),
(4, 5, 'Love the green palette — fits our brand perfectly. Product cards are clean and the cart flow is intuitive. Approved!',       '2025-02-05 14:00:00');

-- ── INVOICES ─────────────────────────────────────────────────
INSERT INTO invoices (invoice_number, project_id, kind, amount, status, payment_method, paid_at, due_at, created_at) VALUES
('INV-2025-0001', 1, 'DEPOSIT',       6000000.00,  'PAID',    'Bank Transfer', '2025-02-06 11:00:00', '2025-02-10 00:00:00', '2025-02-05 10:30:00'),
('INV-2025-0002', 1, 'FINAL_BALANCE', 6000000.00,  'PENDING',  NULL,           NULL,                  '2025-05-01 00:00:00', '2025-03-10 14:30:00'),
('INV-2025-0003', 2, 'DEPOSIT',      42500000.00,  'PAID',    'Bank Transfer', '2025-02-22 09:00:00', '2025-02-25 00:00:00', '2025-02-20 09:30:00'),
('INV-2025-0004', 2, 'FINAL_BALANCE',42500000.00,  'OVERDUE',  NULL,           NULL,                  '2025-05-01 00:00:00', '2025-04-01 10:00:00'),
('INV-2025-0005', 3, 'DEPOSIT',      17500000.00,  'PAID',    'MoMo',          '2025-01-17 10:00:00', '2025-01-20 00:00:00', '2025-01-15 08:30:00'),
('INV-2025-0006', 3, 'FINAL_BALANCE',17500000.00,  'PAID',    'MoMo',          '2025-04-02 10:00:00', '2025-04-05 00:00:00', '2025-03-28 09:00:00');

-- ── NOTIFICATIONS ────────────────────────────────────────────
INSERT INTO notifications (user_id, title, body, kind, project_name, read, created_at) VALUES
(3, 'Your project has been created',
 'Project FIS-2025-0001 "Minh Cafe Website" is now active. Our team will be in touch shortly.',
 'GENERAL', 'Minh Cafe Website', TRUE, '2025-02-05 10:01:00'),

(3, 'New design proposal ready for review',
 'The team submitted a design proposal for "Minh Cafe Website". Please review and share your feedback.',
 'DESIGN', 'Minh Cafe Website', FALSE, '2025-03-10 14:05:00'),

(4, 'Your project has been created',
 'Project FIS-2025-0002 "TechStart SaaS Platform" is now active. Bob Tran will contact you soon.',
 'GENERAL', 'TechStart SaaS Platform', TRUE, '2025-02-20 09:01:00'),

(4, 'Design proposal approved — development begins',
 'You approved the v2 design for "TechStart SaaS Platform". The build phase starts today!',
 'DESIGN', 'TechStart SaaS Platform', TRUE, '2025-03-25 15:05:00'),

(4, 'Invoice INV-2025-0004 is overdue',
 'Your final balance of 42,500,000 VND for "TechStart SaaS Platform" is overdue. Please arrange payment.',
 'PAYMENT', 'TechStart SaaS Platform', FALSE, '2025-05-02 08:00:00'),

(5, 'Project delivered — handover in progress',
 '"Green Market E-Commerce" moved to HANDOVER. Documentation and guides will be shared shortly.',
 'GENERAL', 'Green Market E-Commerce', TRUE, '2025-04-01 09:00:00'),

(5, 'Final payment confirmed — project complete',
 'Final payment received for "Green Market E-Commerce". Thank you for choosing FIS!',
 'PAYMENT', 'Green Market E-Commerce', TRUE, '2025-04-02 10:05:00'),

(6, 'Your project has been created',
 'Project FIS-2025-0004 "Sunrise Academy Portal" is active. Expect a call from Bob Tran this week.',
 'GENERAL', 'Sunrise Academy Portal', FALSE, '2025-03-25 10:05:00');

-- ── NOTIFICATION PREFERENCES ─────────────────────────────────
INSERT INTO notification_preferences (user_id, proposal_ready, proposal_ready_email, stage_changes, stage_changes_email, payment_receipts, payment_receipts_email, team_messages, product_updates, product_updates_email) VALUES
(3, TRUE,  TRUE,  TRUE,  TRUE,  TRUE,  TRUE,  TRUE,  FALSE, FALSE),
(4, TRUE,  TRUE,  TRUE,  FALSE, TRUE,  TRUE,  TRUE,  FALSE, FALSE),
(5, TRUE,  TRUE,  TRUE,  TRUE,  TRUE,  TRUE,  TRUE,  TRUE,  FALSE),
(6, FALSE, FALSE, TRUE,  FALSE, TRUE,  FALSE, TRUE,  FALSE, FALSE);

-- ── PROJECT ACTIVITIES ───────────────────────────────────────
INSERT INTO project_activities (project_id, actor_id, action, created_at) VALUES
-- Project 1
(1, 1, 'Project created and assigned to Alice Nguyen.',              '2025-02-05 10:00:00'),
(1, 1, 'Stage advanced from REQUIREMENTS to DESIGN.',               '2025-03-01 09:00:00'),
(1, 1, 'Design proposal v1 submitted for customer review.',         '2025-03-10 14:05:00'),
-- Project 2
(2, 2, 'Project created and assigned to Bob Tran.',                 '2025-02-20 09:10:00'),
(2, 2, 'Stage advanced from REQUIREMENTS to DESIGN.',               '2025-03-01 10:00:00'),
(2, 2, 'Design proposal v1 submitted.',                             '2025-03-05 10:05:00'),
(2, 4, 'Customer requested revisions on proposal v1.',              '2025-03-12 09:05:00'),
(2, 2, 'Design proposal v2 submitted.',                             '2025-03-20 11:05:00'),
(2, 4, 'Customer approved proposal v2.',                            '2025-03-25 15:05:00'),
(2, 2, 'Stage advanced from SIGN_OFF to BUILD.',                    '2025-04-01 09:00:00'),
-- Project 3
(3, 1, 'Project created and assigned to Alice Nguyen.',             '2025-01-15 08:00:00'),
(3, 1, 'Stage advanced through DESIGN → SIGN_OFF → BUILD → HANDOVER.','2025-04-01 09:00:00'),
(3, 1, 'Project marked COMPLETED. Final payment received.',         '2025-04-02 10:10:00'),
-- Project 4
(4, 2, 'Project created and assigned to Bob Tran.',                 '2025-03-25 10:10:00');

-- ── PROJECT REFERENCES ───────────────────────────────────────
INSERT INTO project_references (project_id, name, kind, url, created_at) VALUES
(1, 'Starbucks Vietnam',  'url', 'https://www.starbucks.com.vn', '2025-02-05 10:00:00'),
(1, 'The Coffee House',   'url', 'https://thecoffeehouse.com',   '2025-02-05 10:01:00'),
(2, 'Linear App',         'url', 'https://linear.app',           '2025-02-20 09:00:00'),
(2, 'Notion',             'url', 'https://notion.so',            '2025-02-20 09:01:00'),
(3, 'Organiclea',         'url', 'https://organiclea.org.uk',    '2025-01-15 08:00:00'),
(4, 'Khan Academy',       'url', 'https://www.khanacademy.org',  '2025-03-25 10:00:00');
