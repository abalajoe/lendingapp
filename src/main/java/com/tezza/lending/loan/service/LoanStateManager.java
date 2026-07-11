package com.tezza.lending.loan.service;

import com.tezza.lending.common.LoanState;
import com.tezza.lending.common.exception.InvalidStateTransitionException;
import com.tezza.lending.loan.Loan;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.Map;
import java.util.Set;

@Slf4j
@Component
public class LoanStateManager {

    /**
     * Valid transitions map: from state → allowed target states.
     * Any transition not listed here is illegal.
     */
    private static final Map<LoanState, Set<LoanState>> VALID_TRANSITIONS = Map.of(
            LoanState.OPEN,       Set.of(LoanState.CLOSED, LoanState.CANCELLED, LoanState.OVERDUE),
            LoanState.OVERDUE,    Set.of(LoanState.CLOSED, LoanState.WRITTEN_OFF),
            LoanState.CLOSED,     Set.of(),
            LoanState.CANCELLED,  Set.of(),
            LoanState.WRITTEN_OFF, Set.of()
    );

    public void transition(Loan loan, LoanState targetState) {
        LoanState currentState = loan.getState();
        Set<LoanState> allowed = VALID_TRANSITIONS.getOrDefault(currentState, Set.of());

        if (!allowed.contains(targetState)) {
            throw new InvalidStateTransitionException(currentState, targetState);
        }

        log.info("Loan {} transitioning from {} to {}", loan.getId(), currentState, targetState);
        loan.setState(targetState);
    }

    public boolean canTransition(Loan loan, LoanState targetState) {
        return VALID_TRANSITIONS
                .getOrDefault(loan.getState(), Set.of())
                .contains(targetState);
    }
}