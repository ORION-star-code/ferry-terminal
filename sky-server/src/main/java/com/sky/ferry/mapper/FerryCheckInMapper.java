package com.sky.ferry.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface FerryCheckInMapper {
    List<Map<String, Object>> lookupTickets(@Param("number") String number);

    Map<String, Object> findCheckInTicket(@Param("number") String number);

    int markTicketCheckedIn(@Param("id") long id);

    int insertCheckIn(
            @Param("id") long id, @Param("operator") long operator, @Param("now") LocalDateTime now);

    long countCheckInRecords(@Param("id") long id);

    List<Map<String, Object>> pageCheckInRecords(
            @Param("id") long id, @Param("offset") long offset, @Param("size") int size);

    Map<String, Object> findCheckInStatistics(@Param("id") long id);

    long countPersonalTickets(
            @Param("user") long user, @Param("status") String status, @Param("now") LocalDateTime now);

    List<Map<String, Object>> pagePersonalTickets(
            @Param("user") long user, @Param("status") String status, @Param("now") LocalDateTime now,
            @Param("offset") long offset, @Param("size") int size);

    Map<String, Object> findPrintableTicket(
            @Param("user") long user, @Param("number") String number, @Param("now") LocalDateTime now,
            @Param("role") String role);
}
