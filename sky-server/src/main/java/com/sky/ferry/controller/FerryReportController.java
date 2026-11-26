package com.sky.ferry.controller;

import com.sky.context.BaseContext;
import com.sky.ferry.security.RequireFerryRole;
import com.sky.ferry.service.FerryReportService;
import com.sky.result.Result;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.RequiredArgsConstructor;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static com.sky.enumeration.FerryRole.*;
import static org.springframework.format.annotation.DateTimeFormat.ISO.DATE;

@Api(tags = "运营报表")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class FerryReportController {
    private final FerryReportService reports;

    @GetMapping("/admin/reports")
    @ApiOperation("查询运营报表")
    @RequireFerryRole(ADMIN)
    public Result<Map<String, List<Map<String, Object>>>> report(
            @ApiParam("统计开始日期，含当天") @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate startDate,
            @ApiParam("统计结束日期，含当天") @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate endDate,
            @ApiParam("统计粒度，按日、按周或按月") @RequestParam(defaultValue="DAY") String period,
            @ApiParam("航线 ID") @RequestParam(required=false) Long routeId) {
        return Result.success(reports.report(startDate, endDate, period, routeId));
    }

    @GetMapping("/staff/reports/me")
    @ApiOperation("查询个人业绩")
    @RequireFerryRole(CLERK)
    public Result<Map<String, Object>> personal(
            @ApiParam("统计开始日期，含当天") @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate startDate,
            @ApiParam("统计结束日期，含当天") @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate endDate) {
        return Result.success(reports.personal(BaseContext.getCurrentId(), startDate, endDate));
    }

    @GetMapping("/admin/reports/export")
    @ApiOperation("导出运营报表")
    @RequireFerryRole(ADMIN)
    public ResponseEntity<byte[]> export(
            @ApiParam("统计开始日期，含当天") @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate startDate,
            @ApiParam("统计结束日期，含当天") @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate endDate,
            @ApiParam("统计粒度，按日、按周或按月") @RequestParam(defaultValue="DAY") String period,
            @ApiParam("航线 ID") @RequestParam(required=false) Long routeId) throws IOException {
        return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=ferry-report.xlsx")
                .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .body(reports.export(startDate, endDate, period, routeId));
    }

    @GetMapping(value="/admin/reports/print", produces="text/html;charset=UTF-8")
    @ApiOperation("预览运营报表")
    @RequireFerryRole(ADMIN)
    public String print(
            @ApiParam("统计开始日期，含当天") @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate startDate,
            @ApiParam("统计结束日期，含当天") @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate endDate,
            @ApiParam("统计粒度，按日、按周或按月") @RequestParam(defaultValue="DAY") String period,
            @ApiParam("航线 ID") @RequestParam(required=false) Long routeId) {
        return reports.print(startDate, endDate, period, routeId);
    }
}
