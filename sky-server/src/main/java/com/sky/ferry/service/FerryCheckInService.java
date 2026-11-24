package com.sky.ferry.service;

import com.sky.exception.BusinessException;
import com.sky.enumeration.FerryRole;
import com.sky.ferry.mapper.FerryStore;
import com.sky.result.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

import static com.sky.ferry.mapper.FerryStore.*;
import static com.sky.ferry.service.FerryValidation.*;

@Service
@RequiredArgsConstructor
public class FerryCheckInService {
    private static final String TICKET_FROM = "FROM ticket t JOIN booking_order o ON o.id=t.order_id "
            + "JOIN sailing s ON s.id=t.sailing_id JOIN ferry_route r ON r.id=s.route_id "
            + "JOIN sailing_seat ss ON ss.id=t.sailing_seat_id JOIN vessel_seat vs ON vs.id=ss.vessel_seat_id ";
    private static final String TICKET_SELECT = "SELECT t.id,t.ticket_no,t.status,t.sailing_id,t.passenger_name,t.fare,"
            + "t.ticket_no AS qr_payload,o.order_no,o.status AS order_status,s.status AS sailing_status,s.sailing_no,s.departure_at,"
            + "s.arrival_at,vs.seat_no,r.origin_port,r.destination_port ";
    private final FerryStore data;
    private final FerryScheduleService schedules;

    public List<Map<String, Object>> preview(long sailing, String number) {
        String query = required(number, "票号或订单号", 40);
        List<Map<String, Object>> tickets = data.list(TICKET_SELECT + TICKET_FROM
                + "WHERE t.ticket_no=:number OR o.order_no=:number ORDER BY t.id", "number", query);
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

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> confirm(long sailing, String ticketNo, long inspector) {
        String number = required(ticketNo, "票号", 40);
        schedules.lockSailing(sailing);
        Map<String, Object> ticket = found(data.get(TICKET_SELECT + TICKET_FROM + "WHERE t.ticket_no=:number",
                "number", number), "船票");
        LocalDateTime current = now();
        String error = checkError(ticket, sailing, current);
        if (error != null) {
            throw BusinessException.conflict(error);
        }
        long ticketId = id(ticket, "id");
        if (data.update("UPDATE ticket SET status='CHECKED_IN' WHERE id=:id AND status='PAID'", "id", ticketId) != 1) {
            throw BusinessException.conflict("船票状态已改变，请重新查询");
        }
        data.update("INSERT INTO ticket_checkin(ticket_id,inspector_id,checked_at) VALUES(:id,:operator,:now)",
                "id", ticketId, "operator", inspector, "now", current);
        data.update("UPDATE booking_order o JOIN ticket t ON t.order_id=o.id SET o.status='CHECKED_IN' "
                + "WHERE t.id=:id AND o.status='PAID' AND NOT EXISTS "
                + "(SELECT 1 FROM ticket pending WHERE pending.order_id=o.id AND pending.status='PAID')", "id", ticketId);
        ticket.put("status", "CHECKED_IN");
        ticket.put("checkedAt", current);
        return ticket;
    }

    public PageResult<Map<String, Object>> records(long sailing, int page, int size) {
        return data.page("SELECT c.id,c.checked_at,c.inspector_id,u.real_name AS inspector_name,t.passenger_name,t.ticket_no,vs.seat_no",
                "FROM ticket_checkin c JOIN ticket t ON t.id=c.ticket_id JOIN ferry_user u ON u.id=c.inspector_id "
                        + "JOIN sailing_seat ss ON ss.id=t.sailing_seat_id JOIN vessel_seat vs ON vs.id=ss.vessel_seat_id "
                        + "WHERE t.sailing_id=:id", "ORDER BY c.checked_at DESC,c.id DESC", page, size, "id", sailing);
    }

    public Map<String, Object> counts(long sailing) {
        found(data.get("SELECT id FROM sailing WHERE id=:id", "id", sailing), "班次");
        return data.get("SELECT COUNT(*) AS sold_count,COUNT(CASE WHEN c.id IS NOT NULL THEN 1 END) AS checked_count,"
                + "COUNT(CASE WHEN c.id IS NULL THEN 1 END) AS unchecked_count "
                + "FROM ticket t LEFT JOIN ticket_checkin c ON c.ticket_id=t.id WHERE t.sailing_id=:id "
                + "AND t.status IN ('PAID','CHECKED_IN','COMPLETED')", "id", sailing);
    }

    public PageResult<Map<String, Object>> personal(long user, String status, int page, int size) {
        String derived = ticketState();
        return data.page(TICKET_SELECT + "," + derived + " AS travel_status,c.checked_at",
                TICKET_FROM + "LEFT JOIN ticket_checkin c ON c.ticket_id=t.id WHERE o.buyer_id=:user "
                        + "AND o.paid_at IS NOT NULL AND (:status IS NULL OR " + derived + "=:status)",
                "ORDER BY s.departure_at DESC,t.id DESC", page, size, "user", user, "status", status, "now", now());
    }

    public Map<String, Object> personalTicket(long user, String number) {
        return printableTicket(user, FerryRole.PASSENGER, number);
    }

    public Map<String, Object> printableTicket(long user, FerryRole role, String number) {
        String access = role == FerryRole.ADMIN ? "1=1" : role == FerryRole.CLERK ? "o.seller_id=:user" : "o.buyer_id=:user";
        return found(data.get(TICKET_SELECT + "," + ticketState() + " AS travel_status,c.checked_at " + TICKET_FROM
                + "LEFT JOIN ticket_checkin c ON c.ticket_id=t.id WHERE " + access + " AND t.ticket_no=:number AND o.paid_at IS NOT NULL",
                "user", user, "number", number, "now", now()), "船票");
    }

    private static String ticketState() {
        return "CASE WHEN t.status='PAID' AND s.departure_at<=:now THEN 'EXPIRED' "
                + "WHEN t.status='PAID' THEN 'WAITING_CHECK_IN' WHEN t.status='COMPLETED' THEN 'CHECKED_IN' ELSE t.status END";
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
