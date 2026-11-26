package com.sky.ferry.task;

import com.sky.ferry.service.FerryBookingService;
import com.sky.ferry.service.FerryScheduleService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
@Slf4j
public class FerrySailingTask {
    private final FerryScheduleService schedules;
    private final FerryBookingService bookings;

    @Scheduled(fixedDelayString = "${ferry.sweep.delay-ms:15000}", initialDelayString = "${ferry.sweep.delay-ms:15000}")
    public void synchronizeSailings() {
        for (long id : schedules.findDueSailingIds()) {
            try {
                bookings.sweep(id);
            } catch (RuntimeException ex) {
                log.warn("班次状态同步失败。班次 ID {}", id, ex);
            }
        }
    }
}
