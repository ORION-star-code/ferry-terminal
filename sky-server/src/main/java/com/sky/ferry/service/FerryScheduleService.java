package com.sky.ferry.service;

import com.sky.dto.FerryOperations.BatchSailing;
import com.sky.dto.FerryOperations.Route;
import com.sky.dto.FerryOperations.Sailing;
import com.sky.dto.FerryOperations.Vessel;
import com.sky.exception.BusinessException;
import com.sky.ferry.mapper.FerryStore;
import com.sky.result.PageResult;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import static com.sky.ferry.mapper.FerryStore.*;
import static com.sky.ferry.service.FerryValidation.*;

@Service
@RequiredArgsConstructor
public class FerryScheduleService {
    private static final String SAILING_FIELDS = "SELECT s.*, r.name AS route_name, r.origin_port, r.destination_port, v.name AS vessel_name, "
            + "i.total_seats, i.available_seats, i.held_seats, i.sold_seats, i.occupancy_pct ";
    private static final String SAILING_JOIN = "FROM sailing s JOIN ferry_route r ON r.id=s.route_id "
            + "JOIN vessel v ON v.id=s.vessel_id JOIN v_sailing_inventory i ON i.sailing_id=s.id WHERE s.deleted=0 ";

    private final FerryStore data;

    public PageResult<Map<String, Object>> routes(String name, String origin, String destination, int page, int size) {
        return data.page("SELECT *", "FROM ferry_route WHERE deleted=0 AND (:name IS NULL OR LOCATE(:name,name)>0) "
                + "AND (:origin IS NULL OR LOCATE(:origin,origin_port)>0) "
                + "AND (:destination IS NULL OR LOCATE(:destination,destination_port)>0)",
                "ORDER BY id DESC", page, size, "name", name, "origin", origin, "destination", destination);
    }

    public Map<String, Object> routeDetail(long id) {
        Map<String, Object> route = found(data.get("SELECT * FROM ferry_route WHERE id=:id AND deleted=0", "id", id), "航线");
        route.put("sailings", data.list(SAILING_FIELDS + SAILING_JOIN + "AND s.route_id=:id ORDER BY s.departure_at",
                "id", id));
        return route;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public long saveRoute(Long id, Route input) {
        String name = required(input.name, "航线名称", 100);
        String origin = required(input.originPort, "出发港", 100);
        String destination = required(input.destinationPort, "到达港", 100);
        if (origin.equalsIgnoreCase(destination) || input.durationMinutes <= 0) {
            throw BusinessException.badRequest("出发港和到达港须不同，航行时间须为正数");
        }
        String description = description(input.description);
        try {
            if (id == null) {
                return data.insert("INSERT INTO ferry_route(name,origin_port,destination_port,duration_minutes,description) "
                                + "VALUES (:name,:origin,:destination,:duration,:description)",
                        "name", name, "origin", origin, "destination", destination, "duration", input.durationMinutes,
                        "description", description);
            }
            lockRoute(id);
            data.update("UPDATE ferry_route SET name=:name,origin_port=:origin,destination_port=:destination,"
                            + "duration_minutes=:duration,description=:description WHERE id=:id",
                    "name", name, "origin", origin, "destination", destination, "duration", input.durationMinutes,
                    "description", description, "id", id);
            return id;
        } catch (DuplicateKeyException ex) {
            throw BusinessException.conflict("航线名称及起讫港口组合已存在");
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteRoute(long id) {
        lockRoute(id);
        ensureNoUnfinished("route_id", id);
        data.update("UPDATE ferry_route SET deleted=1 WHERE id=:id", "id", id);
    }

    public PageResult<Map<String, Object>> vessels(String name, int page, int size) {
        return data.page("SELECT *", "FROM vessel WHERE deleted=0 AND (:name IS NULL OR LOCATE(:name,name)>0)",
                "ORDER BY id DESC", page, size, "name", name);
    }

    public Map<String, Object> vesselDetail(long id) {
        Map<String, Object> vessel = found(data.get("SELECT * FROM vessel WHERE id=:id AND deleted=0", "id", id), "船舶");
        vessel.put("seats", data.list("SELECT id,seat_no FROM vessel_seat WHERE vessel_id=:id AND enabled=1 ORDER BY id", "id", id));
        return vessel;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public long saveVessel(Long id, Vessel input) {
        String name = required(input.name, "船名", 100);
        if (!Arrays.asList("STANDARD", "HIGH_SPEED", "LUXURY").contains(input.vesselType) ||
                input.capacity < 1 || input.capacity > 5000) {
            throw BusinessException.badRequest("请选择有效船型，座位数须为 1 至 5000");
        }
        String description = description(input.description);
        try {
            if (id == null) {
                id = data.insert("INSERT INTO vessel(name,vessel_type,capacity,description) VALUES (:name,:type,:capacity,:description)",
                        "name", name, "type", input.vesselType, "capacity", input.capacity, "description", description);
            } else {
                Map<String, Object> current = lockVessel(id);
                data.update("UPDATE vessel SET name=:name,vessel_type=:type,capacity=:capacity,description=:description WHERE id=:id",
                        "name", name, "type", input.vesselType, "capacity", input.capacity, "description", description, "id", id);
                if (id(current, "capacity") == input.capacity) {
                    return id;
                }
                data.update("UPDATE vessel_seat SET enabled=0 WHERE vessel_id=:id", "id", id);
            }
            for (int index = 0; index < input.capacity; index++) {
                String seat = (index / 2 + 1) + (index % 2 == 0 ? "A" : "B");
                data.update("INSERT INTO vessel_seat(vessel_id,seat_no) VALUES (:id,:seat) ON DUPLICATE KEY UPDATE enabled=1",
                        "id", id, "seat", seat);
            }
            return id;
        } catch (DuplicateKeyException ex) {
            throw BusinessException.conflict("船名已存在");
        }
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteVessel(long id) {
        lockVessel(id);
        ensureNoUnfinished("vessel_id", id);
        data.update("UPDATE vessel SET deleted=1 WHERE id=:id", "id", id);
    }

    private void ensureNoUnfinished(String column, long id) {
        if (data.count("SELECT COUNT(*) FROM sailing WHERE " + column + "=:id AND deleted=0 "
                + "AND status IN ('DRAFT','ON_SALE','DEPARTED')", "id", id) != 0) {
            throw BusinessException.conflict("存在关联的未完成班次");
        }
    }

    public PageResult<Map<String, Object>> sailings(Long routeId, Long vesselId, String origin, String destination,
                               LocalDate date, boolean publicOnly, int page, int size) {
        String filters = "AND (:route IS NULL OR s.route_id=:route) AND (:vessel IS NULL OR s.vessel_id=:vessel) "
                + "AND (:origin IS NULL OR r.origin_port=:origin) AND (:destination IS NULL OR r.destination_port=:destination) "
                + "AND (:day IS NULL OR (s.departure_at>=:day AND s.departure_at<DATE_ADD(:day, INTERVAL 1 DAY))) ";
        if (publicOnly) {
            filters += "AND s.status='ON_SALE' AND s.departure_at>:now ";
        }
        return data.page(SAILING_FIELDS, SAILING_JOIN + filters, "ORDER BY s.departure_at,s.id", page, size,
                "route", routeId, "vessel", vesselId, "origin", origin, "destination", destination, "day", date, "now", now());
    }

    public Map<String, Object> sailingDetail(long id, boolean publicOnly) {
        String access = publicOnly ? "AND s.status='ON_SALE' AND s.departure_at>:now " : "";
        Map<String, Object> sailing = found(data.get(SAILING_FIELDS + SAILING_JOIN + access + "AND s.id=:id",
                "id", id, "now", now()), "班次");
        sailing.put("seats", data.list("SELECT ss.id,vs.seat_no,CASE WHEN ss.status='HELD' "
                        + "AND ss.expires_at<=:now THEN 'AVAILABLE' ELSE ss.status END AS status "
                        + "FROM sailing_seat ss JOIN vessel_seat vs ON vs.id=ss.vessel_seat_id "
                        + "WHERE ss.sailing_id=:id ORDER BY vs.id", "id", id, "now", now()));
        return sailing;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public long saveSailing(Long id, Sailing input) {
        long route = positive(input.routeId, "航线");
        long vessel = positive(input.vesselId, "船舶");
        Map<String, Object> current = id == null ? null :
                found(data.get("SELECT * FROM sailing WHERE id=:id AND deleted=0", "id", id), "班次");
        TreeSet<Long> routes = new TreeSet<>();
        TreeSet<Long> vessels = new TreeSet<>();
        routes.add(route);
        vessels.add(vessel);
        if (current != null) {
            routes.add(id(current, "routeId"));
            vessels.add(id(current, "vesselId"));
        }
        Map<String, Object> selectedRoute = null;
        for (long routeId : routes) {
            Map<String, Object> row = lockRoute(routeId);
            if (routeId == route) {
                selectedRoute = row;
            }
        }
        vessels.forEach(this::lockVessel);
        if (id != null) {
            Map<String, Object> latest = lockSailing(id);
            if (!routes.contains(id(latest, "routeId")) || !vessels.contains(id(latest, "vesselId"))) {
                throw BusinessException.conflict("班次已被修改，请刷新后重试");
            }
            checkEditable(latest);
            current = latest;
        }
        validateSailing(input.departureAt, input.fare);
        LocalDateTime arrival = input.departureAt.plusMinutes(id(selectedRoute, "durationMinutes"));
        ensureVesselAvailable(vessel, id, input.departureAt, arrival);
        if (id == null) {
            return insertSailing(route, vessel, input.departureAt, arrival, input.fare);
        }
        if (id(current, "vesselId") != vessel) {
            data.update("DELETE FROM sailing_seat WHERE sailing_id=:id", "id", id);
        }
        data.update("UPDATE sailing SET route_id=:route,vessel_id=:vessel,departure_at=:departure,arrival_at=:arrival,fare=:fare WHERE id=:id",
                "route", route, "vessel", vessel, "departure", input.departureAt, "arrival", arrival, "fare", input.fare, "id", id);
        if (id(current, "vesselId") != vessel) {
            initializeSeats(id, vessel);
        }
        return id;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public List<Long> createBatch(BatchSailing input) {
        long route = positive(input.routeId, "航线");
        long vessel = positive(input.vesselId, "船舶");
        if (input.startDate == null || input.endDate == null || input.departureTime == null
                || input.endDate.isBefore(input.startDate) || input.endDate.isAfter(input.startDate.plusDays(365))) {
            throw BusinessException.badRequest("请选择有效的排班日期范围");
        }
        long duration = id(lockRoute(route), "durationMinutes");
        lockVessel(vessel);
        List<Long> inserted = new ArrayList<>();
        for (LocalDate day = input.startDate; !day.isAfter(input.endDate); day = day.plusDays(1)) {
            LocalDateTime departure = day.atTime(input.departureTime);
            validateSailing(departure, input.fare);
            LocalDateTime arrival = departure.plusMinutes(duration);
            ensureVesselAvailable(vessel, null, departure, arrival);
            inserted.add(insertSailing(route, vessel, departure, arrival, input.fare));
        }
        return inserted;
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void publish(long id) {
        Map<String, Object> sailing = lockSailing(id);
        if (!"DRAFT".equals(sailing.get("status")) || !time(sailing, "departureAt").isAfter(now())) {
            throw BusinessException.conflict("仅可发布尚未发船的待发布班次");
        }
        data.update("UPDATE sailing SET status='ON_SALE' WHERE id=:id", "id", id);
    }

    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteSailing(long id) {
        Map<String, Object> sailing = lockSailing(id);
        if (!Arrays.asList("CANCELLED", "COMPLETED").contains(sailing.get("status"))) {
            throw BusinessException.conflict("仅可删除已取消或已完成的班次");
        }
        data.update("UPDATE sailing SET deleted=1 WHERE id=:id", "id", id);
    }

    private Map<String, Object> lockRoute(long id) {
        return found(data.get("SELECT * FROM ferry_route WHERE id=:id AND deleted=0 FOR UPDATE", "id", id), "航线");
    }

    private Map<String, Object> lockVessel(long id) {
        return found(data.get("SELECT * FROM vessel WHERE id=:id AND deleted=0 FOR UPDATE", "id", id), "船舶");
    }

    public Map<String, Object> lockSailing(long id) {
        return found(data.get("SELECT * FROM sailing WHERE id=:id AND deleted=0 FOR UPDATE", "id", id), "班次");
    }

    private void checkEditable(Map<String, Object> sailing) {
        long id = id(sailing, "id");
        if (!Arrays.asList("DRAFT", "ON_SALE").contains(sailing.get("status")) || !time(sailing, "departureAt").isAfter(now())
                || data.get("SELECT id FROM booking_order WHERE sailing_id=:id LIMIT 1 FOR UPDATE", "id", id) != null
                || data.get("SELECT id FROM sailing_seat WHERE sailing_id=:id AND status='HELD' AND expires_at>:now LIMIT 1 FOR UPDATE",
                "id", id, "now", now()) != null) {
            throw BusinessException.conflict("班次已发船、已有订单或仍有有效锁座，无法编辑");
        }
    }

    private void ensureVesselAvailable(long vessel, Long id, LocalDateTime departure, LocalDateTime arrival) {
        if (data.get("SELECT id FROM sailing WHERE vessel_id=:vessel AND deleted=0 AND status<>'CANCELLED' "
                        + "AND (:id IS NULL OR id<>:id) AND departure_at<:arrival AND arrival_at>:departure LIMIT 1 FOR UPDATE",
                "vessel", vessel, "id", id, "departure", departure, "arrival", arrival) != null) {
            throw BusinessException.conflict("同一船舶的班次时间重叠");
        }
    }

    private long insertSailing(long route, long vessel, LocalDateTime departure, LocalDateTime arrival, BigDecimal fare) {
        long id = data.insert("INSERT INTO sailing(sailing_no,route_id,vessel_id,departure_at,arrival_at,fare) "
                        + "VALUES (:number,:route,:vessel,:departure,:arrival,:fare)",
                "number", reference(), "route", route, "vessel", vessel, "departure", departure, "arrival", arrival, "fare", fare);
        initializeSeats(id, vessel);
        return id;
    }

    private void initializeSeats(long id, long vessel) {
        data.update("INSERT INTO sailing_seat(sailing_id,vessel_id,vessel_seat_id) "
                + "SELECT :id,vessel_id,id FROM vessel_seat WHERE vessel_id=:vessel AND enabled=1 ORDER BY id", "id", id, "vessel", vessel);
    }

    private static void validateSailing(LocalDateTime departure, BigDecimal fare) {
        if (departure == null || !departure.isAfter(now()) || fare == null || fare.signum() <= 0
                || fare.scale() > 2 || fare.compareTo(new BigDecimal("99999999.99")) > 0) {
            throw BusinessException.badRequest("发船时间须在未来，票价须为有效的正金额");
        }
    }

    private static String description(String value) {
        if (value != null && value.length() > 500) {
            throw BusinessException.badRequest("描述不得超过 500 字");
        }
        return value;
    }
}
