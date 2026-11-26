package com.sky.ferry.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface FerryScheduleMapper {
    long countRoutes(
            @Param("name") String name, @Param("origin") String origin,
            @Param("destination") String destination);

    List<Map<String, Object>> pageRoutes(
            @Param("name") String name, @Param("origin") String origin,
            @Param("destination") String destination, @Param("offset") long offset,
            @Param("size") int size);

    Map<String, Object> findRoute(@Param("id") long id);

    List<Map<String, Object>> listRouteSailings(
            @Param("id") long id, @Param("now") LocalDateTime now, @Param("publicOnly") boolean publicOnly);

    void insertRoute(
            @Param("name") String name, @Param("origin") String origin,
            @Param("destination") String destination, @Param("duration") int duration,
            @Param("description") String description, @Param("key") Map<String, Object> key);

    int updateRoute(
            @Param("name") String name, @Param("origin") String origin,
            @Param("destination") String destination, @Param("duration") int duration,
            @Param("description") String description, @Param("id") long id);

    int deleteRoute(@Param("id") long id);

    long countVessels(@Param("name") String name);

    List<Map<String, Object>> pageVessels(
            @Param("name") String name, @Param("offset") long offset, @Param("size") int size);

    Map<String, Object> findVessel(@Param("id") long id);

    List<Map<String, Object>> listVesselSeats(@Param("id") long id);

    void insertVessel(
            @Param("name") String name, @Param("type") String type, @Param("capacity") int capacity,
            @Param("description") String description, @Param("key") Map<String, Object> key);

    int updateVessel(
            @Param("name") String name, @Param("type") String type, @Param("capacity") int capacity,
            @Param("description") String description, @Param("id") long id);

    int disableVesselSeats(@Param("id") long id);

    int saveVesselSeat(@Param("id") long id, @Param("seat") String seat);

    int deleteVessel(@Param("id") long id);

    long countUnfinishedSailings(@Param("id") long id, @Param("route") boolean route);

    long countSailings(
            @Param("route") Long route, @Param("vessel") Long vessel, @Param("origin") String origin,
            @Param("destination") String destination, @Param("day") LocalDate day,
            @Param("now") LocalDateTime now, @Param("publicOnly") boolean publicOnly, @Param("archived") boolean archived);

    List<Map<String, Object>> pageSailings(
            @Param("route") Long route, @Param("vessel") Long vessel, @Param("origin") String origin,
            @Param("destination") String destination, @Param("day") LocalDate day,
            @Param("now") LocalDateTime now, @Param("publicOnly") boolean publicOnly,
            @Param("archived") boolean archived,
            @Param("offset") long offset, @Param("size") int size);

    Map<String, Object> findSailingDetails(
            @Param("id") long id, @Param("now") LocalDateTime now,
            @Param("publicOnly") boolean publicOnly);

    List<Map<String, Object>> listSailingSeats(@Param("id") long id, @Param("now") LocalDateTime now);

    Map<String, Object> findActiveSailing(@Param("id") long id);

    int deleteSailingSeats(@Param("id") long id);

    int updateSailing(
            @Param("route") long route, @Param("vessel") long vessel,
            @Param("departure") LocalDateTime departure, @Param("arrival") LocalDateTime arrival,
            @Param("fare") BigDecimal fare, @Param("id") long id);

    int updateSailingFare(@Param("id") long id, @Param("fare") BigDecimal fare);

    int publishSailing(@Param("id") long id);

    int archiveSailing(@Param("id") long id);

    Map<String, Object> lockRoute(@Param("id") long id);

    Map<String, Object> lockVessel(@Param("id") long id);

    Map<String, Object> lockSailing(@Param("id") long id);

    Long lockExistingSailingOrder(@Param("id") long id);

    Long lockActiveSailingOrder(@Param("id") long id, @Param("now") LocalDateTime now);

    Long lockHeldSailingSeat(@Param("id") long id, @Param("now") LocalDateTime now);

    Long lockOverlappingSailing(
            @Param("vessel") long vessel, @Param("id") Long id,
            @Param("departure") LocalDateTime departure, @Param("arrival") LocalDateTime arrival);

    void insertSailing(
            @Param("number") String number, @Param("route") long route, @Param("vessel") long vessel,
            @Param("departure") LocalDateTime departure, @Param("arrival") LocalDateTime arrival,
            @Param("fare") BigDecimal fare, @Param("key") Map<String, Object> key);

    int initializeSailingSeats(@Param("id") long id, @Param("vessel") long vessel);

    Long findSailingId(@Param("id") long id);

    int cancelSailing(@Param("id") long id);

    int completeSailing(@Param("id") long id);

    int departSailing(@Param("id") long id);

    List<Long> findDueSailingIds(@Param("now") LocalDateTime now);
}
