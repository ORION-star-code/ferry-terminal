package com.sky.ferry.controller;

import com.sky.context.BaseContext;
import com.sky.dto.FerryOperations.*;
import com.sky.enumeration.FerryRole;
import com.sky.ferry.security.FerryAccountInterceptor;
import com.sky.ferry.security.RequireFerryRole;
import com.sky.ferry.service.FerryBookingService;
import com.sky.ferry.service.FerryScheduleService;
import com.sky.result.PageResult;
import com.sky.result.Result;
import io.swagger.annotations.Api;
import io.swagger.annotations.ApiOperation;
import io.swagger.annotations.ApiParam;
import lombok.RequiredArgsConstructor;
import springfox.documentation.annotations.ApiIgnore;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.web.bind.annotation.*;

import javax.servlet.http.HttpServletResponse;
import java.time.LocalDate;
import java.util.Map;

import static com.sky.enumeration.FerryRole.*;
import static org.springframework.format.annotation.DateTimeFormat.ISO.DATE;

@Api(tags = "售票与订单管理")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class FerryBookingController {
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
        return Result.success(schedules.routeDetail(id, true));
    }

    @GetMapping("/sailings")
    @ApiOperation("查询可售班次")
    public Result<PageResult<Map<String, Object>>> sailings(
            @ApiParam("出发港口") @RequestParam(required=false) String originPort,
            @ApiParam("到达港口") @RequestParam(required=false) String destinationPort,
            @ApiParam("查询日期，格式为 yyyy-MM-dd") @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate date,
            @ApiParam("页码，从 1 开始") @RequestParam(defaultValue="1") int page,
            @ApiParam("每页记录数") @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(schedules.sailings(null, null, originPort, destinationPort, date, true, false, page, pageSize));
    }

    @GetMapping("/sailings/{id}")
    @ApiOperation("查询班次座位")
    public Result<Map<String, Object>> seats(@ApiParam("班次 ID") @PathVariable long id) {
        return Result.success(schedules.sailingDetail(id, true));
    }

    @PutMapping("/sailings/{id}/hold")
    @ApiOperation(value = "锁定座位", notes = "传入空列表可释放当前账号尚未下单的座位")
    public Result<Map<String, Object>> hold(
            @ApiParam("班次 ID") @PathVariable long id,
            @ApiParam("座位选择信息") @RequestBody Hold input) {
        return Result.success(bookings.hold(id, BaseContext.getCurrentId(), input.seatIds));
    }

    @PostMapping("/orders")
    @ApiOperation(value = "提交订单", notes = "下单后保留座位，等待乘客支付")
    @RequireFerryRole(PASSENGER)
    public Result<Map<String, Object>> create(@ApiParam("订单及乘客信息") @RequestBody Booking input) {
        return Result.success(bookings.create(input, BaseContext.getCurrentId(), PASSENGER, false));
    }

    @PostMapping("/counter/orders")
    @ApiOperation(value = "窗口出票", notes = "可为未注册账号的乘客出票")
    @RequireFerryRole({CLERK, ADMIN})
    public Result<Map<String, Object>> counter(
            @ApiParam("订单及乘客信息") @RequestBody Booking input,
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role) {
        return Result.success(bookings.create(input, BaseContext.getCurrentId(), role, true));
    }

    @GetMapping("/orders")
    @ApiOperation("查询订单列表")
    public Result<PageResult<Map<String, Object>>> orders(
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role,
            @ApiParam("订单状态，INCOMPLETE_TRAVEL 表示未全部乘船") @RequestParam(required=false) String status,
            @ApiParam("班次 ID") @RequestParam(required=false) Long sailingId,
            @ApiParam("查询日期，格式为 yyyy-MM-dd") @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate date,
            @ApiParam("乘客姓名") @RequestParam(required=false) String passengerName,
            @ApiParam("页码，从 1 开始") @RequestParam(defaultValue="1") int page,
            @ApiParam("每页记录数") @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(bookings.orders(BaseContext.getCurrentId(), role, status, sailingId, date, passengerName, page, pageSize));
    }

    @GetMapping("/orders/{id}")
    @ApiOperation("查询订单详情")
    public Result<Map<String, Object>> detail(
            @ApiParam("订单 ID") @PathVariable long id,
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role) {
        return Result.success(bookings.detail(id, BaseContext.getCurrentId(), role));
    }

    @PostMapping("/orders/{id}/pay")
    @ApiOperation("模拟支付")
    @RequireFerryRole({PASSENGER, ADMIN})
    public Result<Map<String, Object>> pay(
            @ApiParam("订单 ID") @PathVariable long id,
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role) {
        return Result.success(bookings.pay(id, BaseContext.getCurrentId(), role));
    }

    @PostMapping("/orders/{id}/cancel")
    @ApiOperation("取消订单")
    @RequireFerryRole({PASSENGER, ADMIN})
    public Result<Void> cancel(
            @ApiParam("订单 ID") @PathVariable long id,
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role) {
        bookings.cancelOrder(id, BaseContext.getCurrentId(), role);
        return Result.success();
    }

    @PostMapping({"/orders/{id}/refund", "/counter/orders/{id}/refund"})
    @ApiOperation(value = "办理退票", notes = "按整单退票，售票员可办理本人售出的订单")
    public Result<Map<String, Object>> refund(
            @ApiParam("订单 ID") @PathVariable long id,
            @ApiParam("退票信息") @RequestBody Refund input,
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role) {
        return Result.success(bookings.refund(id, BaseContext.getCurrentId(), role, input.reason));
    }

    @PostMapping("/orders/{id}/exchange")
    @ApiOperation(value = "办理改签", notes = "按整单改签，返回新订单和模拟补退差价")
    @RequireFerryRole({PASSENGER, ADMIN})
    public Result<Map<String, Object>> exchange(
            @ApiParam("订单 ID") @PathVariable long id,
            @ApiParam("改签信息") @RequestBody Exchange input,
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role) {
        return Result.success(bookings.exchange(id, BaseContext.getCurrentId(), role, input));
    }

    @GetMapping("/notices")
    @ApiOperation("查询通知列表")
    public Result<PageResult<Map<String, Object>>> notices(
            @ApiParam("页码，从 1 开始") @RequestParam(defaultValue="1") int page,
            @ApiParam("每页记录数") @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(bookings.notices(BaseContext.getCurrentId(), page, pageSize));
    }

    @PostMapping("/notices/ticket-lookup")
    @ApiOperation("凭票查询取消通知")
    public Result<Map<String, Object>> ticketNotice(
            @ApiParam("船票及身份证信息") @RequestBody(required=false) TicketNoticeLookup input,
            HttpServletResponse response) {
        response.setHeader(HttpHeaders.CACHE_CONTROL, "no-store");
        return Result.success(bookings.ticketCancellationNotice(input));
    }

    @PutMapping("/notices/{id}/read")
    @ApiOperation("标记通知已读")
    public Result<Void> markRead(@ApiParam("通知 ID") @PathVariable long id) {
        bookings.markNoticeRead(id, BaseContext.getCurrentId());
        return Result.success();
    }
}
