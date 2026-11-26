package com.sky.ferry.service;

import com.sky.dto.FerryOperations.Booking;
import com.sky.dto.FerryOperations.Exchange;
import com.sky.dto.FerryOperations.TicketNoticeLookup;
import com.sky.enumeration.FerryRole;
import com.sky.result.PageResult;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface FerryBookingService {
    Map<String, Object> hold(long sailingId, long actor, List<Long> requested);

    Map<String, Object> create(Booking input, long actor, FerryRole role, boolean counter);

    PageResult<Map<String, Object>> orders(long actor, FerryRole role, String status, Long sailingId, LocalDate date,
                             String passenger, int page, int size);

    Map<String, Object> detail(long id, long actor, FerryRole role);

    Map<String, Object> pay(long orderId, long actor, FerryRole role);

    void cancelOrder(long orderId, long actor, FerryRole role);

    Map<String, Object> refund(long orderId, long actor, FerryRole role, String reason);

    Map<String, Object> exchange(long orderId, long actor, FerryRole role, Exchange input);

    void cancelSailing(long sailingId, long operator);

    PageResult<Map<String, Object>> notices(long actor, int page, int size);

    void markNoticeRead(long id, long actor);

    Map<String, Object> ticketCancellationNotice(TicketNoticeLookup input);

    void sweep(long sailingId);
}
