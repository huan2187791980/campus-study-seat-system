package com.campus.seat.service;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
public class SeatScheduleTask {
    private static final Logger log = LoggerFactory.getLogger(SeatScheduleTask.class);
    private final ReservationService reservationService;
    private final DailyOccupancyBootstrapService dailyOccupancyBootstrapService;

    public SeatScheduleTask(ReservationService reservationService,
                            DailyOccupancyBootstrapService dailyOccupancyBootstrapService) {
        this.reservationService = reservationService;
        this.dailyOccupancyBootstrapService = dailyOccupancyBootstrapService;
    }

    /**
     * 每30秒自动扫描一次：跨天自动维护当日基础活跃数据、未签到超时释放、暂离超时释放、到点自动签退、候补超时顺延
     */
    @Scheduled(fixedDelay = 30000L, initialDelay = 15000L)
    public void sweepReservations() {
        try {
            dailyOccupancyBootstrapService.checkDailyRollover();
            reservationService.runLifecycleSweep();
        } catch (Exception e) {
            log.error("Seat lifecycle sweep error", e);
        }
    }
}
