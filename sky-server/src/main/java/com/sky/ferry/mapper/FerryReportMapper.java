package com.sky.ferry.mapper;

import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;

@Mapper
public interface FerryReportMapper {
    List<Map<String, Object>> summarizeCashFlow(
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
            @Param("route") Long route);

    List<Map<String, Object>> dailySales(
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
            @Param("route") Long route);

    List<Map<String, Object>> incomeTrend(
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
            @Param("route") Long route, @Param("period") String period);

    List<Map<String, Object>> salesByRoute(
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
            @Param("route") Long route);

    List<Map<String, Object>> salesBySailing(
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
            @Param("route") Long route);

    List<Map<String, Object>> salesByVesselType(
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
            @Param("route") Long route);

    List<Map<String, Object>> sailingOccupancy(
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
            @Param("route") Long route);

    List<Map<String, Object>> routeOccupancy(
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
            @Param("route") Long route);

    List<Map<String, Object>> timeOccupancy(
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
            @Param("route") Long route);

    List<Map<String, Object>> refundReasons(
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
            @Param("route") Long route);

    List<Map<String, Object>> refundRate(
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
            @Param("route") Long route);

    List<Map<String, Object>> staffSales(
            @Param("start") LocalDateTime start, @Param("end") LocalDateTime end,
            @Param("route") Long route);

    Map<String, Object> personalSales(
            @Param("user") long user, @Param("start") LocalDateTime start,
            @Param("end") LocalDateTime end);
}
