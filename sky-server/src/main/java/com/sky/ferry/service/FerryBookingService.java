package com.sky.ferry.service;

import com.sky.dto.FerryOperations.Booking;
import com.sky.dto.FerryOperations.Exchange;
import com.sky.dto.FerryOperations.Passenger;
import com.sky.enumeration.FerryRole;
import com.sky.exception.BusinessException;
import com.sky.ferry.mapper.FerryStore;
import com.sky.result.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.stream.Collectors;

import static com.sky.ferry.mapper.FerryStore.*;
import static com.sky.ferry.service.FerryValidation.*;

@Service
@RequiredArgsConstructor
public class FerryBookingService {
    private static final BigDecimal REFUND_FEE = new BigDecimal("0.20");
    private static final String ORDER_FROM = "FROM booking_order o JOIN sailing s ON s.id=o.sailing_id "
            + "JOIN ferry_route r ON r.id=s.route_id JOIN vessel v ON v.id=s.vessel_id ";
    private static final String ORDER_FIELDS = "SELECT o.*,s.sailing_no,s.departure_at,s.arrival_at,r.name AS route_name,"
            + "r.origin_port,r.destination_port,v.name AS vessel_name ";
    private static final String TICKET_FIELDS = "SELECT t.id,t.ticket_no,t.status,t.sailing_seat_id,t.passenger_name,"
            + "t.identity_no,t.mobile,t.fare,vs.seat_no ";
    private final FerryStore data;
    private final FerryScheduleService schedules;

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> hold(long sailingId, long actor, List<Long> requested) {
        Map<String, Object> sailing = schedules.lockSailing(sailingId);
        LocalDateTime current = now();
        requireOnSale(sailing, current);
        Map<String, Object> policy = policy();
        List<Long> seats = seatIds(requested, id(policy, "maxTickets"), true);
        expire(sailingId, current, false);
        data.update("UPDATE sailing_seat SET status='AVAILABLE',held_by=NULL,expires_at=NULL "
                + "WHERE sailing_id=:id AND order_id IS NULL AND held_by=:actor", "id", sailingId, "actor", actor);
        LocalDateTime deadline = deadline(current, time(sailing, "departureAt"), id(policy, "selectionMinutes"));
        if (!seats.isEmpty()) {
            validateSeats(sailingId, seats, actor, false);
            data.update("UPDATE sailing_seat SET status='HELD',held_by=:actor,expires_at=:deadline "
                    + "WHERE sailing_id=:id AND id IN (:seats)", "actor", actor, "deadline", deadline,
                    "id", sailingId, "seats", seats);
        }
        return args("seatIds", seats, "fare", money(sailing, "fare"),
                "totalAmount", money(sailing, "fare").multiply(BigDecimal.valueOf(seats.size())), "expiresAt", deadline);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> create(Booking input, long actor, FerryRole role, boolean counter) {
        long sailingId = positive(input.sailingId, "班次");
        Map<String, Object> sailing = schedules.lockSailing(sailingId);
        LocalDateTime current = now();
        requireOnSale(sailing, current);
        Map<String, Object> policy = policy();
        List<Passenger> passengers = input.passengers;
        if (passengers == null || passengers.isEmpty() || passengers.stream().anyMatch(java.util.Objects::isNull)) {
            throw BusinessException.badRequest("请填写乘客资料");
        }
        List<Long> seats = seatIds(passengers.stream().map(p -> p.seatId).collect(Collectors.toList()),
                id(policy, "maxTickets"), false);
        Long buyer = counter ? input.buyerId : Long.valueOf(actor);
        if (counter && buyer != null && data.count("SELECT COUNT(*) FROM ferry_user WHERE id=:id "
                + "AND role='PASSENGER' AND enabled=1 AND deleted_at IS NULL", "id", buyer) == 0) {
            throw BusinessException.badRequest("关联乘客账号不存在或不可用");
        }
        expire(sailingId, current, false);
        validateSeats(sailingId, seats, actor, !counter);
        LocalDateTime expiresAt = deadline(current, time(sailing, "departureAt"), id(policy, "paymentMinutes"));
        long orderId = insertOrder(sailing, buyer, counter ? actor : null, passengers.size(), current, expiresAt, counter);
        for (Passenger person : passengers) {
            insertTicket(orderId, sailing, person, counter, counter ? "PAID" : "PENDING");
        }
        if (counter) {
            markSold(orderId, seats);
        } else {
            data.update("UPDATE sailing_seat SET status='HELD',held_by=:actor,expires_at=:deadline,order_id=:order "
                            + "WHERE id IN (:seats)", "actor", actor, "deadline", expiresAt, "order", orderId, "seats", seats);
        }
        return detail(orderId, actor, role);
    }

    public PageResult<Map<String, Object>> orders(long actor, FerryRole role, String status, Long sailingId, LocalDate date,
                             String passenger, int page, int size) {
        String scope = scope(role);
        return data.page(ORDER_FIELDS, ORDER_FROM + "WHERE " + scope
                        + " AND (:status IS NULL OR o.status=:status) AND (:sailing IS NULL OR o.sailing_id=:sailing)"
                        + " AND (:date IS NULL OR (o.created_at>=:date AND o.created_at<DATE_ADD(:date,INTERVAL 1 DAY)))"
                        + " AND (:passenger IS NULL OR EXISTS (SELECT 1 FROM ticket t WHERE t.order_id=o.id"
                        + " AND LOCATE(:passenger,t.passenger_name)>0))",
                "ORDER BY o.created_at DESC,o.id DESC", page, size, "actor", actor, "status", status, "sailing", sailingId,
                "date", date, "passenger", passenger);
    }

    public Map<String, Object> detail(long id, long actor, FerryRole role) {
        Map<String, Object> order = found(data.get(ORDER_FIELDS + ORDER_FROM + "WHERE o.id=:id AND " + scope(role),
                "id", id, "actor", actor), "订单");
        order.put("tickets", data.list(TICKET_FIELDS + ",refund.refund_amount,refund.fee,refund.reason AS refund_reason,refund.refunded_at "
                + "FROM ticket t JOIN sailing_seat ss ON ss.id=t.sailing_seat_id JOIN vessel_seat vs ON vs.id=ss.vessel_seat_id "
                + "LEFT JOIN ticket_refund refund ON refund.ticket_id=t.id WHERE t.order_id=:id ORDER BY t.id", "id", id));
        return order;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> pay(long orderId, long actor, FerryRole role) {
        long sailingId = findSailing(orderId, actor, role);
        Map<String, Object> sailing = schedules.lockSailing(sailingId);
        Map<String, Object> order = lockOrder(orderId, actor, role);
        String status = text(order, "status");
        if (Arrays.asList("PAID", "CHECKED_IN", "COMPLETED").contains(status)) {
            return detail(orderId, actor, role);
        }
        LocalDateTime current = now();
        requireOnSale(sailing, current);
        if (!"PENDING".equals(status) || !time(order, "paymentDeadline").isAfter(current)) {
            throw BusinessException.conflict("订单已取消或支付超时");
        }
        List<Long> seats = data.list("SELECT id FROM sailing_seat WHERE order_id=:order AND status='HELD' AND expires_at>:now "
                + "ORDER BY id FOR UPDATE", "order", orderId, "now", current).stream()
                .map(row -> id(row, "id")).collect(Collectors.toList());
        long tickets = data.count("SELECT COUNT(*) FROM ticket WHERE order_id=:order AND status='PENDING'", "order", orderId);
        if (tickets == 0 || seats.size() != tickets) {
            throw BusinessException.conflict("订单座位锁定已失效");
        }
        data.update("UPDATE booking_order SET status='PAID',paid_at=:now WHERE id=:order", "now", current, "order", orderId);
        data.update("UPDATE ticket SET status='PAID' WHERE order_id=:order AND status='PENDING'", "order", orderId);
        markSold(orderId, seats);
        return detail(orderId, actor, role);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void cancelOrder(long orderId, long actor, FerryRole role) {
        schedules.lockSailing(findSailing(orderId, actor, role));
        Map<String, Object> order = lockOrder(orderId, actor, role);
        if ("CANCELLED".equals(order.get("status"))) {
            return;
        }
        if (!"PENDING".equals(order.get("status"))) {
            throw BusinessException.conflict("仅待支付订单可取消");
        }
        cancelPending(java.util.Collections.singletonList(orderId));
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> refund(long orderId, long actor, FerryRole role, String reason) {
        Map<String, Object> sailing = schedules.lockSailing(findSailing(orderId, actor, role));
        Map<String, Object> order = lockOrder(orderId, actor, role);
        String explanation = required(reason, "退款原因", 255);
        LocalDateTime current = now();
        if ("REFUNDED".equals(order.get("status"))) {
            return detail(orderId, actor, role);
        }
        requireOnSale(sailing, current);
        List<Map<String, Object>> tickets = unpaidOrCheckedGuard(order);
        boolean chargeFee = time(sailing, "departureAt").isBefore(current.plusHours(2));
        refundTickets(orderId, actor, explanation, tickets, chargeFee, current);
        return detail(orderId, actor, role);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> exchange(long orderId, long actor, FerryRole role, Exchange input) {
        long oldSailingId = findSailing(orderId, actor, role);
        long newSailingId = positive(input.sailingId, "新班次");
        if (oldSailingId == newSailingId) {
            throw BusinessException.badRequest("请选择不同的班次");
        }
        Map<String, Object> first = schedules.lockSailing(Math.min(oldSailingId, newSailingId));
        Map<String, Object> second = schedules.lockSailing(Math.max(oldSailingId, newSailingId));
        Map<String, Object> oldSailing = oldSailingId < newSailingId ? first : second;
        Map<String, Object> newSailing = oldSailingId < newSailingId ? second : first;
        Map<String, Object> oldOrder = lockOrder(orderId, actor, role);
        LocalDateTime current = now();
        requireOnSale(oldSailing, current);
        requireOnSale(newSailing, current);
        if (time(oldSailing, "departureAt").isBefore(current.plusHours(1))) {
            throw BusinessException.conflict("距原班次发船不足 1 小时");
        }
        List<Map<String, Object>> oldTickets = unpaidOrCheckedGuard(oldOrder);
        List<Long> seats = seatIds(input.seatIds, oldTickets.size(), false);
        if (seats.size() != oldTickets.size()) {
            throw BusinessException.badRequest("改签座位数量须与原订单票数一致");
        }
        expire(newSailingId, current, false);
        validateSeats(newSailingId, seats, actor, false);
        Number oldBuyer = (Number) oldOrder.get("buyerId");
        Number oldSeller = (Number) oldOrder.get("sellerId");
        long newOrderId = insertOrder(newSailing, oldBuyer == null ? null : oldBuyer.longValue(),
                oldSeller == null ? null : oldSeller.longValue(), seats.size(), current, current, true);
        for (int index = 0; index < seats.size(); index++) {
            Map<String, Object> oldTicket = oldTickets.get(index);
            Passenger passenger = new Passenger();
            passenger.seatId = seats.get(index);
            passenger.passengerName = text(oldTicket, "passengerName");
            passenger.identityNo = text(oldTicket, "identityNo");
            passenger.mobile = text(oldTicket, "mobile");
            long ticket = insertTicket(newOrderId, newSailing, passenger, oldSeller != null, "PAID");
            data.update("INSERT INTO ticket_change(old_ticket_id,new_ticket_id,operator_id,fare_difference,changed_at) "
                            + "VALUES (:old,:new,:actor,:difference,:now)", "old", id(oldTicket, "id"), "new", ticket,
                    "actor", actor, "difference", money(newSailing, "fare").subtract(money(oldTicket, "fare")), "now", current);
        }
        data.update("UPDATE ticket SET status='EXCHANGED' WHERE order_id=:id", "id", orderId);
        data.update("UPDATE booking_order SET status='EXCHANGED' WHERE id=:id", "id", orderId);
        releaseOrders(java.util.Collections.singletonList(orderId));
        markSold(newOrderId, seats);
        Map<String, Object> result = detail(newOrderId, actor, role);
        result.put("fareDifference", money(result, "totalAmount").subtract(money(oldOrder, "totalAmount")));
        return result;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void cancelSailing(long sailingId, long operator) {
        Map<String, Object> sailing = schedules.lockSailing(sailingId);
        String status = text(sailing, "status");
        if ("CANCELLED".equals(status)) {
            return;
        }
        LocalDateTime current = now();
        if (!Arrays.asList("DRAFT", "ON_SALE").contains(status) || !time(sailing, "departureAt").isAfter(current)) {
            throw BusinessException.conflict("已发船的班次无法取消");
        }
        expire(sailingId, current, true);
        List<Map<String, Object>> paid = data.list("SELECT * FROM booking_order WHERE sailing_id=:id "
                + "AND status IN ('PAID','CHECKED_IN') ORDER BY id FOR UPDATE", "id", sailingId);
        for (Map<String, Object> order : paid) {
            long orderId = id(order, "id");
            refundTickets(orderId, operator, "班次取消，全额退款", tickets(orderId), false, current);
            Number recipient = (Number) order.get("buyerId");
            if (recipient == null) {
                recipient = (Number) order.get("sellerId");
            }
            if (recipient != null) {
                data.update("INSERT INTO user_notice(user_id,order_id,message,created_at) VALUES (:user,:order,:message,:now)",
                        "user", recipient, "order", orderId, "message", "班次 " + sailing.get("sailingNo") + " 已取消，订单已全额退款",
                        "now", current);
            }
        }
        data.update("UPDATE sailing SET status='CANCELLED' WHERE id=:id", "id", sailingId);
    }

    public PageResult<Map<String, Object>> notices(long actor, int page, int size) {
        return data.page("SELECT id,order_id,message,created_at,read_at", "FROM user_notice WHERE user_id=:user",
                "ORDER BY created_at DESC,id DESC", page, size, "user", actor);
    }

    public void markNoticeRead(long id, long actor) {
        if (data.update("UPDATE user_notice SET read_at=COALESCE(read_at,:now) WHERE id=:id AND user_id=:user",
                "now", now(), "id", id, "user", actor) == 0
                && data.count("SELECT COUNT(*) FROM user_notice WHERE id=:id AND user_id=:user", "id", id, "user", actor) == 0) {
            throw BusinessException.missing("通知不存在");
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void sweep(long sailingId) {
        Map<String, Object> sailing = schedules.lockSailing(sailingId);
        LocalDateTime current = now();
        String status = text(sailing, "status");
        if ("DRAFT".equals(status) && !time(sailing, "departureAt").isAfter(current)) {
            data.update("UPDATE sailing SET status='CANCELLED' WHERE id=:id", "id", sailingId);
        }
        if ("ON_SALE".equals(status) || "DEPARTED".equals(status)) {
            boolean departed = !time(sailing, "departureAt").isAfter(current);
            expire(sailingId, current, departed);
            if (!time(sailing, "arrivalAt").isAfter(current)) {
                data.update("UPDATE sailing SET status='COMPLETED' WHERE id=:id", "id", sailingId);
                data.update("UPDATE booking_order SET status='COMPLETED' WHERE sailing_id=:id AND status IN ('PAID','CHECKED_IN')", "id", sailingId);
                data.update("UPDATE ticket SET status='COMPLETED' WHERE sailing_id=:id AND status='CHECKED_IN'", "id", sailingId);
            } else if (departed && "ON_SALE".equals(status)) {
                data.update("UPDATE sailing SET status='DEPARTED' WHERE id=:id", "id", sailingId);
            }
        }
    }

    private void expire(long sailing, LocalDateTime current, boolean close) {
        List<Long> pending = data.list("SELECT id FROM booking_order WHERE sailing_id=:id AND status='PENDING' "
                + "AND (:close=1 OR payment_deadline<=:now) ORDER BY id FOR UPDATE", "id", sailing, "close", close, "now", current)
                .stream().map(row -> id(row, "id")).collect(Collectors.toList());
        cancelPending(pending);
        data.update("UPDATE sailing_seat SET status='AVAILABLE',held_by=NULL,expires_at=NULL "
                        + "WHERE sailing_id=:id AND status='HELD' AND order_id IS NULL AND (:close=1 OR expires_at<=:now)",
                "id", sailing, "close", close, "now", current);
    }

    private void cancelPending(List<Long> orders) {
        if (orders.isEmpty()) {
            return;
        }
        data.update("UPDATE ticket SET status='CANCELLED' WHERE order_id IN (:orders) AND status='PENDING'", "orders", orders);
        data.update("UPDATE booking_order SET status='CANCELLED' WHERE id IN (:orders) AND status='PENDING'", "orders", orders);
        releaseOrders(orders);
    }

    private void refundTickets(long order, long operator, String reason, List<Map<String, Object>> tickets,
                               boolean chargeFee, LocalDateTime current) {
        for (Map<String, Object> ticket : tickets) {
            BigDecimal fare = money(ticket, "fare");
            BigDecimal fee = chargeFee ? fare.multiply(REFUND_FEE).setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            data.update("INSERT INTO ticket_refund(ticket_id,operator_id,reason,refund_amount,fee,refunded_at) "
                            + "VALUES (:ticket,:actor,:reason,:refund,:fee,:now)", "ticket", id(ticket, "id"), "actor", operator,
                    "reason", reason, "refund", fare.subtract(fee), "fee", fee, "now", current);
        }
        data.update("UPDATE ticket SET status='REFUNDED' WHERE order_id=:order", "order", order);
        data.update("UPDATE booking_order SET status='REFUNDED' WHERE id=:order", "order", order);
        releaseOrders(java.util.Collections.singletonList(order));
    }

    private void releaseOrders(List<Long> orders) {
        data.update("UPDATE sailing_seat SET status='AVAILABLE',held_by=NULL,expires_at=NULL,order_id=NULL "
                + "WHERE order_id IN (:orders)", "orders", orders);
    }

    private List<Map<String, Object>> tickets(long orderId) {
        return data.list("SELECT * FROM ticket WHERE order_id=:id ORDER BY id FOR UPDATE", "id", orderId);
    }

    private List<Map<String, Object>> unpaidOrCheckedGuard(Map<String, Object> order) {
        if (!"PAID".equals(order.get("status"))) {
            throw BusinessException.conflict("仅已支付、未检票的订单可退票或改签");
        }
        List<Map<String, Object>> tickets = tickets(id(order, "id"));
        if (tickets.isEmpty() || tickets.stream().anyMatch(ticket -> !"PAID".equals(ticket.get("status")))) {
            throw BusinessException.conflict("订单包含已检票或无效船票");
        }
        return tickets;
    }

    private static String scope(FerryRole role) {
        if (role == FerryRole.ADMIN) {
            return "1=1";
        }
        return role == FerryRole.CLERK ? "o.seller_id=:actor" : "o.buyer_id=:actor";
    }

    private long findSailing(long order, long actor, FerryRole role) {
        return id(found(data.get("SELECT o.sailing_id FROM booking_order o WHERE o.id=:id AND " + scope(role),
                "id", order, "actor", actor), "订单"), "sailingId");
    }

    private Map<String, Object> lockOrder(long order, long actor, FerryRole role) {
        return found(data.get("SELECT o.* FROM booking_order o WHERE o.id=:id AND " + scope(role) + " FOR UPDATE",
                "id", order, "actor", actor), "订单");
    }

    private long insertOrder(Map<String, Object> sailing, Long buyer, Long seller, int count,
                             LocalDateTime current, LocalDateTime deadline, boolean paid) {
        return data.insert("INSERT INTO booking_order(order_no,sailing_id,buyer_id,seller_id,status,total_amount,"
                        + "created_at,payment_deadline,paid_at) VALUES (:number,:sailing,:buyer,:seller,:status,:total,:now,:deadline,:paid)",
                "number", reference(), "sailing", id(sailing, "id"), "buyer", buyer, "seller", seller,
                "status", paid ? "PAID" : "PENDING", "total", money(sailing, "fare").multiply(BigDecimal.valueOf(count)),
                "now", current, "deadline", deadline, "paid", paid ? current : null);
    }

    private long insertTicket(long order, Map<String, Object> sailing, Passenger person, boolean counter, String status) {
        String name = required(person.passengerName, "乘客姓名", 64);
        String identity = required(person.identityNo, "身份证号", 18).toUpperCase(Locale.ROOT);
        String mobile = person.mobile == null || person.mobile.trim().isEmpty() ? null : person.mobile.trim();
        if (!identity.matches("[0-9]{17}[0-9X]") || (mobile == null ? !counter : !mobile.matches("1[3-9][0-9]{9}"))) {
            throw BusinessException.badRequest("乘客身份证或手机号格式错误");
        }
        try {
            return data.insert("INSERT INTO ticket(ticket_no,order_id,sailing_id,sailing_seat_id,passenger_name,identity_no,mobile,fare,status) "
                            + "VALUES (:number,:order,:sailing,:seat,:name,:identity,:mobile,:fare,:status)",
                    "number", reference(), "order", order, "sailing", id(sailing, "id"), "seat", person.seatId,
                    "name", name, "identity", identity, "mobile", mobile, "fare", money(sailing, "fare"), "status", status);
        } catch (DuplicateKeyException ex) {
            throw BusinessException.conflict("同一身份证在同一班次已有有效船票，或座位已售");
        }
    }

    private void markSold(long order, List<Long> seats) {
        data.update("UPDATE sailing_seat SET status='SOLD',held_by=NULL,expires_at=NULL,order_id=:order "
                + "WHERE id IN (:seats)", "order", order, "seats", seats);
    }

    private static List<Long> seatIds(List<Long> input, long maximum, boolean emptyAllowed) {
        if (input == null || (!emptyAllowed && input.isEmpty()) || input.size() > maximum
                || input.stream().anyMatch(id -> id == null || id <= 0) || new HashSet<>(input).size() != input.size()) {
            throw BusinessException.badRequest("座位数量无效或包含重复座位");
        }
        return new ArrayList<>(new TreeSet<>(input));
    }

    private void validateSeats(long sailing, List<Long> seats, long actor, boolean mustHold) {
        List<Map<String, Object>> rows = data.list("SELECT id,status,held_by,order_id FROM sailing_seat "
                + "WHERE sailing_id=:sailing AND id IN (:seats) ORDER BY id FOR UPDATE", "sailing", sailing, "seats", seats);
        if (rows.size() != seats.size()) {
            throw BusinessException.badRequest("包含不属于该班次的座位");
        }
        for (Map<String, Object> row : rows) {
            boolean heldByActor = "HELD".equals(row.get("status")) && row.get("orderId") == null
                    && row.get("heldBy") != null && id(row, "heldBy") == actor;
            if (!heldByActor && (mustHold || !"AVAILABLE".equals(row.get("status")))) {
                throw BusinessException.conflict("座位不可用或锁座已过期");
            }
        }
    }

    private Map<String, Object> policy() {
        return found(data.get("SELECT * FROM booking_policy WHERE id=1"), "售票规则");
    }

    private static void requireOnSale(Map<String, Object> sailing, LocalDateTime current) {
        if (!"ON_SALE".equals(sailing.get("status")) || !time(sailing, "departureAt").isAfter(current)) {
            throw BusinessException.conflict("班次已停止售票或已发船");
        }
    }

    private static LocalDateTime deadline(LocalDateTime current, LocalDateTime departure, long minutes) {
        LocalDateTime expiration = current.plusMinutes(minutes);
        return expiration.isBefore(departure) ? expiration : departure;
    }
}
