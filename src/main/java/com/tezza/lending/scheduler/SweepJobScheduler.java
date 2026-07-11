package com.tezza.lending.scheduler;

import com.tezza.lending.scheduler.service.SweepJobService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@RequiredArgsConstructor
public class SweepJobScheduler {

    private final SweepJobService sweepJobService;

    /**
     * Runs daily at 01:00 server time by default. Override with
     * {@code lending.sweep.cron} in application.yml (e.g. for more frequent
     * runs in a demo/dev environment).
     */
    @Scheduled(cron = "${lending.sweep.cron:0 0 1 * * *}")
    public void runScheduledSweep() {
        sweepJobService.runDailySweep();
    }
}
