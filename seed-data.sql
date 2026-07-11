-- ============================================================
--  Seed data — demonstrates every module's core use cases.
--
--  This is intentionally NOT a Flyway migration (V1/V2 only handle
--  schema + notification templates). Demo business data shouldn't
--  auto-run against every environment, so run this manually after
--  the app has started once (so Flyway has created the schema):
--
--      psql -h localhost -U postgres -d lending -f seed-data.sql
--
--  Uses CURRENT_DATE-relative dates throughout so it stays valid no
--  matter when it's run.
-- ============================================================

-- ---------- Customers ----------
INSERT INTO customer (id, full_name, email, phone, created_at) VALUES
    ('a1111111-1111-1111-1111-111111111111', 'Jane Mwangi',   'jane.mwangi@example.com',   '+254712345678', now()),
    ('a2222222-2222-2222-2222-222222222222', 'Peter Otieno',  'peter.otieno@example.com',  '+254798765432', now());

-- ---------- Loan limits ----------
-- Available amounts below already account for what's reserved by the OPEN/OVERDUE
-- loans seeded further down (see comments per loan) — CLOSED/CANCELLED loans
-- release their reservation, so they don't count against available_amount.
INSERT INTO loan_limit (id, customer_id, max_amount, available_amount) VALUES
    ('b1111111-1111-1111-1111-111111111111', 'a1111111-1111-1111-1111-111111111111', 100000.00, 76000.00),
    ('b2222222-2222-2222-2222-222222222222', 'a2222222-2222-2222-2222-222222222222',  50000.00,  48000.00);

-- ---------- Products ----------
-- Lump-sum, 30-day product with a service fee at origination and a late fee.
INSERT INTO product (id, name, tenure_type, tenure_value, installment, created_at) VALUES
    ('c1111111-1111-1111-1111-111111111111', '30-Day Salary Advance', 'DAYS', 30, false, now());
INSERT INTO fee_config (id, product_id, fee_type, calc_method, value, days_after_due) VALUES
    ('d1111111-1111-1111-1111-111111111111', 'c1111111-1111-1111-1111-111111111111', 'SERVICE', 'FIXED', 500.00, NULL),
    ('d1111111-1111-1111-1111-111111111112', 'c1111111-1111-1111-1111-111111111111', 'LATE',    'FIXED', 300.00, 5);

-- Installment product, 3 monthly installments, percentage-based service fee.
INSERT INTO product (id, name, tenure_type, tenure_value, installment, created_at) VALUES
    ('c2222222-2222-2222-2222-222222222222', '3-Month Business Loan', 'MONTHS', 3, true, now());
INSERT INTO fee_config (id, product_id, fee_type, calc_method, value, days_after_due) VALUES
    ('d2222222-2222-2222-2222-222222222222', 'c2222222-2222-2222-2222-222222222222', 'SERVICE', 'PERCENTAGE', 2.5, NULL);

-- Short-term product with all three fee types: service, daily accrual, and late.
INSERT INTO product (id, name, tenure_type, tenure_value, installment, created_at) VALUES
    ('c3333333-3333-3333-3333-333333333333', '7-Day Quick Cash', 'DAYS', 7, false, now());
INSERT INTO fee_config (id, product_id, fee_type, calc_method, value, days_after_due) VALUES
    ('d3333333-3333-3333-3333-333333333331', 'c3333333-3333-3333-3333-333333333333', 'SERVICE', 'FIXED', 100.00, NULL),
    ('d3333333-3333-3333-3333-333333333332', 'c3333333-3333-3333-3333-333333333333', 'DAILY',   'FIXED', 20.00,  NULL),
    ('d3333333-3333-3333-3333-333333333333', 'c3333333-3333-3333-3333-333333333333', 'LATE',    'FIXED', 150.00, 2);

-- ---------- Billing cycle ----------
-- A consolidated cycle for Jane — loan3 below is attached to it.
INSERT INTO billing_cycle (id, customer_id, cycle_type, consolidated_due_date) VALUES
    ('e1111111-1111-1111-1111-111111111111', 'a1111111-1111-1111-1111-111111111111', 'CONSOLIDATED', CURRENT_DATE + 20);

-- ---------- Loans ----------

-- loan1: Jane, lump-sum, OPEN, not yet due. Normal in-progress loan.
INSERT INTO loan (id, customer_id, product_id, billing_cycle_id, principal, state, origination_date, due_date, created_at) VALUES
    ('f1111111-1111-1111-1111-111111111111', 'a1111111-1111-1111-1111-111111111111', 'c1111111-1111-1111-1111-111111111111',
     NULL, 10000.00, 'OPEN', CURRENT_DATE - 25, CURRENT_DATE + 5, now());
INSERT INTO applied_fee (id, loan_id, fee_type, amount, applied_date) VALUES
    ('11111111-0001-0001-0001-000000000001', 'f1111111-1111-1111-1111-111111111111', 'SERVICE', 500.0000, CURRENT_DATE - 25);

-- loan2: Jane, lump-sum, deliberately left OPEN despite being past due.
-- Trigger POST /api/v1/sweep-jobs/run and this flips to OVERDUE, gets its
-- LATE fee applied, and fires an OVERDUE_NOTICE — a live demo of the sweep job.
INSERT INTO loan (id, customer_id, product_id, billing_cycle_id, principal, state, origination_date, due_date, created_at) VALUES
    ('f1111111-1111-1111-1111-111111111112', 'a1111111-1111-1111-1111-111111111111', 'c1111111-1111-1111-1111-111111111111',
     NULL, 5000.00, 'OPEN', CURRENT_DATE - 40, CURRENT_DATE - 10, now());
INSERT INTO applied_fee (id, loan_id, fee_type, amount, applied_date) VALUES
    ('11111111-0001-0001-0001-000000000002', 'f1111111-1111-1111-1111-111111111112', 'SERVICE', 500.0000, CURRENT_DATE - 40);

-- loan3: Jane, installment, OPEN, on the consolidated billing cycle above
-- (its own due_date matches the cycle, independent of the per-installment schedule).
INSERT INTO loan (id, customer_id, product_id, billing_cycle_id, principal, state, origination_date, due_date, created_at) VALUES
    ('f1111111-1111-1111-1111-111111111113', 'a1111111-1111-1111-1111-111111111111', 'c2222222-2222-2222-2222-222222222222',
     'e1111111-1111-1111-1111-111111111111', 9000.00, 'OPEN', CURRENT_DATE - 5, CURRENT_DATE + 20, now());
INSERT INTO applied_fee (id, loan_id, fee_type, amount, applied_date) VALUES
    ('11111111-0001-0001-0001-000000000003', 'f1111111-1111-1111-1111-111111111113', 'SERVICE', 225.0000, CURRENT_DATE - 5);
INSERT INTO installment (id, loan_id, sequence, amount_due, due_date, paid) VALUES
    ('22222222-0001-0001-0001-000000000001', 'f1111111-1111-1111-1111-111111111113', 1, 3000.00, CURRENT_DATE - 5 + INTERVAL '1 month', false),
    ('22222222-0001-0001-0001-000000000002', 'f1111111-1111-1111-1111-111111111113', 2, 3000.00, CURRENT_DATE - 5 + INTERVAL '2 month', false),
    ('22222222-0001-0001-0001-000000000003', 'f1111111-1111-1111-1111-111111111113', 3, 3000.00, CURRENT_DATE - 5 + INTERVAL '3 month', false);

-- loan4: Jane, lump-sum, CLOSED — fully repaid (principal 3000 + service fee
-- 500 = 3500 repaid in one go). Its limit reservation has already been released.
INSERT INTO loan (id, customer_id, product_id, billing_cycle_id, principal, state, origination_date, due_date, created_at) VALUES
    ('f1111111-1111-1111-1111-111111111114', 'a1111111-1111-1111-1111-111111111111', 'c1111111-1111-1111-1111-111111111111',
     NULL, 3000.00, 'CLOSED', CURRENT_DATE - 35, CURRENT_DATE - 5, now());
INSERT INTO applied_fee (id, loan_id, fee_type, amount, applied_date) VALUES
    ('11111111-0001-0001-0001-000000000004', 'f1111111-1111-1111-1111-111111111114', 'SERVICE', 500.0000, CURRENT_DATE - 35);
INSERT INTO repayment (id, loan_id, amount, paid_date) VALUES
    ('33333333-0001-0001-0001-000000000001', 'f1111111-1111-1111-1111-111111111114', 3500.00, CURRENT_DATE - 3);

-- loan5: Peter, short-term product with a DAILY fee, OPEN and not yet due.
-- Trigger the sweep job daily and watch DAILY fees accrue on this one.
INSERT INTO loan (id, customer_id, product_id, billing_cycle_id, principal, state, origination_date, due_date, created_at) VALUES
    ('f2222222-2222-2222-2222-222222222221', 'a2222222-2222-2222-2222-222222222222', 'c3333333-3333-3333-3333-333333333333',
     NULL, 2000.00, 'OPEN', CURRENT_DATE - 3, CURRENT_DATE + 4, now());
INSERT INTO applied_fee (id, loan_id, fee_type, amount, applied_date) VALUES
    ('11111111-0001-0001-0001-000000000005', 'f2222222-2222-2222-2222-222222222221', 'SERVICE', 100.0000, CURRENT_DATE - 3);

-- loan6: Peter, installment product, CANCELLED before disbursement activity.
-- Its limit reservation has already been released; fee was applied at
-- creation time (fees are not reversed on cancellation).
INSERT INTO loan (id, customer_id, product_id, billing_cycle_id, principal, state, origination_date, due_date, created_at) VALUES
    ('f2222222-2222-2222-2222-222222222222', 'a2222222-2222-2222-2222-222222222222', 'c2222222-2222-2222-2222-222222222222',
     NULL, 4000.00, 'CANCELLED', CURRENT_DATE - 2, CURRENT_DATE - 2 + INTERVAL '3 month', now());
INSERT INTO applied_fee (id, loan_id, fee_type, amount, applied_date) VALUES
    ('11111111-0001-0001-0001-000000000006', 'f2222222-2222-2222-2222-222222222222', 'SERVICE', 100.0000, CURRENT_DATE - 2);

-- ---------- Notification history ----------
-- LOAN_CREATED for loan1, matching the EMAIL+SMS default channel routing,
-- so GET /api/v1/notifications?loanId=... has something to show immediately.
INSERT INTO notification_event (id, loan_id, event_type, channel, status, created_at) VALUES
    ('44444444-0001-0001-0001-000000000001', 'f1111111-1111-1111-1111-111111111111', 'LOAN_CREATED', 'EMAIL', 'SENT', now()),
    ('44444444-0001-0001-0001-000000000002', 'f1111111-1111-1111-1111-111111111111', 'LOAN_CREATED', 'SMS',   'SENT', now());
