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
import lombok.RequiredArgsConstructor;
import springfox.documentation.annotations.ApiIgnore;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDate;
import java.util.Map;

import static com.sky.enumeration.FerryRole.*;
import static org.springframework.format.annotation.DateTimeFormat.ISO.DATE;

@Api(tags = "查班次选座与订单")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class FerryBookingController {
    private final FerryScheduleService schedules;
    private final FerryBookingService bookings;

    @GetMapping("/sailings")
    public Result<PageResult<Map<String, Object>>> sailings(@RequestParam(required=false) String originPort,
            @RequestParam(required=false) String destinationPort, @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate date,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(schedules.sailings(null, null, originPort, destinationPort, date, true, page, pageSize));
    }

    @GetMapping("/sailings/{id}")
    public Result<Map<String, Object>> seats(@PathVariable long id) {
        return Result.success(schedules.sailingDetail(id, true));
    }

    @ApiOperation("提交选座，空列表释放个人未下单座位")
    @PutMapping("/sailings/{id}/hold")
    public Result<Map<String, Object>> hold(@PathVariable long id, @RequestBody Hold input) {
        return Result.success(bookings.hold(id, BaseContext.getCurrentId(), input.seatIds));
    }

    @ApiOperation("乘客下单，付款前保留座位")
    @PostMapping("/orders")
    @RequireFerryRole(PASSENGER)
    public Result<Map<String, Object>> create(@RequestBody Booking input) {
        return Result.success(bookings.create(input, BaseContext.getCurrentId(), PASSENGER, false));
    }

    @ApiOperation("窗口出票，可录入未注册乘客")
    @PostMapping("/counter/orders")
    @RequireFerryRole({CLERK, ADMIN})
    public Result<Map<String, Object>> counter(@RequestBody Booking input,
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role) {
        return Result.success(bookings.create(input, BaseContext.getCurrentId(), role, true));
    }

    @GetMapping("/orders")
    public Result<PageResult<Map<String, Object>>> orders(@ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role,
            @RequestParam(required=false) String status, @RequestParam(required=false) Long sailingId,
            @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate date, @RequestParam(required=false) String passengerName,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(bookings.orders(BaseContext.getCurrentId(), role, status, sailingId, date, passengerName, page, pageSize));
    }

    @GetMapping("/orders/{id}")
    public Result<Map<String, Object>> detail(@PathVariable long id,
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role) {
        return Result.success(bookings.detail(id, BaseContext.getCurrentId(), role));
    }

    @ApiOperation("模拟支付")
    @PostMapping("/orders/{id}/pay")
    @RequireFerryRole({PASSENGER, ADMIN})
    public Result<Map<String, Object>> pay(@PathVariable long id,
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role) {
        return Result.success(bookings.pay(id, BaseContext.getCurrentId(), role));
    }

    @PostMapping("/orders/{id}/cancel")
    @RequireFerryRole({PASSENGER, ADMIN})
    public Result<Void> cancel(@PathVariable long id,
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role) {
        bookings.cancelOrder(id, BaseContext.getCurrentId(), role);
        return Result.success();
    }

    @ApiOperation("整单退票，窗口售票员可退本人售出的票")
    @PostMapping({"/orders/{id}/refund", "/counter/orders/{id}/refund"})
    public Result<Map<String, Object>> refund(@PathVariable long id, @RequestBody Refund input,
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role) {
        return Result.success(bookings.refund(id, BaseContext.getCurrentId(), role, input.reason));
    }

    @ApiOperation("整单改签，返回新订单及模拟补退差价")
    @PostMapping("/orders/{id}/exchange")
    @RequireFerryRole({PASSENGER, ADMIN})
    public Result<Map<String, Object>> exchange(@PathVariable long id, @RequestBody Exchange input,
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role) {
        return Result.success(bookings.exchange(id, BaseContext.getCurrentId(), role, input));
    }

    @GetMapping("/notices")
    public Result<PageResult<Map<String, Object>>> notices(@RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(bookings.notices(BaseContext.getCurrentId(), page, pageSize));
    }

    @PutMapping("/notices/{id}/read")
    public Result<Void> markRead(@PathVariable long id) {
        bookings.markNoticeRead(id, BaseContext.getCurrentId());
        return Result.success();
    }
}
