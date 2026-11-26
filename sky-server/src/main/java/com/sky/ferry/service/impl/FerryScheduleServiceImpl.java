package com.sky.ferry.service.impl;

import com.sky.dto.FerryOperations.BatchSailing;
import com.sky.dto.FerryOperations.Route;
import com.sky.dto.FerryOperations.Sailing;
import com.sky.dto.FerryOperations.Vessel;
import com.sky.exception.BusinessException;
import com.sky.ferry.mapper.FerryScheduleMapper;
import com.sky.ferry.service.FerryScheduleService;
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
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeSet;

import static com.sky.ferry.service.impl.FerryServiceSupport.*;

@Service
@RequiredArgsConstructor
public class FerryScheduleServiceImpl implements FerryScheduleService {

    private final FerryScheduleMapper mapper;

    @Override
    public PageResult<Map<String, Object>> routes(String name, String origin, String destination, int page, int size) {
        return page(page, size,
                () -> mapper.countRoutes(name, origin, destination),
                rowOffset -> mapper.pageRoutes(name, origin, destination, rowOffset, size));
    }

    @Override
    public Map<String, Object> routeDetail(long id, boolean publicOnly) {
        Map<String, Object> route = found(mapper.findRoute(id), "航线");
        route.put("sailings", mapper.listRouteSailings(id, now(), publicOnly));
        return route;
    }

    @Override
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
                Map<String, Object> key = new LinkedHashMap<>();
                mapper.insertRoute(name, origin, destination, input.durationMinutes, description, key);
                return id(key, "id");
            }
            lockRoute(id);
            mapper.updateRoute(name, origin, destination, input.durationMinutes, description, id);
            return id;
        } catch (DuplicateKeyException ex) {
            throw BusinessException.conflict("航线名称及起讫港口组合已存在");
        }
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteRoute(long id) {
        lockRoute(id);
        ensureNoUnfinished(true, id);
        mapper.deleteRoute(id);
    }

    @Override
    public PageResult<Map<String, Object>> vessels(String name, int page, int size) {
        return page(page, size,
                () -> mapper.countVessels(name),
                rowOffset -> mapper.pageVessels(name, rowOffset, size));
    }

    @Override
    public Map<String, Object> vesselDetail(long id) {
        Map<String, Object> vessel = found(mapper.findVessel(id), "船舶");
        vessel.put("seats", mapper.listVesselSeats(id));
        return vessel;
    }

    @Override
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
                Map<String, Object> key = new LinkedHashMap<>();
                mapper.insertVessel(name, input.vesselType, input.capacity, description, key);
                id = id(key, "id");
            } else {
                Map<String, Object> current = lockVessel(id);
                mapper.updateVessel(name, input.vesselType, input.capacity, description, id);
                if (id(current, "capacity") == input.capacity) {
                    return id;
                }
                mapper.disableVesselSeats(id);
            }
            for (int index = 0; index < input.capacity; index++) {
                String seat = (index / 2 + 1) + (index % 2 == 0 ? "A" : "B");
                mapper.saveVesselSeat(id, seat);
            }
            return id;
        } catch (DuplicateKeyException ex) {
            throw BusinessException.conflict("船名已存在");
        }
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void deleteVessel(long id) {
        lockVessel(id);
        ensureNoUnfinished(false, id);
        mapper.deleteVessel(id);
    }

    private void ensureNoUnfinished(boolean route, long id) {
        if (mapper.countUnfinishedSailings(id, route) != 0) {
            throw BusinessException.conflict("存在关联的未完成班次");
        }
    }

    @Override
    public PageResult<Map<String, Object>> sailings(Long routeId, Long vesselId, String origin, String destination,
                               LocalDate date, boolean publicOnly, boolean archived, int page, int size) {
        LocalDateTime current = now();
        return page(page, size,
                () -> mapper.countSailings(routeId, vesselId, origin, destination, date, current, publicOnly, archived),
                rowOffset -> mapper.pageSailings(routeId, vesselId, origin, destination, date, current, publicOnly, archived, rowOffset, size));
    }

    @Override
    public Map<String, Object> sailingDetail(long id, boolean publicOnly) {
        Map<String, Object> sailing = found(mapper.findSailingDetails(id, now(), publicOnly), "班次");
        sailing.put("seats", mapper.listSailingSeats(id, now()));
        return sailing;
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public long saveSailing(Long id, Sailing input) {
        long route = positive(input.routeId, "航线");
        long vessel = positive(input.vesselId, "船舶");
        Map<String, Object> current = id == null ? null :
                found(mapper.findActiveSailing(id), "班次");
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
            boolean fareOnly = id(latest, "routeId") == route && id(latest, "vesselId") == vessel
                    && time(latest, "departureAt").equals(input.departureAt);
            checkEditable(latest, fareOnly);
            if (fareOnly) {
                validateSailing(input.departureAt, input.fare);
                mapper.updateSailingFare(id, input.fare);
                return id;
            }
            current = latest;
        }
        validateSailing(input.departureAt, input.fare);
        LocalDateTime arrival = input.departureAt.plusMinutes(id(selectedRoute, "durationMinutes"));
        ensureVesselAvailable(vessel, id, input.departureAt, arrival);
        if (id == null) {
            return insertSailing(route, vessel, input.departureAt, arrival, input.fare);
        }
        if (id(current, "vesselId") != vessel) {
            mapper.deleteSailingSeats(id);
        }
        mapper.updateSailing(route, vessel, input.departureAt, arrival, input.fare, id);
        if (id(current, "vesselId") != vessel) {
            initializeSeats(id, vessel);
        }
        return id;
    }

    @Override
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

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void publish(long id) {
        Map<String, Object> sailing = lockSailing(id);
        if (!"DRAFT".equals(sailing.get("status")) || !time(sailing, "departureAt").isAfter(now())) {
            throw BusinessException.conflict("仅可发布尚未发船的待发布班次");
        }
        mapper.publishSailing(id);
    }

    @Override
    @Transactional(isolation = Isolation.READ_COMMITTED)
    public void archiveSailing(long id) {
        Map<String, Object> sailing = lockSailing(id);
        if (!Arrays.asList("CANCELLED", "COMPLETED").contains(sailing.get("status"))) {
            throw BusinessException.conflict("仅可归档已取消或已完成的班次");
        }
        mapper.archiveSailing(id);
    }

    @Override
    public List<Long> findDueSailingIds() {
        return mapper.findDueSailingIds(now());
    }

    private Map<String, Object> lockRoute(long id) {
        return found(mapper.lockRoute(id), "航线");
    }

    private Map<String, Object> lockVessel(long id) {
        return found(mapper.lockVessel(id), "船舶");
    }

    private Map<String, Object> lockSailing(long id) {
        return found(mapper.lockSailing(id), "班次");
    }

    private void checkEditable(Map<String, Object> sailing, boolean fareOnly) {
        long id = id(sailing, "id");
        LocalDateTime current = now();
        if (!Arrays.asList("DRAFT", "ON_SALE").contains(sailing.get("status"))
                || !time(sailing, "departureAt").isAfter(current)) {
            throw BusinessException.conflict("仅可编辑尚未发船的待发布或售票中班次");
        }
        Long blockingOrder = fareOnly ? mapper.lockActiveSailingOrder(id, current) : mapper.lockExistingSailingOrder(id);
        if (blockingOrder != null || mapper.lockHeldSailingSeat(id, current) != null) {
            throw BusinessException.conflict(fareOnly ? "班次有有效订单或锁座，无法改价" : "班次已有订单或仍有有效锁座，无法修改排班");
        }
    }

    private void ensureVesselAvailable(long vessel, Long id, LocalDateTime departure, LocalDateTime arrival) {
        if (mapper.lockOverlappingSailing(vessel, id, departure, arrival) != null) {
            throw BusinessException.conflict("同一船舶的班次时间重叠");
        }
    }

    private long insertSailing(long route, long vessel, LocalDateTime departure, LocalDateTime arrival, BigDecimal fare) {
        Map<String, Object> key = new LinkedHashMap<>();
        mapper.insertSailing(reference(), route, vessel, departure, arrival, fare, key);
        long id = id(key, "id");
        initializeSeats(id, vessel);
        return id;
    }

    private void initializeSeats(long id, long vessel) {
        mapper.initializeSailingSeats(id, vessel);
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
