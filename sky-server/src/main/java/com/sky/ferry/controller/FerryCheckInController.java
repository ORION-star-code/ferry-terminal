package com.sky.ferry.controller;

import com.sky.context.BaseContext;
import com.sky.dto.FerryOperations.CheckIn;
import com.sky.enumeration.FerryRole;
import com.sky.ferry.security.FerryAccountInterceptor;
import com.sky.ferry.security.RequireFerryRole;
import com.sky.ferry.service.FerryCheckInService;
import com.sky.result.PageResult;
import com.sky.result.Result;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import springfox.documentation.annotations.ApiIgnore;

import java.util.List;
import java.util.Map;

import static com.sky.enumeration.FerryRole.*;

@Api(tags = "检票与船票管理")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class FerryCheckInController {
    private final FerryCheckInService checkIn;

    @GetMapping("/check-ins/lookup")
    @ApiOperation("查询待检船票")
    @RequireFerryRole({ADMIN, CLERK})
    public Result<List<Map<String, Object>>> lookup(
            @ApiParam("班次 ID") @RequestParam long sailingId,
            @ApiParam("票号或订单号") @RequestParam String number) {
        return Result.success(checkIn.preview(sailingId, number));
    }

    @PostMapping("/check-ins")
    @ApiOperation("确认检票")
    @RequireFerryRole({ADMIN, CLERK})
    public Result<Map<String, Object>> confirm(@ApiParam("检票确认信息") @RequestBody CheckIn input) {
        return Result.success(checkIn.confirm(input, BaseContext.getCurrentId()));
    }

    @GetMapping("/check-ins")
    @ApiOperation("查询检票记录")
    @RequireFerryRole({ADMIN, CLERK})
    public Result<PageResult<Map<String, Object>>> records(
            @ApiParam("班次 ID") @RequestParam long sailingId,
            @ApiParam("页码，从 1 开始") @RequestParam(defaultValue="1") int page,
            @ApiParam("每页记录数") @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(checkIn.records(sailingId, page, pageSize));
    }

    @GetMapping("/check-ins/statistics")
    @ApiOperation("查询检票统计")
    @RequireFerryRole({ADMIN, CLERK})
    public Result<Map<String, Object>> statistics(@ApiParam("班次 ID") @RequestParam long sailingId) {
        return Result.success(checkIn.counts(sailingId));
    }

    @GetMapping("/tickets")
    @ApiOperation("查询个人船票")
    @RequireFerryRole(PASSENGER)
    public Result<PageResult<Map<String, Object>>> tickets(
            @ApiParam("船票状态") @RequestParam(required=false) String status,
            @ApiParam("页码，从 1 开始") @RequestParam(defaultValue="1") int page,
            @ApiParam("每页记录数") @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(checkIn.personal(BaseContext.getCurrentId(), status, page, pageSize));
    }

    @GetMapping("/tickets/{ticketNo}")
    @ApiOperation("查询船票详情")
    @RequireFerryRole(PASSENGER)
    public Result<Map<String, Object>> ticket(@ApiParam("票号") @PathVariable String ticketNo) {
        return Result.success(checkIn.personalTicket(BaseContext.getCurrentId(), ticketNo));
    }

    @GetMapping(value="/tickets/{ticketNo}/print", produces="text/html;charset=UTF-8")
    @ApiOperation("预览船票")
    public String print(
            @ApiParam("票号") @PathVariable String ticketNo,
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role) {
        return checkIn.printTicket(BaseContext.getCurrentId(), role, ticketNo);
    }

}
