-- ============================================================
--  V1: Core lending application schema
-- ============================================================

CREATE TABLE customer (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    full_name   VARCHAR(255) NOT NULL,
    email       VARCHAR(255) NOT NULL UNIQUE,
    phone       VARCHAR(50),
    created_at  TIMESTAMP NOT NULL DEFAULT now()
);

CREATE TABLE loan_limit (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id         UUID NOT NULL UNIQUE REFERENCES customer(id) ON DELETE CASCADE,
    max_amount          NUMERIC(19,4) NOT NULL,
    available_amount    NUMERIC(19,4) NOT NULL
);

CREATE TABLE product (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    name            VARCHAR(255) NOT NULL,
    tenure_type     VARCHAR(20) NOT NULL CHECK (tenure_type IN ('DAYS','MONTHS')),
    tenure_value    INTEGER NOT NULL,
    installment     BOOLEAN NOT NULL DEFAULT false,
    created_at      TIMESTAMP NOT NULL DEFAULT now()
);

CREATE TABLE fee_config (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    product_id          UUID NOT NULL REFERENCES product(id) ON DELETE CASCADE,
    fee_type            VARCHAR(20) NOT NULL CHECK (fee_type IN ('SERVICE','DAILY','LATE')),
    calc_method         VARCHAR(20) NOT NULL CHECK (calc_method IN ('FIXED','PERCENTAGE')),
    value               NUMERIC(19,4) NOT NULL,
    days_after_due      INTEGER
);

CREATE TABLE billing_cycle (
    id                          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id                 UUID NOT NULL REFERENCES customer(id) ON DELETE CASCADE,
    cycle_type                  VARCHAR(20) NOT NULL CHECK (cycle_type IN ('INDIVIDUAL','CONSOLIDATED')),
    consolidated_due_date       DATE
);

CREATE TABLE loan (
    id                  UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    customer_id         UUID NOT NULL REFERENCES customer(id),
    product_id          UUID NOT NULL REFERENCES product(id),
    billing_cycle_id    UUID REFERENCES billing_cycle(id),
    principal           NUMERIC(19,4) NOT NULL,
    state               VARCHAR(20) NOT NULL CHECK (state IN ('OPEN','CLOSED','CANCELLED','OVERDUE','WRITTEN_OFF')),
    origination_date    DATE NOT NULL,
    due_date            DATE NOT NULL,
    created_at          TIMESTAMP NOT NULL DEFAULT now()
);

CREATE TABLE installment (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    loan_id     UUID NOT NULL REFERENCES loan(id) ON DELETE CASCADE,
    sequence    INTEGER NOT NULL,
    amount_due  NUMERIC(19,4) NOT NULL,
    due_date    DATE NOT NULL,
    paid        BOOLEAN NOT NULL DEFAULT false
);

CREATE TABLE repayment (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    loan_id     UUID NOT NULL REFERENCES loan(id) ON DELETE CASCADE,
    amount      NUMERIC(19,4) NOT NULL,
    paid_date   DATE NOT NULL
);

CREATE TABLE applied_fee (
    id              UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    loan_id         UUID NOT NULL REFERENCES loan(id) ON DELETE CASCADE,
    fee_type        VARCHAR(20) NOT NULL CHECK (fee_type IN ('SERVICE','DAILY','LATE')),
    amount          NUMERIC(19,4) NOT NULL,
    applied_date    DATE NOT NULL
);

CREATE TABLE notification_event (
    id          UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    loan_id     UUID NOT NULL REFERENCES loan(id) ON DELETE CASCADE,
    event_type  VARCHAR(30) NOT NULL CHECK (event_type IN
                    ('LOAN_CREATED','DUE_DATE_REMINDER','REPAYMENT_RECEIVED','OVERDUE_NOTICE','LOAN_CLOSED','LOAN_WRITTEN_OFF')),
    channel     VARCHAR(20) NOT NULL CHECK (channel IN ('EMAIL','SMS','PUSH')),
    status      VARCHAR(20) NOT NULL DEFAULT 'PENDING',
    created_at  TIMESTAMP NOT NULL DEFAULT now()
);

-- Indexes for common query patterns
CREATE INDEX idx_loan_customer ON loan(customer_id);
CREATE INDEX idx_loan_state ON loan(state);
CREATE INDEX idx_loan_due_date ON loan(due_date);
CREATE INDEX idx_installment_loan ON installment(loan_id);
CREATE INDEX idx_installment_due_date ON installment(due_date) WHERE paid = false;
CREATE INDEX idx_repayment_loan ON repayment(loan_id);
CREATE INDEX idx_applied_fee_loan ON applied_fee(loan_id);
CREATE INDEX idx_notification_loan ON notification_event(loan_id);
CREATE INDEX idx_notification_status ON notification_event(status);
