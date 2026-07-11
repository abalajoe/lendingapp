package com.tezza.lending.loan.service;

import com.tezza.lending.common.BillingCycleType;
import com.tezza.lending.common.LoanState;
import com.tezza.lending.common.NotificationEventType;
import com.tezza.lending.common.TenureType;
import com.tezza.lending.common.exception.BusinessException;
import com.tezza.lending.customer.Customer;
import com.tezza.lending.customer.service.CustomerService;
import com.tezza.lending.loan.BillingCycle;
import com.tezza.lending.loan.BillingCycleRepository;
import com.tezza.lending.loan.Installment;
import com.tezza.lending.loan.Loan;
import com.tezza.lending.loan.LoanRepository;
import com.tezza.lending.loan.Repayment;
import com.tezza.lending.loan.dto.LoanDTO.*;
import com.tezza.lending.loan.exception.LoanNotFoundException;
import com.tezza.lending.notification.service.NotificationService;
import com.tezza.lending.product.Product;
import com.tezza.lending.product.service.ProductService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

@Slf4j
@Service
@RequiredArgsConstructor
public class LoanService {

    private final LoanRepository loanRepository;
    private final BillingCycleRepository billingCycleRepository;
    private final CustomerService customerService;
    private final ProductService productService;
    private final FeeCalculationEngine feeCalculationEngine;
    private final InstallmentScheduleGenerator installmentScheduleGenerator;
    private final LoanStateManager loanStateManager;
    private final NotificationService notificationService;

    @Transactional
    public LoanResponse disburseLoan(DisburseLoanRequest request) {
        Customer customer = customerService.findCustomerById(request.customerId());
        Product product = productService.findProductWithFeesById(request.productId());

        // Reserve against the customer's limit before anything else is built —
        // if this fails (BusinessException), nothing else in this method has
        // side effects yet, so there's nothing to unwind.
        customerService.reserveLoanLimit(customer.getId(), request.principal());

        LocalDate originationDate = LocalDate.now();
        LocalDate dueDate = computeDueDate(originationDate, product);

        Loan loan = Loan.builder()
                .customer(customer)
                .product(product)
                .principal(request.principal())
                .state(LoanState.OPEN)
                .originationDate(originationDate)
                .dueDate(dueDate)
                .build();

        BillingCycleType cycleType = request.billingCycleType() == null
                ? BillingCycleType.INDIVIDUAL
                : request.billingCycleType();

        if (cycleType == BillingCycleType.CONSOLIDATED) {
            BillingCycle billingCycle = attachConsolidatedBillingCycle(customer, dueDate);
            loan.setBillingCycle(billingCycle);
            // All loans on a consolidated cycle share the cycle's due date.
            // Note: for installment products, this overrides only the loan's
            // overall/final due date — the individual installment schedule
            // below is still generated per the product's own tenure, since
            // the case study doesn't specify how a per-installment schedule
            // should collapse onto a single consolidated date.
            loan.setDueDate(billingCycle.getConsolidatedDueDate());
        }

        if (product.isInstallment()) {
            installmentScheduleGenerator.generate(loan).forEach(loan::addInstallment);
        }

        feeCalculationEngine.applyServiceFee(loan);

        loan = loanRepository.save(loan);
        log.info("Disbursed loan {} for customer {} (principal={}, product={})",
                loan.getId(), customer.getId(), request.principal(), product.getName());
        notificationService.notify(loan, NotificationEventType.LOAN_CREATED);
        return toResponse(loan);
    }

    @Transactional(readOnly = true)
    public LoanResponse getLoan(UUID id) {
        return toResponse(findLoanWithDetails(id));
    }

    @Transactional(readOnly = true)
    public List<LoanSummaryResponse> getLoansByCustomer(UUID customerId) {
        customerService.findCustomerById(customerId); // 404s consistently if the customer doesn't exist
        return loanRepository.findByCustomerId(customerId).stream().map(this::toSummary).toList();
    }

    @Transactional
    public LoanResponse repay(UUID loanId, RepayLoanRequest request) {
        Loan loan = findLoanWithDetails(loanId);

        if (loan.getState() != LoanState.OPEN && loan.getState() != LoanState.OVERDUE) {
            throw new BusinessException("Cannot record a repayment for a loan in state " + loan.getState());
        }

        Repayment repayment = Repayment.builder()
                .amount(request.amount())
                .paidDate(LocalDate.now())
                .build();
        loan.addRepayment(repayment);

        reconcileInstallments(loan);

        boolean justClosed = false;
        if (loan.outstandingBalance().compareTo(BigDecimal.ZERO) <= 0) {
            loanStateManager.transition(loan, LoanState.CLOSED);
            customerService.releaseLoanLimit(loan.getCustomer().getId(), loan.getPrincipal());
            justClosed = true;
        }

        loan = loanRepository.save(loan);
        log.info("Recorded repayment of {} on loan {} (state={}, outstanding={})",
                request.amount(), loanId, loan.getState(), loan.outstandingBalance());

        notificationService.notify(loan, NotificationEventType.REPAYMENT_RECEIVED);
        if (justClosed) {
            notificationService.notify(loan, NotificationEventType.LOAN_CLOSED);
        }
        return toResponse(loan);
    }

    @Transactional
    public LoanResponse cancelLoan(UUID loanId) {
        Loan loan = findLoanWithDetails(loanId);
        loanStateManager.transition(loan, LoanState.CANCELLED);
        customerService.releaseLoanLimit(loan.getCustomer().getId(), loan.getPrincipal());
        loan = loanRepository.save(loan);
        log.info("Cancelled loan {}", loanId);
        return toResponse(loan);
    }

    @Transactional
    public LoanResponse writeOffLoan(UUID loanId) {
        Loan loan = findLoanWithDetails(loanId);
        loanStateManager.transition(loan, LoanState.WRITTEN_OFF);
        // Deliberately NOT releasing the loan limit reservation: a written-off
        // balance is uncollected exposure, not resolved exposure, so it should
        // keep consuming the customer's limit rather than freeing it back up.
        loan = loanRepository.save(loan);
        log.info("Wrote off loan {}", loanId);
        notificationService.notify(loan, NotificationEventType.LOAN_WRITTEN_OFF);
        return toResponse(loan);
    }

    public Loan findLoanWithDetails(UUID id) {
        return loanRepository.findByIdWithDetails(id)
                .orElseThrow(() -> new LoanNotFoundException(id));
    }

    private LocalDate computeDueDate(LocalDate start, Product product) {
        return product.getTenureType() == TenureType.MONTHS
                ? start.plusMonths(product.getTenureValue())
                : start.plusDays(product.getTenureValue());
    }

    private BillingCycle attachConsolidatedBillingCycle(Customer customer, LocalDate proposedDueDate) {
        return billingCycleRepository.findByCustomerIdAndCycleType(customer.getId(), BillingCycleType.CONSOLIDATED)
                .orElseGet(() -> billingCycleRepository.save(
                        BillingCycle.builder()
                                .customer(customer)
                                .cycleType(BillingCycleType.CONSOLIDATED)
                                .consolidatedDueDate(proposedDueDate)
                                .build()));
    }

    /**
     * Re-derives each installment's paid flag from cumulative repayments,
     * rather than incrementally mutating it per-repayment. This keeps the
     * schedule a pure function of "how much has been repaid so far", which
     * is simpler to reason about and avoids double-application bugs — the
     * authoritative balance (Loan#outstandingBalance) never depends on these
     * flags anyway; they're a schedule-tracking convenience only.
     */
    private void reconcileInstallments(Loan loan) {
        if (loan.getInstallments().isEmpty()) {
            return; // lump-sum loan, no schedule to reconcile
        }

        BigDecimal totalRepaid = loan.getRepayments().stream()
                .map(Repayment::getAmount)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        BigDecimal remaining = totalRepaid;
        for (Installment installment : loan.getInstallments().stream()
                .sorted(Comparator.comparing(Installment::getSequence)).toList()) {
            if (remaining.compareTo(installment.getAmountDue()) >= 0) {
                installment.setPaid(true);
                remaining = remaining.subtract(installment.getAmountDue());
            } else {
                installment.setPaid(false);
            }
        }
    }

    private LoanResponse toResponse(Loan loan) {
        List<InstallmentResponse> installments = loan.getInstallments().stream()
                .sorted(Comparator.comparing(Installment::getSequence))
                .map(i -> new InstallmentResponse(i.getId(), i.getSequence(), i.getAmountDue(), i.getDueDate(), i.getPaid()))
                .toList();
        List<RepaymentResponse> repayments = loan.getRepayments().stream()
                .map(r -> new RepaymentResponse(r.getId(), r.getAmount(), r.getPaidDate()))
                .toList();
        List<AppliedFeeResponse> fees = loan.getAppliedFees().stream()
                .map(f -> new AppliedFeeResponse(f.getId(), f.getFeeType(), f.getAmount(), f.getAppliedDate()))
                .toList();

        return new LoanResponse(
                loan.getId(),
                loan.getCustomer().getId(),
                loan.getProduct().getId(),
                loan.getPrincipal(),
                loan.outstandingBalance(),
                loan.getState(),
                loan.getOriginationDate(),
                loan.getDueDate(),
                installments,
                repayments,
                fees,
                loan.getCreatedAt());
    }

    private LoanSummaryResponse toSummary(Loan loan) {
        return new LoanSummaryResponse(
                loan.getId(), loan.getState(), loan.getPrincipal(), loan.outstandingBalance(), loan.getDueDate());
    }
}
