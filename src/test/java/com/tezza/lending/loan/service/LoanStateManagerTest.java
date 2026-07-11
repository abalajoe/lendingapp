package com.tezza.lending.loan.service;

import com.tezza.lending.common.LoanState;
import com.tezza.lending.common.TenureType;
import com.tezza.lending.common.exception.InvalidStateTransitionException;
import com.tezza.lending.customer.Customer;
import com.tezza.lending.loan.Loan;
import com.tezza.lending.product.Product;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.math.BigDecimal;
import java.time.Instant;
import java.time.LocalDate;
import java.util.EnumSet;
import java.util.Set;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class LoanStateManagerTest {

    private final LoanStateManager stateManager = new LoanStateManager();

    @Test
    void openLoan_canTransitionToClosedCancelledOrOverdue() {
        assertThat(transitionSucceeds(LoanState.OPEN, LoanState.CLOSED)).isTrue();
        assertThat(transitionSucceeds(LoanState.OPEN, LoanState.CANCELLED)).isTrue();
        assertThat(transitionSucceeds(LoanState.OPEN, LoanState.OVERDUE)).isTrue();
    }

    @Test
    void openLoan_cannotTransitionDirectlyToWrittenOff() {
        assertThatThrownBy(() -> stateManager.transition(loanIn(LoanState.OPEN), LoanState.WRITTEN_OFF))
                .isInstanceOf(InvalidStateTransitionException.class);
    }

    @Test
    void overdueLoan_canTransitionToClosedOrWrittenOff() {
        assertThat(transitionSucceeds(LoanState.OVERDUE, LoanState.CLOSED)).isTrue();
        assertThat(transitionSucceeds(LoanState.OVERDUE, LoanState.WRITTEN_OFF)).isTrue();
    }

    @Test
    void overdueLoan_cannotTransitionBackToOpenOrToCancelled() {
        assertThatThrownBy(() -> stateManager.transition(loanIn(LoanState.OVERDUE), LoanState.OPEN))
                .isInstanceOf(InvalidStateTransitionException.class);
        assertThatThrownBy(() -> stateManager.transition(loanIn(LoanState.OVERDUE), LoanState.CANCELLED))
                .isInstanceOf(InvalidStateTransitionException.class);
    }

    @ParameterizedTest
    @EnumSource(value = LoanState.class, names = {"CLOSED", "CANCELLED", "WRITTEN_OFF"})
    void terminalStates_haveNoValidOutboundTransitions(LoanState terminalState) {
        for (LoanState target : LoanState.values()) {
            assertThatThrownBy(() -> stateManager.transition(loanIn(terminalState), target))
                    .as("%s -> %s should be rejected", terminalState, target)
                    .isInstanceOf(InvalidStateTransitionException.class);
        }
    }

    @Test
    void canTransition_matchesTransitionBehaviorWithoutMutatingState() {
        Loan loan = loanIn(LoanState.OPEN);

        assertThat(stateManager.canTransition(loan, LoanState.CLOSED)).isTrue();
        assertThat(stateManager.canTransition(loan, LoanState.WRITTEN_OFF)).isFalse();
        // canTransition must not have side effects
        assertThat(loan.getState()).isEqualTo(LoanState.OPEN);
    }

    @Test
    void invalidStateTransitionException_messageNamesBothStates() {
        assertThatThrownBy(() -> stateManager.transition(loanIn(LoanState.CLOSED), LoanState.OPEN))
                .hasMessageContaining("CLOSED")
                .hasMessageContaining("OPEN");
    }

    /**
     * Exhaustively confirms the transition map matches the documented state
     * machine exactly — this fails loudly if a transition is ever silently
     * added or removed.
     */
    @Test
    void fullTransitionMatrixMatchesTheDocumentedStateMachine() {
        Set<LoanState> openTargets = allowedTargets(LoanState.OPEN);
        assertThat(openTargets).containsExactlyInAnyOrder(LoanState.CLOSED, LoanState.CANCELLED, LoanState.OVERDUE);

        Set<LoanState> overdueTargets = allowedTargets(LoanState.OVERDUE);
        assertThat(overdueTargets).containsExactlyInAnyOrder(LoanState.CLOSED, LoanState.WRITTEN_OFF);

        for (LoanState terminal : Set.of(LoanState.CLOSED, LoanState.CANCELLED, LoanState.WRITTEN_OFF)) {
            assertThat(allowedTargets(terminal)).isEmpty();
        }
    }

    private Set<LoanState> allowedTargets(LoanState from) {
        Set<LoanState> allowed = EnumSet.noneOf(LoanState.class);
        for (LoanState target : LoanState.values()) {
            if (stateManager.canTransition(loanIn(from), target)) {
                allowed.add(target);
            }
        }
        return allowed;
    }

    private boolean transitionSucceeds(LoanState from, LoanState to) {
        Loan loan = loanIn(from);
        stateManager.transition(loan, to);
        return loan.getState() == to;
    }

    private Loan loanIn(LoanState state) {
        Customer customer = Customer.builder().id(UUID.randomUUID()).fullName("Jane").email("jane@x.com")
                .createdAt(Instant.now()).build();
        Product product = Product.builder().id(UUID.randomUUID()).name("Test Product")
                .tenureType(TenureType.DAYS).tenureValue(30).installment(false)
                .createdAt(Instant.now()).build();
        return Loan.builder()
                .id(UUID.randomUUID()).customer(customer).product(product)
                .principal(new BigDecimal("1000.00")).state(state)
                .originationDate(LocalDate.now().minusDays(30)).dueDate(LocalDate.now())
                .createdAt(Instant.now()).build();
    }
}
