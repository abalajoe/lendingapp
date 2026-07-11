package com.tezza.lending.scheduler.controller;

import com.tezza.lending.scheduler.dto.SweepJobDTO.SweepSummary;
import com.tezza.lending.scheduler.service.SweepJobService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/sweep-jobs")
@RequiredArgsConstructor
public class SweepJobController {

    private final SweepJobService sweepJobService;

    /**
     * Manually triggers the sweep job. Primarily for demoing/testing the
     * overdue-detection and fee-accrual flow on demand rather than waiting
     * for the scheduled cron run.
     */
    @PostMapping("/run")
    public ResponseEntity<SweepSummary> runSweep() {
        return ResponseEntity.ok(sweepJobService.runDailySweep());
    }
}
