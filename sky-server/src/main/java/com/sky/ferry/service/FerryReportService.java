package com.sky.ferry.service;

import com.sky.exception.BusinessException;
import com.sky.ferry.mapper.FerryStore;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDate;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.sky.ferry.mapper.FerryStore.args;
import static com.sky.ferry.mapper.FerryStore.now;

@Service
@RequiredArgsConstructor
public class FerryReportService {
    private static final String CASH_FIELDS = "COUNT(CASE WHEN f.event_type='SALE' THEN 1 END) AS sold_count,"
            + "COUNT(CASE WHEN f.event_type='REFUND' THEN 1 END) AS refund_count,"
            + "COALESCE(SUM(CASE WHEN f.event_type='SALE' THEN f.amount ELSE 0 END),0) AS sale_amount,"
            + "COALESCE(SUM(CASE WHEN f.event_type='REFUND' THEN -f.amount ELSE 0 END),0) AS refund_amount,"
            + "COALESCE(SUM(CASE WHEN f.event_type='CHANGE' THEN f.amount ELSE 0 END),0) AS change_amount,"
            + "COALESCE(SUM(f.amount),0) AS net_income";
    private static final String CASH_FROM = " FROM v_ticket_cashflow f JOIN sailing s ON s.id=f.sailing_id "
            + "WHERE f.occurred_at>=:start AND f.occurred_at<:end AND (:route IS NULL OR s.route_id=:route) ";
    private static final String OCCUPANCY_FROM = " FROM v_sailing_inventory i JOIN sailing s ON s.id=i.sailing_id "
            + "WHERE s.status IN ('ON_SALE','DEPARTED','COMPLETED') AND i.departure_at>=:start AND i.departure_at<:end "
            + "AND (:route IS NULL OR i.route_id=:route) ";
    private final FerryStore data;

    @Transactional(readOnly = true)
    public Map<String, List<Map<String, Object>>> report(LocalDate from, LocalDate to, String period, Long route) {
        DateRange days = range(from, to);
        String unit = period == null ? "DAY" : period.toUpperCase(Locale.ROOT);
        if (!Arrays.asList("DAY", "WEEK", "MONTH").contains(unit)) {
            throw BusinessException.badRequest("统计粒度须为 DAY、WEEK 或 MONTH");
        }
        String interval = "DATE(f.occurred_at)";
        if ("WEEK".equals(unit)) {
            interval = "DATE_SUB(DATE(f.occurred_at),INTERVAL WEEKDAY(f.occurred_at) DAY)";
        } else if ("MONTH".equals(unit)) {
            interval = "DATE_FORMAT(f.occurred_at,'%Y-%m-01')";
        }
        Object[] filter = {"start", days.start.atStartOfDay(), "end", days.end.plusDays(1).atStartOfDay(), "route", route};
        Map<String, List<Map<String, Object>>> sections = new LinkedHashMap<>();
        sections.put("summary", data.list("SELECT " + CASH_FIELDS
                + ", COALESCE(SUM(CASE WHEN f.event_type='SALE' OR (f.event_type='CHANGE' AND f.amount>0)"
                + " THEN f.amount ELSE 0 END),0) AS gross_income" + CASH_FROM, filter));
        sections.put("dailySales", data.list("SELECT DATE(f.occurred_at) AS day," + CASH_FIELDS
                + CASH_FROM + "GROUP BY day ORDER BY day", filter));
        sections.put("incomeTrend", data.list("SELECT " + interval + " AS period_start," + CASH_FIELDS
                + CASH_FROM + "GROUP BY period_start ORDER BY period_start", filter));
        sections.put("routes", data.list("SELECT s.route_id,(SELECT name FROM ferry_route WHERE id=s.route_id) AS route_name,"
                + CASH_FIELDS + CASH_FROM + "GROUP BY s.route_id ORDER BY sold_count DESC,s.route_id", filter));
        sections.put("sailings", data.list("SELECT s.id AS sailing_id,s.sailing_no,s.departure_at," + CASH_FIELDS
                + CASH_FROM + "GROUP BY s.id,s.sailing_no,s.departure_at ORDER BY s.departure_at,s.id", filter));
        sections.put("vesselTypes", data.list("SELECT v.vessel_type," + CASH_FIELDS
                + " FROM v_ticket_cashflow f JOIN sailing s ON s.id=f.sailing_id JOIN vessel v ON v.id=s.vessel_id"
                + " WHERE f.occurred_at>=:start AND f.occurred_at<:end AND (:route IS NULL OR s.route_id=:route)"
                + " GROUP BY v.vessel_type ORDER BY net_income DESC", filter));
        sections.put("occupancy", data.list("SELECT i.*, i.occupancy_pct<50 AS low_occupancy" + OCCUPANCY_FROM
                + "ORDER BY i.occupancy_pct,i.sailing_id", filter));
        sections.put("routeOccupancy", data.list("SELECT i.route_id,(SELECT name FROM ferry_route WHERE id=i.route_id) AS route_name,"
                + "ROUND(AVG(i.occupancy_pct),2) AS occupancy_pct" + OCCUPANCY_FROM
                + "GROUP BY i.route_id ORDER BY occupancy_pct DESC,i.route_id", filter));
        sections.put("timeOccupancy", data.list("SELECT CASE WHEN HOUR(i.departure_at)<12 THEN 'MORNING' "
                + "WHEN HOUR(i.departure_at)<18 THEN 'AFTERNOON' ELSE 'EVENING' END AS time_band,"
                + "COUNT(*) AS sailing_count,ROUND(AVG(i.occupancy_pct),2) AS occupancy_pct" + OCCUPANCY_FROM
                + "GROUP BY time_band ORDER BY FIELD(time_band,'MORNING','AFTERNOON','EVENING')", filter));
        sections.put("refundReasons", data.list("SELECT r.reason,COUNT(*) AS refund_count,SUM(r.refund_amount) AS refund_amount "
                + "FROM ticket_refund r JOIN ticket t ON t.id=r.ticket_id JOIN sailing s ON s.id=t.sailing_id "
                + "WHERE r.refunded_at>=:start AND r.refunded_at<:end AND (:route IS NULL OR s.route_id=:route) "
                + "GROUP BY r.reason ORDER BY refund_count DESC,r.reason", filter));
        sections.put("refundRate", data.list("SELECT COUNT(*) AS cohort_sold,COUNT(r.id) AS cohort_refunded,"
                + "COALESCE(ROUND(100.0*COUNT(r.id)/NULLIF(COUNT(*),0),2),0) AS refund_rate_pct "
                + "FROM v_ticket_cashflow f JOIN sailing s ON s.id=f.sailing_id LEFT JOIN ticket_refund r ON r.ticket_id=f.ticket_id "
                + "WHERE f.event_type='SALE' AND f.occurred_at>=:start AND f.occurred_at<:end AND (:route IS NULL OR s.route_id=:route)", filter));
        sections.put("staff", data.list("SELECT u.id AS staff_id,u.real_name," + CASH_FIELDS
                + " FROM v_ticket_cashflow f JOIN sailing s ON s.id=f.sailing_id JOIN ferry_user u ON u.id=f.seller_id"
                + " WHERE u.role='CLERK' AND f.occurred_at>=:start AND f.occurred_at<:end AND (:route IS NULL OR s.route_id=:route)"
                + " GROUP BY u.id,u.real_name ORDER BY sale_amount DESC,u.id", filter));
        return sections;
    }

    public Map<String, Object> personal(long user, LocalDate from, LocalDate to) {
        DateRange days = range(from, to);
        Map<String, Object> result = data.get("SELECT " + CASH_FIELDS + " FROM v_ticket_cashflow f "
                + "WHERE f.seller_id=:user AND f.occurred_at>=:start AND f.occurred_at<:end",
                "user", user, "start", days.start.atStartOfDay(), "end", days.end.plusDays(1).atStartOfDay());
        return args("staffId", user, "startDate", days.start, "endDate", days.end, "totals", result);
    }

    private static DateRange range(LocalDate from, LocalDate to) {
        LocalDate end = to == null ? now().toLocalDate() : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (start.isAfter(end) || end.isAfter(start.plusDays(365))) {
            throw BusinessException.badRequest("报表日期范围须为 1 至 366 天");
        }
        return new DateRange(start, end);
    }

    private static final class DateRange {
        private final LocalDate start;
        private final LocalDate end;

        private DateRange(LocalDate start, LocalDate end) {
            this.start = start;
            this.end = end;
        }
    }
}
