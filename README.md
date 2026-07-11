# Lending App

A simplified Java lending application: loan products, disbursement, repayment,
overdue detection, and event-driven notifications. Built with Spring Boot as a
case study — see [Architecture](#architecture) for the reasoning behind key
decisions, and [Design Decisions & Scope Boundaries](#design-decisions--scope-boundaries)
for a candid list of what's intentionally out of scope.

## Tech Stack

- **Java 17**, **Spring Boot 3.3** (Web, Data JPA, Validation, Scheduling)
- **PostgreSQL 15** — schema and demo data
- **Flyway** — schema migrations (the app creates its own DB structures on
  startup; no manual DDL required)
- **Lombok** — reduces entity/DTO boilerplate
- **JUnit 5 + Mockito + AssertJ** — unit tests

## Prerequisites

- **Java 17+**
- **Maven 3.9+** (no bundled wrapper — install Maven locally, e.g. `brew
  install maven` / `sdk install maven`)
- **Docker** (for Postgres via `docker-compose.yml`) — or a local Postgres 15
  instance

## Quick Start

### 1. Start PostgreSQL

```bash
docker compose up -d
```

This starts Postgres 15 on `localhost:5432` with database `lending`,
user/password `postgres`/`postgres` (see `docker-compose.yml`). Already have
Postgres running locally? Just make sure a `lending` database exists and
update `src/main/resources/application.yml` to match your credentials.

### 2. Run the application

```bash
mvn spring-boot:run
```

On startup, Flyway automatically runs the migrations in
`src/main/resources/db/migration/` — no manual schema setup needed:

- `V1__init_schema.sql` — all core tables
- `V2__notification_templates.sql` — notification template table + seeded default templates

The app starts on `http://localhost:8080`.

### 3. (Optional) Load demo data

```bash
psql -h localhost -U postgres -d lending -f seed-data.sql
```

`seed-data.sql` is deliberately **not** a Flyway migration — demo business
data (sample customers, products, and loans in various states) shouldn't
auto-run in every environment. Run it manually once the app has started and
created the schema. It seeds:

- 2 customers with loan limits
- 3 products covering every fee type (service, daily accrual, late) and both
  tenure types (days, months) and loan structures (lump sum, installment)
- 6 loans across every state (`OPEN`, `CLOSED`, `CANCELLED`), including one
  on a consolidated billing cycle
- **One loan seeded past-due but still `OPEN`** — trigger
  `POST /api/v1/sweep-jobs/run` right after loading the seed data to watch it
  flip to `OVERDUE`, get its late fee applied, and fire an `OVERDUE_NOTICE`
  live. This is the fastest way to see the sweep job actually do something
  without waiting for the 1 AM cron.

### 4. Run tests

```bash
mvn test
```

## Architecture

A layered monolith, structured "package by feature, layer within feature"
rather than package-by-layer:

```
com.tezza.lending
├── product/        Product, FeeConfig — loan product configuration
├── customer/        Customer, LoanLimit — customer records & credit limits
├── loan/            Loan, Installment, Repayment, AppliedFee, BillingCycle
├── notification/    NotificationEvent, NotificationTemplate — event-driven messaging
├── scheduler/       SweepJobService/Scheduler — daily overdue/fee/reminder sweep
└── common/          Shared enums (LoanState, FeeType, ...) and exceptions
```

Each feature package holds its own `controller/`, `service/`, `dto/`,
`exception/`, and entities — so a feature's boundary is a folder, not
scattered across `controllers/`, `services/`, `repositories/` at the top
level. This was chosen so that splitting any feature into its own service
later is mostly "move the folder," not "trace dependencies across five
layer-based packages."

**Why a monolith, not microservices**, despite the brief mentioning
"microservices architecture": building genuinely separate, independently
deployable services for a take-home adds deployment/infra overhead that
doesn't demonstrate anything about domain design — it mostly demonstrates
Docker/K8s config. The package-by-feature structure above is the part that's
actually being evaluated: could this split into services later with minimal
rework? Each feature module only talks to another module through its public
`Service` class (e.g. `LoanService` calls `CustomerService.reserveLoanLimit()`,
never touches `LoanLimitRepository` directly) — that seam is exactly where a
future service boundary would go.

### Data model

Full schema: `src/main/resources/db/migration/V1__init_schema.sql` /
`V2__notification_templates.sql`.

A few decisions worth calling out:

- **Fee configuration is a separate table** (`fee_config`), not columns on
  `product`. A product can have multiple fee types (service, daily, late),
  each with its own calculation method and trigger condition. Adding a new
  fee type to a live product is a plain insert — no migration required. See
  `POST /api/v1/products/{id}/fees`.
- **`installment` (schedule) vs `repayment` (transaction) are separate
  concerns.** Installments are what's *expected* to be paid and when;
  repayments are what was *actually* paid. This separation supports partial
  payments without conflating "what's owed" with "what's been received" —
  the authoritative outstanding balance is always `principal + fees -
  repayments`, independent of installment `paid` flags (which are a
  schedule-tracking convenience, re-derived from cumulative repayments on
  every repayment, not incrementally mutated).
- **Billing cycle is its own entity**, not a flag on `loan`. A consolidated
  cycle spans multiple loans for one customer sharing a single due date, so
  the relationship is loan → cycle, not a property embedded in loan.
  Individual-due-date loans don't reference a billing cycle at all — there's
  nothing to consolidate, so no row is created.
- **Loan state is a Java enum** (`OPEN`, `CLOSED`, `CANCELLED`, `OVERDUE`,
  `WRITTEN_OFF`) with transition validation in `LoanStateManager`, not a
  separate state table. A full state-machine table would be over-engineering
  at this scope; the enum + an explicit transition map is easy to read,
  test, and extend.
- **`applied_fee` is an audit trail, not a derived calculation.** Every time
  a fee fires — service, daily accrual, late — it's written as its own row.
  "Why does this loan owe X" always has a concrete answer: the ledger, not a
  re-derivation.

### Loan state machine

```
        ┌──────┐
        │ OPEN │
        └──┬───┘
   ┌────────┼─────────┐
   ▼        ▼          ▼
CLOSED  CANCELLED   OVERDUE
                     │    │
                     ▼    ▼
                 CLOSED  WRITTEN_OFF
```

`CLOSED`, `CANCELLED`, and `WRITTEN_OFF` are terminal — no outbound
transitions. The full matrix is enforced by `LoanStateManager` and locked in
by `LoanStateManagerTest`.

### Customer loan limit lifecycle

- **Disbursement** reserves the principal against the customer's available
  limit (`LoanLimit.reserve`) *before* the loan is built — if the amount
  exceeds the available limit, nothing else happens.
- **Full repayment or cancellation** releases the reservation back.
- **Write-off does not release it.** An uncollectable balance is still
  unresolved exposure against the customer, not resolved exposure — it
  should keep consuming their limit, not free it back up.

### Sweep job

`SweepJobService` runs daily (default `01:00`, configurable via
`lending.sweep.cron` in `application.yml`) and, in one pass over every
`OPEN`/`OVERDUE` loan:

1. Transitions `OPEN` loans past their due date to `OVERDUE` (and fires
   `OVERDUE_NOTICE`).
2. Applies daily fee accrual to every active loan with a `DAILY` fee
   configured (idempotent per loan/day — safe to re-run).
3. Applies late fees to loans now `OVERDUE` — including ones that transitioned
   in the *same* pass, so a loan doesn't wait a full extra day for its late
   fee to catch up.
4. Separately, sends `DUE_DATE_REMINDER` to loans due within the next 3 days.

`POST /api/v1/sweep-jobs/run` triggers it on demand — useful for demoing
without waiting on the cron (see [Quick Start step 3](#3-optional-load-demo-data)).

### Notifications

Event-driven: `LOAN_CREATED`, `DUE_DATE_REMINDER`, `REPAYMENT_RECEIVED`,
`OVERDUE_NOTICE`, `LOAN_CLOSED`, `LOAN_WRITTEN_OFF`. Each event type routes to
a configurable set of channels (`EMAIL`/`SMS`/`PUSH`) and resolves a
DB-backed, editable template (`{name}`, `{amount}`, `{dueDate}`, `{balance}`
placeholders) — see `notification_template` table and the template
management endpoints below. Channel dispatch is a log-line abstraction
(`NotificationService#dispatch`) standing in for a real
SendGrid/Twilio/FCM integration, per the case study's "you don't need real
SMS/email integration" instruction.

Notification failures are **swallowed, not propagated** — a missing template
or dispatch error is a support-queue problem, not a reason to roll back the
loan transaction that triggered it.

## API Reference

All endpoints are versioned under `/api/v1`. Base URL: `http://localhost:8080`.

Errors follow a consistent envelope ([RFC 7807](https://www.rfc-editor.org/rfc/rfc7807)
`ProblemDetail`) regardless of which module or exception type raised them:

```json
{
  "type": "about:blank",
  "title": "Customer Not Found",
  "status": 404,
  "detail": "Customer not found with id: 3f2a...",
  "errorCode": "CUSTOMER_NOT_FOUND",
  "resource": "Customer",
  "identifier": "3f2a...",
  "timestamp": "2026-07-02T10:04:11.123Z",
  "path": "/api/v1/customers/3f2a..."
}
```

### Customers

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/v1/customers` | Create a customer + initial loan limit |
| `GET` | `/api/v1/customers` | List all customers |
| `GET` | `/api/v1/customers/{id}` | Get a customer |
| `GET` | `/api/v1/customers/{id}/loan-limit` | Get a customer's loan limit |
| `PATCH` | `/api/v1/customers/{id}/loan-limit` | Update the max loan limit |

<details>
<summary><code>POST /api/v1/customers</code> — request/response</summary>

```json
// Request
{
  "fullName": "Jane Mwangi",
  "email": "jane.mwangi@example.com",
  "phone": "+254712345678",
  "initialLoanLimit": 100000.00
}

// 201 Response
{
  "id": "a1111111-1111-1111-1111-111111111111",
  "fullName": "Jane Mwangi",
  "email": "jane.mwangi@example.com",
  "phone": "+254712345678",
  "createdAt": "2026-07-02T10:00:00Z"
}
```
</details>

### Products

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/v1/products` | Create a product, optionally with fee configs |
| `GET` | `/api/v1/products` | List all products |
| `GET` | `/api/v1/products/{id}` | Get a product with its fee configs |
| `POST` | `/api/v1/products/{id}/fees` | Add a fee config to an existing product |
| `DELETE` | `/api/v1/products/{id}/fees/{feeConfigId}` | Remove a fee config |

<details>
<summary><code>POST /api/v1/products</code> — request/response</summary>

```json
// Request
{
  "name": "30-Day Salary Advance",
  "tenureType": "DAYS",
  "tenureValue": 30,
  "installment": false,
  "feeConfigs": [
    { "feeType": "SERVICE", "calcMethod": "FIXED", "value": 500.00 },
    { "feeType": "LATE", "calcMethod": "FIXED", "value": 300.00, "daysAfterDue": 5 }
  ]
}

// 201 Response
{
  "id": "c1111111-1111-1111-1111-111111111111",
  "name": "30-Day Salary Advance",
  "tenureType": "DAYS",
  "tenureValue": 30,
  "installment": false,
  "feeConfigs": [
    { "id": "...", "feeType": "SERVICE", "calcMethod": "FIXED", "value": 500.00, "daysAfterDue": null },
    { "id": "...", "feeType": "LATE", "calcMethod": "FIXED", "value": 300.00, "daysAfterDue": 5 }
  ],
  "createdAt": "2026-07-02T10:00:00Z"
}
```

Note: `daysAfterDue` is only valid on `LATE` fees — the API rejects it on
`SERVICE`/`DAILY` fees, and rejects a `LATE` fee without it.
</details>

### Loans

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/v1/loans` | Disburse a loan |
| `GET` | `/api/v1/loans/{id}` | Get full loan detail (installments, repayments, fees) |
| `GET` | `/api/v1/loans?customerId=` | List a customer's loans (summary view) |
| `POST` | `/api/v1/loans/{id}/repayments` | Record a repayment |
| `POST` | `/api/v1/loans/{id}/cancel` | Cancel a loan (from `OPEN`) |
| `POST` | `/api/v1/loans/{id}/write-off` | Write off a loan (from `OVERDUE`) |

<details>
<summary><code>POST /api/v1/loans</code> — request/response</summary>

```json
// Request
{
  "customerId": "a1111111-1111-1111-1111-111111111111",
  "productId": "c1111111-1111-1111-1111-111111111111",
  "principal": 10000.00,
  "billingCycleType": "INDIVIDUAL"
}

// 201 Response (abridged)
{
  "id": "f1111111-1111-1111-1111-111111111111",
  "customerId": "a1111111-1111-1111-1111-111111111111",
  "productId": "c1111111-1111-1111-1111-111111111111",
  "principal": 10000.00,
  "outstandingBalance": 10500.00,
  "state": "OPEN",
  "originationDate": "2026-07-02",
  "dueDate": "2026-08-01",
  "installments": [],
  "repayments": [],
  "appliedFees": [
    { "id": "...", "feeType": "SERVICE", "amount": 500.0000, "appliedDate": "2026-07-02" }
  ],
  "createdAt": "2026-07-02T10:00:00Z"
}
```

`billingCycleType` is optional (defaults to `INDIVIDUAL`). Pass
`"CONSOLIDATED"` to attach the loan to the customer's existing consolidated
cycle, or create one if this is their first.
</details>

### Notifications

| Method | Path | Description |
|---|---|---|
| `GET` | `/api/v1/notifications?loanId=` | Notification audit trail for a loan |
| `GET` | `/api/v1/notification-templates` | List all templates |
| `GET` | `/api/v1/notification-templates/{eventType}` | Get one template |
| `PUT` | `/api/v1/notification-templates/{eventType}` | Update a template's message body |

`{eventType}` is one of `LOAN_CREATED`, `DUE_DATE_REMINDER`,
`REPAYMENT_RECEIVED`, `OVERDUE_NOTICE`, `LOAN_CLOSED`, `LOAN_WRITTEN_OFF`.

### Sweep job

| Method | Path | Description |
|---|---|---|
| `POST` | `/api/v1/sweep-jobs/run` | Manually trigger the daily sweep, returns a summary |

```json
// Response
{
  "ranFor": "2026-07-02",
  "activeLoansProcessed": 4,
  "loansTransitionedToOverdue": 1,
  "dueDateRemindersSent": 0
}
```

## Testing

```bash
mvn test
```

Unit tests focus on business logic rather than framework wiring — services
are tested with Mockito against their repository/collaborator dependencies,
using real (not mocked) domain services where that gives a more realistic
test (e.g. `LoanServiceTest` uses a real `FeeCalculationEngine` and
`LoanStateManager`, mocking only the repositories and cross-module
`CustomerService`/`ProductService`/`NotificationService`).

| Test class | Covers |
|---|---|
| `CustomerServiceTest` | Customer creation, duplicate-email rejection, loan limit reserve/release math |
| `ProductServiceTest` | Product/fee creation, the `LATE`-requires-`daysAfterDue` validation rule |
| `LoanServiceTest` | Disbursement, limit reservation, both billing cycle paths, repayment allocation, cancel/write-off |
| `FeeCalculationEngineTest` | Fee calculation, idempotency, the late-fee day-counting regression (see below) |
| `InstallmentScheduleGeneratorTest` | Equal-split scheduling, rounding-remainder absorption, due-date cadence |
| `LoanStateManagerTest` | Every valid/invalid state transition, exhaustively |
| `NotificationServiceTest` | Template resolution/substitution, failure-swallowing behavior, template CRUD |
| `SweepJobServiceTest` | Overdue transitions, fee accrual ordering, due-date reminders, summary counts |

## Design Decisions & Scope Boundaries

Being upfront about what's a deliberate simplification versus what's a gap,
rather than letting either pass silently:

- **Configurable notification rules** (per the brief: "based on loan product,
  customer segment, and individual customer preferences") — currently
  channel routing is configurable per *event type* only
  (`NotificationService.DEFAULT_CHANNELS`). Per-customer/per-product
  preferences would need a new preference table that doesn't exist yet;
  documented as the natural next extension point rather than bolted on.
- **`LOAN_CANCELLED` has no notification** — there's no such event type, and
  cancellation isn't in the brief's explicit list of trigger events ("loan
  creation, due date reminders, repayment acknowledgments, overdue notices").
- **Consolidated billing cycles and installment schedules**: for an
  installment product on a consolidated cycle, only the loan's overall/final
  due date is overridden to match the cycle — the per-installment schedule
  still follows the product's own tenure. The brief doesn't specify how a
  multi-installment schedule should collapse onto one shared date, so this
  was the least-surprising interpretation rather than an unstated one.
- **A real bug found and fixed during integration**: `FeeCalculationEngine`
  originally computed days-overdue via `LocalDate.until(...).getDays()`,
  which returns a `Period` and only reports the day-of-month component after
  normalizing into years/months/days — a loan 40 days overdue would
  normalize to "1 month, 9 days" and report `9`, silently under-counting past
  the first month. Fixed to `ChronoUnit.DAYS.between(...)`; regression test
  in `FeeCalculationEngineTest`.
