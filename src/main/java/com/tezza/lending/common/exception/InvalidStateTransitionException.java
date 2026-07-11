package com.tezza.lending.common.exception;

import com.tezza.lending.common.LoanState;

public class InvalidStateTransitionException extends RuntimeException {
    public InvalidStateTransitionException(LoanState from, LoanState to) {
        super("Invalid loan state transition from " + from + " to " + to);
    }
}