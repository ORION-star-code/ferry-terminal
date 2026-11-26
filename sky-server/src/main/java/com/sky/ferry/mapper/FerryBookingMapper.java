package com.sky.ferry.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface FerryBookingMapper {
    int releaseUnassignedHolds(@Param("id") long id, @Param("actor") long actor);

    int holdSeats(
            @Param("actor") long actor, @Param("deadline") LocalDateTime deadline, @Param("id") long id,
            @Param("seats") List<Long> seats);

    int assignSeatsToOrder(
            @Param("actor") long actor, @Param("deadline") LocalDateTime deadline,
            @Param("order") long order, @Param("seats") List<Long> seats);

    long countOrders(
            @Param("actor") long actor, @Param("role") String role, @Param("status") String status,
            @Param("sailing") Long sailing, @Param("date") LocalDate date,
            @Param("passenger") String passenger);

    List<Map<String, Object>> pageOrders(
            @Param("actor") long actor, @Param("role") String role, @Param("status") String status,
            @Param("sailing") Long sailing, @Param("date") LocalDate date,
            @Param("passenger") String passenger, @Param("offset") long offset, @Param("size") int size);

    Map<String, Object> findOrderDetail(
            @Param("id") long id, @Param("actor") long actor, @Param("role") String role);

    List<Map<String, Object>> listOrderTickets(@Param("id") long id, @Param("now") LocalDateTime now);

    List<Long> lockPayableSeatIds(@Param("order") long order, @Param("now") LocalDateTime now);

    long countPendingTickets(@Param("order") long order);

    int markOrderPaid(@Param("now") LocalDateTime now, @Param("order") long order);

    int markTicketsPaid(@Param("order") long order);

    int insertTicketChange(
            @Param("oldTicketId") long oldTicketId, @Param("newTicketId") long newTicketId, @Param("actor") long actor,
            @Param("difference") BigDecimal difference, @Param("now") LocalDateTime now);

    int markTicketsExchanged(@Param("id") long id);

    int markOrderExchanged(@Param("id") long id);

    List<Map<String, Object>> lockRefundableSailingOrders(@Param("id") long id);

    int insertNotice(
            @Param("user") long user, @Param("order") long order, @Param("message") String message,
            @Param("now") LocalDateTime now);

    long countNotices(@Param("user") long user);

    List<Map<String, Object>> pageNotices(
            @Param("user") long user, @Param("offset") long offset, @Param("size") int size);

    int markNoticeRead(@Param("now") LocalDateTime now, @Param("id") long id, @Param("user") long user);

    long countOwnedNotice(@Param("id") long id, @Param("user") long user);

    Map<String, Object> findTicketCancellationNotice(
            @Param("ticketNo") String ticketNo, @Param("identityNo") String identityNo);

    int finalizeSailingOrders(@Param("id") long id);

    int completeCheckedTickets(@Param("id") long id);

    List<Long> lockExpiredOrderIds(
            @Param("id") long id, @Param("close") boolean close, @Param("now") LocalDateTime now);

    int expireUnassignedHolds(
            @Param("id") long id, @Param("close") boolean close, @Param("now") LocalDateTime now);

    int cancelPendingTickets(@Param("orders") List<Long> orders);

    int cancelPendingOrders(@Param("orders") List<Long> orders);

    int insertTicketRefund(
            @Param("ticket") long ticket, @Param("actor") long actor, @Param("reason") String reason,
            @Param("refund") BigDecimal refund, @Param("fee") BigDecimal fee, @Param("type") String type,
            @Param("now") LocalDateTime now);

    int markTicketsRefunded(@Param("order") long order);

    int markOrderRefunded(@Param("order") long order);

    int releaseOrderSeats(@Param("orders") List<Long> orders);

    List<Map<String, Object>> lockOrderTickets(@Param("id") long id);

    Map<String, Object> findOrderSailing(
            @Param("id") long id, @Param("actor") long actor, @Param("role") String role);

    Map<String, Object> lockOwnedOrder(
            @Param("id") long id, @Param("actor") long actor, @Param("role") String role);

    void insertOrder(
            @Param("number") String number, @Param("sailing") long sailing, @Param("buyer") Long buyer,
            @Param("seller") Long seller, @Param("status") String status,
            @Param("total") BigDecimal total, @Param("now") LocalDateTime now,
            @Param("deadline") LocalDateTime deadline, @Param("paid") LocalDateTime paid,
            @Param("key") Map<String, Object> key);

    void insertTicket(
            @Param("number") String number, @Param("order") long order, @Param("sailing") long sailing,
            @Param("seat") long seat, @Param("name") String name, @Param("identity") String identity,
            @Param("mobile") String mobile, @Param("fare") BigDecimal fare,
            @Param("status") String status, @Param("key") Map<String, Object> key);

    int markSeatsSold(@Param("order") long order, @Param("seats") List<Long> seats);

    List<Map<String, Object>> lockSelectedSeats(
            @Param("sailing") long sailing, @Param("seats") List<Long> seats);

    Map<String, Object> findBookingPolicy();

    int markOrderCheckedIn(@Param("id") long id);
}
