-- ============================================================
--  V2: Notification template management
--  Templates were previously hardcoded in NotificationService.
--  Moving them to a table lets them be viewed/edited via the API
--  (see NotificationTemplateController) without a code deploy.
-- ============================================================

CREATE TABLE notification_template (
    id           UUID PRIMARY KEY DEFAULT gen_random_uuid(),
    event_type   VARCHAR(30) NOT NULL UNIQUE CHECK (event_type IN
                    ('LOAN_CREATED','DUE_DATE_REMINDER','REPAYMENT_RECEIVED','OVERDUE_NOTICE','LOAN_CLOSED','LOAN_WRITTEN_OFF')),
    body         TEXT NOT NULL,
    updated_at   TIMESTAMP NOT NULL DEFAULT now()
);

INSERT INTO notification_template (event_type, body) VALUES
    ('LOAN_CREATED',       'Dear {name}, your loan of {amount} has been disbursed. Due date: {dueDate}.'),
    ('DUE_DATE_REMINDER',  'Dear {name}, your loan repayment of {amount} is due on {dueDate}. Please ensure timely payment.'),
    ('REPAYMENT_RECEIVED', 'Dear {name}, we have received your repayment of {amount}. Outstanding balance: {balance}.'),
    ('OVERDUE_NOTICE',     'Dear {name}, your loan is overdue. Outstanding balance: {balance}. Please contact us immediately.'),
    ('LOAN_CLOSED',        'Dear {name}, congratulations! Your loan has been fully repaid and closed.'),
    ('LOAN_WRITTEN_OFF',   'Dear {name}, your loan of {amount} has been written off. Please contact us to discuss next steps.');
