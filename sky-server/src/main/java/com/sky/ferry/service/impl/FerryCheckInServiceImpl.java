package com.sky.ferry.service.impl;

import com.sky.dto.FerryOperations.CheckIn;
import com.sky.exception.BusinessException;
import com.sky.enumeration.FerryRole;
import com.sky.ferry.mapper.FerryCheckInMapper;
import com.sky.ferry.mapper.FerryScheduleMapper;
import com.sky.ferry.mapper.FerryBookingMapper;
import com.sky.ferry.service.FerryCheckInService;
import com.sky.result.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static com.sky.ferry.service.impl.FerryServiceSupport.*;

@Service
@RequiredArgsConstructor
public class FerryCheckInServiceImpl implements FerryCheckInService {
    private final FerryCheckInMapper mapper;
    private final FerryScheduleMapper schedules;
    private final FerryBookingMapper bookings;

    @Override
    public List<Map<String, Object>> preview(long sailing, String number) {
        String query = required(number, "票号或订单号", 40);
        List<Map<String, Object>> tickets = mapper.lookupTickets(query);
        if (tickets.isEmpty()) {
            throw BusinessException.missing("船票或订单不存在");
        }
        LocalDateTime current = now();
        for (Map<String, Object> ticket : tickets) {
            String error = checkError(ticket, sailing, current);
            ticket.put("eligible", error == null);
            ticket.put("reason", error);
        }
        return tickets;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> confirm(CheckIn input, long inspector) {
        if (input.sailingId == null || input.sailingId <= 0) {
            throw BusinessException.badRequest("请选择当前班次");
        }
        long sailing = input.sailingId;
        String number = required(input.ticketNo, "票号", 40);
        found(schedules.lockSailing(sailing), "班次");
        Map<String, Object> ticket = found(mapper.findCheckInTicket(number), "船票");
        LocalDateTime current = now();
        String error = checkError(ticket, sailing, current);
        if (error != null) {
            throw BusinessException.conflict(error);
        }
        long ticketId = id(ticket, "id");
        if (mapper.markTicketCheckedIn(ticketId) != 1) {
            throw BusinessException.conflict("船票状态已改变，请重新查询");
        }
        mapper.insertCheckIn(ticketId, inspector, current);
        bookings.markOrderCheckedIn(ticketId);
        ticket.put("status", "CHECKED_IN");
        ticket.put("checkedAt", current);
        return ticket;
    }

    @Override
    public PageResult<Map<String, Object>> records(long sailing, int page, int size) {
        return page(page, size,
                () -> mapper.countCheckInRecords(sailing),
                rowOffset -> mapper.pageCheckInRecords(sailing, rowOffset, size));
    }

    @Override
    public Map<String, Object> counts(long sailing) {
        if (schedules.findSailingId(sailing) == null) {
            throw BusinessException.missing("班次不存在");
        }
        return mapper.findCheckInStatistics(sailing);
    }

    @Override
    public PageResult<Map<String, Object>> personal(long user, String status, int page, int size) {
        LocalDateTime current = now();
        return page(page, size,
                () -> mapper.countPersonalTickets(user, status, current),
                rowOffset -> mapper.pagePersonalTickets(user, status, current, rowOffset, size));
    }

    @Override
    public Map<String, Object> personalTicket(long user, String number) {
        return printableTicket(user, FerryRole.PASSENGER, number);
    }

    @Override
    public String printTicket(long user, FerryRole role, String ticketNo) {
        Map<String, Object> ticket = printableTicket(user, role, ticketNo);
        return "<!doctype html><html lang='zh-CN'><meta charset='UTF-8'><title>轮渡船票</title>"
                + "<style>body{font:16px sans-serif;margin:24px}article{border:1px solid #aaa;padding:24px;max-width:34em}"
                + "aside{border:1px dashed #555;padding:24px;text-align:center}</style><article><h1>轮渡船票</h1>"
                + "<p>" + escape(ticket,"originPort") + " → " + escape(ticket,"destinationPort") + "</p>"
                + "<p>班次 " + escape(ticket,"sailingNo") + "</p><p>发船 " + escape(ticket,"departureAt") + "</p>"
                + "<p>乘客 " + escape(ticket,"passengerName") + " · 座位 " + escape(ticket,"seatNo") + "</p>"
                + "<p>船票状态 " + escape(ticket,"travelStatus") + "</p>"
                + "<aside>二维码占位<br>票号 " + escape(ticket,"ticketNo") + "</aside></article></html>";
    }

    private static String escape(Map<String, Object> ticket, String property) {
        return HtmlUtils.htmlEscape(String.valueOf(ticket.get(property)));
    }

    private Map<String, Object> printableTicket(long user, FerryRole role, String number) {
        return found(mapper.findPrintableTicket(user, number, now(), role.name()), "船票");
    }

    private static String checkError(Map<String, Object> ticket, long sailing, LocalDateTime current) {
        if (id(ticket, "sailingId") != sailing) {
            return "船票不属于当前班次";
        }
        String status = text(ticket, "status");
        if ("REFUNDED".equals(status) || "EXCHANGED".equals(status)) {
            return "船票已退票或改签";
        }
        if ("CHECKED_IN".equals(status) || "COMPLETED".equals(status)) {
            return "船票已检票";
        }
        if (!time(ticket, "departureAt").isAfter(current) || !"ON_SALE".equals(ticket.get("sailingStatus"))) {
            return "船票已过期或班次已取消";
        }
        if (!"PAID".equals(status) || !"PAID".equals(ticket.get("orderStatus"))) {
            return "船票未支付或订单已取消";
        }
        return null;
    }
}
