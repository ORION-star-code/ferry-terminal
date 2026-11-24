package com.sky.ferry.service;

import com.sky.ferry.mapper.FerryStore;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import static com.sky.ferry.mapper.FerryStore.id;
import static com.sky.ferry.mapper.FerryStore.now;

@Component
@RequiredArgsConstructor
@Slf4j
public class FerrySailingTask {
    private final FerryStore data;
    private final FerryBookingService bookings;

    @Scheduled(fixedDelayString = "${ferry.sweep.delay-ms:15000}", initialDelayString = "${ferry.sweep.delay-ms:15000}")
    public void synchronizeSailings() {
        data.list("SELECT s.id FROM sailing s WHERE s.deleted=0 AND ((s.status IN ('DRAFT','ON_SALE') AND s.departure_at<=:now) "
                + "OR (s.status='DEPARTED' AND s.arrival_at<=:now) OR (s.status='ON_SALE' AND ("
                + "EXISTS (SELECT 1 FROM sailing_seat ss WHERE ss.sailing_id=s.id AND ss.status='HELD' AND ss.expires_at<=:now) "
                + "OR EXISTS (SELECT 1 FROM booking_order o WHERE o.sailing_id=s.id AND o.status='PENDING' AND o.payment_deadline<=:now)))) "
                + "ORDER BY s.departure_at,s.id LIMIT 100", "now", now()).forEach(sailing -> {
            long id = id(sailing, "id");
            try {
                bookings.sweep(id);
            } catch (RuntimeException ex) {
                log.warn("班次状态同步失败。班次 ID {}", id, ex);
            }
        });
    }
}
