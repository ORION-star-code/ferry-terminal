package com.sky.ferry.controller;

import com.sky.dto.FerryOperations.*;
import com.sky.ferry.security.RequireFerryRole;
import com.sky.ferry.service.FerryBookingService;
import com.sky.ferry.service.FerryScheduleService;
import com.sky.result.PageResult;
import com.sky.result.Result;
import com.sky.context.BaseContext;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static com.sky.enumeration.FerryRole.ADMIN;
import static org.springframework.format.annotation.DateTimeFormat.ISO.DATE;

@Api(tags = "航线与班次管理")
@RestController
@RequestMapping("/api/admin")
@RequireFerryRole(ADMIN)
@RequiredArgsConstructor
public class FerryScheduleAdminController {
    private final FerryScheduleService schedules;
    private final FerryBookingService bookings;

    @GetMapping("/routes")
    @ApiOperation("查询航线列表")
    public Result<PageResult<Map<String, Object>>> routes(
            @ApiParam("航线名称") @RequestParam(required=false) String name,
            @ApiParam("出发港口") @RequestParam(required=false) String originPort,
            @ApiParam("到达港口") @RequestParam(required=false) String destinationPort,
            @ApiParam("页码，从 1 开始") @RequestParam(defaultValue="1") int page,
            @ApiParam("每页记录数") @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(schedules.routes(name, originPort, destinationPort, page, pageSize));
    }

    @GetMapping("/routes/{id}")
    @ApiOperation("查询航线详情")
    public Result<Map<String, Object>> route(@ApiParam("航线 ID") @PathVariable long id) {
        return Result.success(schedules.routeDetail(id, false));
    }

    @PostMapping("/routes")
    @ApiOperation("新增航线")
    public Result<Long> createRoute(@ApiParam("航线信息") @RequestBody Route input) {
        return Result.success(schedules.saveRoute(null, input));
    }

    @PutMapping("/routes/{id}")
    @ApiOperation("更新航线")
    public Result<Long> editRoute(
            @ApiParam("航线 ID") @PathVariable long id,
            @ApiParam("航线信息") @RequestBody Route input) {
        return Result.success(schedules.saveRoute(id, input));
    }

    @DeleteMapping("/routes/{id}")
    @ApiOperation("删除航线")
    public Result<Void> deleteRoute(@ApiParam("航线 ID") @PathVariable long id) {
        schedules.deleteRoute(id);
        return Result.success();
    }

    @GetMapping("/vessels")
    @ApiOperation("查询船舶列表")
    public Result<PageResult<Map<String, Object>>> vessels(
            @ApiParam("船名") @RequestParam(required=false) String name,
            @ApiParam("页码，从 1 开始") @RequestParam(defaultValue="1") int page,
            @ApiParam("每页记录数") @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(schedules.vessels(name, page, pageSize));
    }

    @GetMapping("/vessels/{id}")
    @ApiOperation("查询船舶详情")
    public Result<Map<String, Object>> vessel(@ApiParam("船舶 ID") @PathVariable long id) {
        return Result.success(schedules.vesselDetail(id));
    }

    @PostMapping("/vessels")
    @ApiOperation("新增船舶")
    public Result<Long> createVessel(@ApiParam("船舶信息") @RequestBody Vessel input) {
        return Result.success(schedules.saveVessel(null, input));
    }

    @PutMapping("/vessels/{id}")
    @ApiOperation("更新船舶")
    public Result<Long> editVessel(
            @ApiParam("船舶 ID") @PathVariable long id,
            @ApiParam("船舶信息") @RequestBody Vessel input) {
        return Result.success(schedules.saveVessel(id, input));
    }

    @DeleteMapping("/vessels/{id}")
    @ApiOperation("删除船舶")
    public Result<Void> deleteVessel(@ApiParam("船舶 ID") @PathVariable long id) {
        schedules.deleteVessel(id);
        return Result.success();
    }

    @GetMapping("/sailings")
    @ApiOperation("查询班次列表")
    public Result<PageResult<Map<String, Object>>> sailings(
            @ApiParam("航线 ID") @RequestParam(required=false) Long routeId,
            @ApiParam("船舶 ID") @RequestParam(required=false) Long vesselId,
            @ApiParam("查询日期，格式为 yyyy-MM-dd") @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate date,
            @ApiParam("是否查询归档班次") @RequestParam(defaultValue="false") boolean archived,
            @ApiParam("页码，从 1 开始") @RequestParam(defaultValue="1") int page,
            @ApiParam("每页记录数") @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(schedules.sailings(routeId, vesselId, null, null, date, false, archived, page, pageSize));
    }

    @GetMapping("/sailings/{id}")
    @ApiOperation(value = "查询班次详情", notes = "支持查看已归档班次")
    public Result<Map<String, Object>> sailing(@ApiParam("班次 ID") @PathVariable long id) {
        return Result.success(schedules.sailingDetail(id, false));
    }

    @PostMapping("/sailings")
    @ApiOperation("新增班次")
    public Result<Long> createSailing(@ApiParam("班次信息") @RequestBody Sailing input) {
        return Result.success(schedules.saveSailing(null, input));
    }

    @PostMapping("/sailings/batch")
    @ApiOperation("批量新增班次")
    public Result<List<Long>> createBatch(@ApiParam("批量排班信息") @RequestBody BatchSailing input) {
        return Result.success(schedules.createBatch(input));
    }

    @PutMapping("/sailings/{id}")
    @ApiOperation(value = "更新班次", notes = "只改票价时允许保留无效历史订单，班次须未发船且没有有效订单或锁座")
    public Result<Long> editSailing(
            @ApiParam("班次 ID") @PathVariable long id,
            @ApiParam("班次信息") @RequestBody Sailing input) {
        return Result.success(schedules.saveSailing(id, input));
    }

    @PostMapping("/sailings/{id}/publish")
    @ApiOperation("发布班次")
    public Result<Void> publish(@ApiParam("班次 ID") @PathVariable long id) {
        schedules.publish(id);
        return Result.success();
    }

    @PostMapping("/sailings/{id}/cancel")
    @ApiOperation("取消班次")
    public Result<Void> cancel(@ApiParam("班次 ID") @PathVariable long id) {
        bookings.cancelSailing(id, BaseContext.getCurrentId());
        return Result.success();
    }

    @DeleteMapping("/sailings/{id}")
    @ApiOperation("归档班次")
    public Result<Void> archiveSailing(@ApiParam("班次 ID") @PathVariable long id) {
        schedules.archiveSailing(id);
        return Result.success();
    }
}
