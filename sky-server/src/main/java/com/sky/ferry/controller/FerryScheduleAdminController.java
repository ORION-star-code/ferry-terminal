package com.sky.ferry.controller;

import com.sky.dto.FerryOperations.*;
import com.sky.ferry.security.RequireFerryRole;
import com.sky.ferry.service.FerryBookingService;
import com.sky.ferry.service.FerryScheduleService;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.context.BaseContext;
import io.swagger.annotations.Api;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static com.sky.enumeration.FerryRole.ADMIN;
import static org.springframework.format.annotation.DateTimeFormat.ISO.DATE;

@Api(tags = "航线船舶与班次管理")
@RestController
@RequestMapping("/api/admin")
@RequireFerryRole(ADMIN)
@RequiredArgsConstructor
public class FerryScheduleAdminController {
    private final FerryScheduleService schedules;
    private final FerryBookingService bookings;

    @GetMapping("/routes")
    public Result<PageResult<Map<String, Object>>> routes(@RequestParam(required=false) String name,
            @RequestParam(required=false) String originPort, @RequestParam(required=false) String destinationPort,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(schedules.routes(name, originPort, destinationPort, page, pageSize));
    }

    @GetMapping("/routes/{id}")
    public Result<Map<String, Object>> route(@PathVariable long id) {
        return Result.success(schedules.routeDetail(id));
    }

    @PostMapping("/routes")
    public Result<Long> createRoute(@RequestBody Route input) {
        return Result.success(schedules.saveRoute(null, input));
    }

    @PutMapping("/routes/{id}")
    public Result<Long> editRoute(@PathVariable long id, @RequestBody Route input) {
        return Result.success(schedules.saveRoute(id, input));
    }

    @DeleteMapping("/routes/{id}")
    public Result<Void> deleteRoute(@PathVariable long id) {
        schedules.deleteRoute(id);
        return Result.success();
    }

    @GetMapping("/vessels")
    public Result<PageResult<Map<String, Object>>> vessels(@RequestParam(required=false) String name,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(schedules.vessels(name, page, pageSize));
    }

    @GetMapping("/vessels/{id}")
    public Result<Map<String, Object>> vessel(@PathVariable long id) {
        return Result.success(schedules.vesselDetail(id));
    }

    @PostMapping("/vessels")
    public Result<Long> createVessel(@RequestBody Vessel input) {
        return Result.success(schedules.saveVessel(null, input));
    }

    @PutMapping("/vessels/{id}")
    public Result<Long> editVessel(@PathVariable long id, @RequestBody Vessel input) {
        return Result.success(schedules.saveVessel(id, input));
    }

    @DeleteMapping("/vessels/{id}")
    public Result<Void> deleteVessel(@PathVariable long id) {
        schedules.deleteVessel(id);
        return Result.success();
    }

    @GetMapping("/sailings")
    public Result<PageResult<Map<String, Object>>> sailings(@RequestParam(required=false) Long routeId, @RequestParam(required=false) Long vesselId,
            @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate date,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(schedules.sailings(routeId, vesselId, null, null, date, false, page, pageSize));
    }

    @GetMapping("/sailings/{id}")
    public Result<Map<String, Object>> sailing(@PathVariable long id) {
        return Result.success(schedules.sailingDetail(id, false));
    }

    @PostMapping("/sailings")
    public Result<Long> createSailing(@RequestBody Sailing input) {
        return Result.success(schedules.saveSailing(null, input));
    }

    @PostMapping("/sailings/batch")
    public Result<List<Long>> createBatch(@RequestBody BatchSailing input) {
        return Result.success(schedules.createBatch(input));
    }

    @PutMapping("/sailings/{id}")
    public Result<Long> editSailing(@PathVariable long id, @RequestBody Sailing input) {
        return Result.success(schedules.saveSailing(id, input));
    }

    @PostMapping("/sailings/{id}/publish")
    public Result<Void> publish(@PathVariable long id) {
        schedules.publish(id);
        return Result.success();
    }

    @PostMapping("/sailings/{id}/cancel")
    public Result<Void> cancel(@PathVariable long id) {
        bookings.cancelSailing(id, BaseContext.getCurrentId());
        return Result.success();
    }

    @DeleteMapping("/sailings/{id}")
    public Result<Void> deleteSailing(@PathVariable long id) {
        schedules.deleteSailing(id);
        return Result.success();
    }
}
