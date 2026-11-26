package com.sky.ferry.service.impl;

import com.sky.dto.FerryOperations.Booking;
import com.sky.dto.FerryOperations.Exchange;
import com.sky.dto.FerryOperations.Passenger;
import com.sky.dto.FerryOperations.TicketNoticeLookup;
import com.sky.enumeration.FerryRole;
import com.sky.exception.BusinessException;
import com.sky.ferry.mapper.FerryBookingMapper;
import com.sky.ferry.mapper.FerryScheduleMapper;
import com.sky.ferry.mapper.FerryAccountMapper;
import com.sky.ferry.service.FerryBookingService;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

import static com.sky.ferry.service.impl.FerryServiceSupport.*;

@Service
@RequiredArgsConstructor
public class FerryBookingServiceImpl implements FerryBookingService {
    private static final BigDecimal REFUND_FEE = new BigDecimal("0.20");
    private static final Pattern RANDOM_TICKET_NUMBER = Pattern.compile("[0-9a-f]{12}4[0-9a-f]{3}[89ab][0-9a-f]{15}");
    private static final Pattern IDENTITY_NUMBER = Pattern.compile("[0-9]{17}[0-9X]");
    private final FerryBookingMapper mapper;
    private final FerryScheduleMapper schedules;
    private final FerryAccountMapper accounts;

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> hold(long sailingId, long actor, List<Long> requested) {
        Map<String, Object> sailing = lockSailing(sailingId);
        LocalDateTime current = now();
        requireOnSale(sailing, current);
        Map<String, Object> policy = policy();
        List<Long> seats = seatIds(requested, id(policy, "maxTickets"), true);
        expire(sailingId, current, false);
        mapper.releaseUnassignedHolds(sailingId, actor);
        LocalDateTime deadline = deadline(current, time(sailing, "departureAt"), id(policy, "selectionMinutes"));
        if (!seats.isEmpty()) {
            validateSeats(sailingId, seats, actor, false);
            mapper.holdSeats(actor, deadline, sailingId, seats);
        }
        return args("seatIds", seats, "fare", money(sailing, "fare"),
                "totalAmount", money(sailing, "fare").multiply(BigDecimal.valueOf(seats.size())), "expiresAt", deadline);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> create(Booking input, long actor, FerryRole role, boolean counter) {
        long sailingId = positive(input.sailingId, "班次");
        Map<String, Object> sailing = lockSailing(sailingId);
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
        if (counter && buyer != null && accounts.countEligiblePassenger(buyer) == 0) {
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
            mapper.assignSeatsToOrder(actor, expiresAt, orderId, seats);
        }
        return detail(orderId, actor, role);
    }

    @Override
    public PageResult<Map<String, Object>> orders(long actor, FerryRole role, String status, Long sailingId, LocalDate date,
                             String passenger, int page, int size) {
        return page(page, size,
                () -> mapper.countOrders(actor, role.name(), status, sailingId, date, passenger),
                rowOffset -> mapper.pageOrders(actor, role.name(), status, sailingId, date, passenger, rowOffset, size));
    }

    @Override
    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public Map<String, Object> detail(long id, long actor, FerryRole role) {
        Map<String, Object> order = found(mapper.findOrderDetail(id, actor, role.name()), "订单");
        order.put("tickets", mapper.listOrderTickets(id, now()));
        return order;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> pay(long orderId, long actor, FerryRole role) {
        long sailingId = findSailing(orderId, actor, role);
        Map<String, Object> sailing = lockSailing(sailingId);
        Map<String, Object> order = lockOrder(orderId, actor, role);
        String status = text(order, "status");
        if (Arrays.asList("PAID", "CHECKED_IN", "COMPLETED", "INCOMPLETE_TRAVEL").contains(status)) {
            return detail(orderId, actor, role);
        }
        LocalDateTime current = now();
        requireOnSale(sailing, current);
        if (!"PENDING".equals(status) || !time(order, "paymentDeadline").isAfter(current)) {
            throw BusinessException.conflict("订单已取消或支付超时");
        }
        List<Long> seats = mapper.lockPayableSeatIds(orderId, current);
        long tickets = mapper.countPendingTickets(orderId);
        if (tickets == 0 || seats.size() != tickets) {
            throw BusinessException.conflict("订单座位锁定已失效");
        }
        mapper.markOrderPaid(current, orderId);
        mapper.markTicketsPaid(orderId);
        markSold(orderId, seats);
        return detail(orderId, actor, role);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void cancelOrder(long orderId, long actor, FerryRole role) {
        lockSailing(findSailing(orderId, actor, role));
        Map<String, Object> order = lockOrder(orderId, actor, role);
        if ("CANCELLED".equals(order.get("status"))) {
            return;
        }
        if (!"PENDING".equals(order.get("status"))) {
            throw BusinessException.conflict("仅待支付订单可取消");
        }
        cancelPending(java.util.Collections.singletonList(orderId));
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> refund(long orderId, long actor, FerryRole role, String reason) {
        Map<String, Object> sailing = lockSailing(findSailing(orderId, actor, role));
        Map<String, Object> order = lockOrder(orderId, actor, role);
        String explanation = required(reason, "退款原因", 255);
        LocalDateTime current = now();
        if ("REFUNDED".equals(order.get("status"))) {
            return detail(orderId, actor, role);
        }
        requireOnSale(sailing, current);
        List<Map<String, Object>> tickets = unpaidOrCheckedGuard(order);
        boolean chargeFee = time(sailing, "departureAt").isBefore(current.plusHours(2));
        refundTickets(orderId, actor, explanation, tickets, chargeFee, "VOLUNTARY", current);
        return detail(orderId, actor, role);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public Map<String, Object> exchange(long orderId, long actor, FerryRole role, Exchange input) {
        long oldSailingId = findSailing(orderId, actor, role);
        long newSailingId = positive(input.sailingId, "新班次");
        if (oldSailingId == newSailingId) {
            throw BusinessException.badRequest("请选择不同的班次");
        }
        Map<String, Object> first = lockSailing(Math.min(oldSailingId, newSailingId));
        Map<String, Object> second = lockSailing(Math.max(oldSailingId, newSailingId));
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
        List<Long> sortedSeats = seatIds(input.seatIds, oldTickets.size(), false);
        if (sortedSeats.size() != oldTickets.size()) {
            throw BusinessException.badRequest("改签座位数量须与原订单票数一致");
        }
        expire(newSailingId, current, false);
        validateSeats(newSailingId, sortedSeats, actor, false);
        Number oldBuyer = (Number) oldOrder.get("buyerId");
        Number oldSeller = (Number) oldOrder.get("sellerId");
        long newOrderId = insertOrder(newSailing, oldBuyer == null ? null : oldBuyer.longValue(),
                oldSeller == null ? null : oldSeller.longValue(), sortedSeats.size(), current, current, true);
        for (int index = 0; index < oldTickets.size(); index++) {
            Map<String, Object> oldTicket = oldTickets.get(index);
            Passenger passenger = new Passenger();
            passenger.seatId = input.seatIds.get(index);
            passenger.passengerName = text(oldTicket, "passengerName");
            passenger.identityNo = text(oldTicket, "identityNo");
            passenger.mobile = text(oldTicket, "mobile");
            long ticket = insertTicket(newOrderId, newSailing, passenger, oldSeller != null, "PAID");
            mapper.insertTicketChange(id(oldTicket, "id"), ticket, actor, money(newSailing, "fare").subtract(money(oldTicket, "fare")),
                    current);
        }
        mapper.markTicketsExchanged(orderId);
        mapper.markOrderExchanged(orderId);
        releaseOrders(java.util.Collections.singletonList(orderId));
        markSold(newOrderId, sortedSeats);
        Map<String, Object> result = detail(newOrderId, actor, role);
        result.put("fareDifference", money(result, "totalAmount").subtract(money(oldOrder, "totalAmount")));
        return result;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void cancelSailing(long sailingId, long operator) {
        Map<String, Object> sailing = lockSailing(sailingId);
        String status = text(sailing, "status");
        if ("CANCELLED".equals(status)) {
            return;
        }
        LocalDateTime current = now();
        if (!Arrays.asList("DRAFT", "ON_SALE").contains(status) || !time(sailing, "departureAt").isAfter(current)) {
            throw BusinessException.conflict("已发船的班次无法取消");
        }
        expire(sailingId, current, true);
        List<Map<String, Object>> paid = mapper.lockRefundableSailingOrders(sailingId);
        for (Map<String, Object> order : paid) {
            long orderId = id(order, "id");
            refundTickets(orderId, operator, "班次取消，全额退款", tickets(orderId), false, "SAILING_CANCELLED", current);
            Number recipient = (Number) order.get("buyerId");
            if (recipient == null) {
                recipient = (Number) order.get("sellerId");
            }
            if (recipient != null) {
                mapper.insertNotice(recipient.longValue(), orderId,
                        "班次 " + sailing.get("sailingNo") + " 已取消，订单已全额退款", current);
            }
        }
        schedules.cancelSailing(sailingId);
    }

    @Override
    public PageResult<Map<String, Object>> notices(long actor, int page, int size) {
        return page(page, size,
                () -> mapper.countNotices(actor),
                rowOffset -> mapper.pageNotices(actor, rowOffset, size));
    }

    @Override
    public void markNoticeRead(long id, long actor) {
        if (mapper.markNoticeRead(now(), id, actor) == 0
                && mapper.countOwnedNotice(id, actor) == 0) {
            throw BusinessException.missing("通知不存在");
        }
    }

    @Override
    public Map<String, Object> ticketCancellationNotice(TicketNoticeLookup input) {
        if (input == null || input.ticketNo == null || input.identityNo == null) {
            throw BusinessException.missing("船票取消通知不存在");
        }
        String ticketNo = input.ticketNo.trim().toLowerCase(Locale.ROOT);
        String identityNo = input.identityNo.trim().toUpperCase(Locale.ROOT);
        if (!RANDOM_TICKET_NUMBER.matcher(ticketNo).matches() || !IDENTITY_NUMBER.matcher(identityNo).matches()) {
            throw BusinessException.missing("船票取消通知不存在");
        }
        return found(mapper.findTicketCancellationNotice(ticketNo, identityNo), "船票取消通知");
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void sweep(long sailingId) {
        Map<String, Object> sailing = lockSailing(sailingId);
        LocalDateTime current = now();
        String status = text(sailing, "status");
        if ("DRAFT".equals(status) && !time(sailing, "departureAt").isAfter(current)) {
            schedules.cancelSailing(sailingId);
        }
        if ("ON_SALE".equals(status) || "DEPARTED".equals(status)) {
            boolean departed = !time(sailing, "departureAt").isAfter(current);
            expire(sailingId, current, departed);
            if (!time(sailing, "arrivalAt").isAfter(current)) {
                schedules.completeSailing(sailingId);
                mapper.completeCheckedTickets(sailingId);
                mapper.finalizeSailingOrders(sailingId);
            } else if (departed && "ON_SALE".equals(status)) {
                schedules.departSailing(sailingId);
            }
        }
    }

    private void expire(long sailing, LocalDateTime current, boolean close) {
        List<Long> pending = mapper.lockExpiredOrderIds(sailing, close, current);
        cancelPending(pending);
        mapper.expireUnassignedHolds(sailing, close, current);
    }

    private void cancelPending(List<Long> orders) {
        if (orders.isEmpty()) {
            return;
        }
        mapper.cancelPendingTickets(orders);
        mapper.cancelPendingOrders(orders);
        releaseOrders(orders);
    }

    private void refundTickets(long order, long operator, String reason, List<Map<String, Object>> tickets,
                               boolean chargeFee, String refundType, LocalDateTime current) {
        for (Map<String, Object> ticket : tickets) {
            BigDecimal fare = money(ticket, "fare");
            BigDecimal fee = chargeFee ? fare.multiply(REFUND_FEE).setScale(2, RoundingMode.HALF_UP) : BigDecimal.ZERO;
            mapper.insertTicketRefund(id(ticket, "id"), operator, reason, fare.subtract(fee), fee, refundType, current);
        }
        mapper.markTicketsRefunded(order);
        mapper.markOrderRefunded(order);
        releaseOrders(java.util.Collections.singletonList(order));
    }

    private void releaseOrders(List<Long> orders) {
        mapper.releaseOrderSeats(orders);
    }

    private List<Map<String, Object>> tickets(long orderId) {
        return mapper.lockOrderTickets(orderId);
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

    private long findSailing(long order, long actor, FerryRole role) {
        return id(found(mapper.findOrderSailing(order, actor, role.name()), "订单"), "sailingId");
    }

    private Map<String, Object> lockOrder(long order, long actor, FerryRole role) {
        return found(mapper.lockOwnedOrder(order, actor, role.name()), "订单");
    }

    private long insertOrder(Map<String, Object> sailing, Long buyer, Long seller, int count,
                             LocalDateTime current, LocalDateTime deadline, boolean paid) {
        Map<String, Object> key = new LinkedHashMap<>();
        mapper.insertOrder(reference(), id(sailing, "id"), buyer, seller,
                    paid ? "PAID" : "PENDING", money(sailing, "fare").multiply(BigDecimal.valueOf(count)), current, deadline,
                    paid ? current : null, key);
        return id(key, "id");
    }

    private long insertTicket(long order, Map<String, Object> sailing, Passenger person, boolean counter, String status) {
        String name = required(person.passengerName, "乘客姓名", 64);
        String identity = required(person.identityNo, "身份证号", 18).toUpperCase(Locale.ROOT);
        String mobile = person.mobile == null || person.mobile.trim().isEmpty() ? null : person.mobile.trim();
        if (!IDENTITY_NUMBER.matcher(identity).matches() || (mobile == null ? !counter : !mobile.matches("1[3-9][0-9]{9}"))) {
            throw BusinessException.badRequest("乘客身份证或手机号格式错误");
        }
        try {
            Map<String, Object> key = new LinkedHashMap<>();
            mapper.insertTicket(reference(), order, id(sailing, "id"), person.seatId,
                    name, identity, mobile, money(sailing, "fare"),
                    status, key);
            return id(key, "id");
        } catch (DuplicateKeyException ex) {
            throw BusinessException.conflict("同一身份证在同一班次已有有效船票，或座位已售");
        }
    }

    private void markSold(long order, List<Long> seats) {
        mapper.markSeatsSold(order, seats);
    }

    private static List<Long> seatIds(List<Long> input, long maximum, boolean emptyAllowed) {
        if (input == null || (!emptyAllowed && input.isEmpty()) || input.size() > maximum
                || input.stream().anyMatch(id -> id == null || id <= 0) || new HashSet<>(input).size() != input.size()) {
            throw BusinessException.badRequest("座位数量无效或包含重复座位");
        }
        return new ArrayList<>(new TreeSet<>(input));
    }

    private void validateSeats(long sailing, List<Long> seats, long actor, boolean mustHold) {
        List<Map<String, Object>> rows = mapper.lockSelectedSeats(sailing, seats);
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

    private Map<String, Object> lockSailing(long id) {
        return found(schedules.lockSailing(id), "班次");
    }

    private Map<String, Object> policy() {
        return found(mapper.findBookingPolicy(), "售票规则");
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
