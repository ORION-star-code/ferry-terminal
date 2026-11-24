package com.sky.ferry.controller;

import com.sky.context.BaseContext;
import com.sky.dto.FerryOperations.CheckIn;
import com.sky.exception.BusinessException;
import com.sky.enumeration.FerryRole;
import com.sky.ferry.security.FerryAccountInterceptor;
import com.sky.ferry.security.RequireFerryRole;
import com.sky.ferry.service.FerryCheckInService;
import com.sky.result.PageResult;
import com.sky.result.Result;
import io.swagger.annotations.Api;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.HtmlUtils;
import springfox.documentation.annotations.ApiIgnore;

import java.util.List;
import java.util.Map;

import static com.sky.enumeration.FerryRole.*;

@Api(tags = "检票记录与乘客船票")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class FerryCheckInController {
    private final FerryCheckInService checkIn;

    @GetMapping("/check-ins/lookup")
    @RequireFerryRole({ADMIN, CLERK})
    public Result<List<Map<String, Object>>> lookup(@RequestParam long sailingId, @RequestParam String number) {
        return Result.success(checkIn.preview(sailingId, number));
    }

    @PostMapping("/check-ins")
    @RequireFerryRole({ADMIN, CLERK})
    public Result<Map<String, Object>> confirm(@RequestBody CheckIn input) {
        if (input.sailingId == null || input.sailingId <= 0) {
            throw BusinessException.badRequest("请选择当前班次");
        }
        return Result.success(checkIn.confirm(input.sailingId, input.ticketNo, BaseContext.getCurrentId()));
    }

    @GetMapping("/check-ins")
    @RequireFerryRole({ADMIN, CLERK})
    public Result<PageResult<Map<String, Object>>> records(@RequestParam long sailingId,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(checkIn.records(sailingId, page, pageSize));
    }

    @GetMapping("/check-ins/statistics")
    @RequireFerryRole({ADMIN, CLERK})
    public Result<Map<String, Object>> statistics(@RequestParam long sailingId) {
        return Result.success(checkIn.counts(sailingId));
    }

    @GetMapping("/tickets")
    @RequireFerryRole(PASSENGER)
    public Result<PageResult<Map<String, Object>>> tickets(@RequestParam(required=false) String status,
            @RequestParam(defaultValue="1") int page, @RequestParam(defaultValue="20") int pageSize) {
        return Result.success(checkIn.personal(BaseContext.getCurrentId(), status, page, pageSize));
    }

    @GetMapping("/tickets/{ticketNo}")
    @RequireFerryRole(PASSENGER)
    public Result<Map<String, Object>> ticket(@PathVariable String ticketNo) {
        return Result.success(checkIn.personalTicket(BaseContext.getCurrentId(), ticketNo));
    }

    @GetMapping(value="/tickets/{ticketNo}/print", produces="text/html;charset=UTF-8")
    public String print(@PathVariable String ticketNo,
            @ApiIgnore @RequestAttribute(FerryAccountInterceptor.SESSION_ROLE) FerryRole role) {
        Map<String, Object> ticket = checkIn.printableTicket(BaseContext.getCurrentId(), role, ticketNo);
        return "<!doctype html><html lang='zh-CN'><meta charset='UTF-8'><title>轮渡船票</title>"
                + "<style>body{font:16px sans-serif;margin:24px}article{border:1px solid #aaa;padding:24px;max-width:34em}"
                + "aside{border:1px dashed #555;padding:24px;text-align:center}</style><article><h1>轮渡船票</h1>"
                + "<p>" + escape(ticket,"originPort") + " → " + escape(ticket,"destinationPort") + "</p>"
                + "<p>班次 " + escape(ticket,"sailingNo") + "</p><p>发船 " + escape(ticket,"departureAt") + "</p>"
                + "<p>乘客 " + escape(ticket,"passengerName") + " · 座位 " + escape(ticket,"seatNo") + "</p>"
                + "<p>船票状态 " + escape(ticket,"travelStatus") + "</p>"
                + "<aside>二维码占位<br>票号 " + escape(ticket,"ticketNo") + "</aside></article></html>";
    }

    private static String escape(Map<String, Object> ticket, String property) {
        return HtmlUtils.htmlEscape(String.valueOf(ticket.get(property)));
    }
}
