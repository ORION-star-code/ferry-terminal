package com.sky.dto;

import io.swagger.annotations.ApiModel;
import io.swagger.annotations.ApiModelProperty;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

public final class FerryOperations {
    private FerryOperations() {
    }

    @ApiModel(description = "航线信息")
    public static class Route {
        @ApiModelProperty("航线名称")
        public String name;
        @ApiModelProperty("出发港口")
        public String originPort;
        @ApiModelProperty("到达港口")
        public String destinationPort;
        @ApiModelProperty("航行时长，单位为分钟")
        public int durationMinutes;
        @ApiModelProperty("航线描述")
        public String description;
    }

    @ApiModel(description = "船舶信息")
    public static class Vessel {
        @ApiModelProperty("船名")
        public String name;
        @ApiModelProperty("船型，STANDARD 为普通船、HIGH_SPEED 为高速船、LUXURY 为豪华船")
        public String vesselType;
        @ApiModelProperty("总座位数")
        public int capacity;
        @ApiModelProperty("船舶描述")
        public String description;
    }

    @ApiModel(description = "班次信息")
    public static class Sailing {
        @ApiModelProperty("航线 ID")
        public Long routeId;
        @ApiModelProperty("船舶 ID")
        public Long vesselId;
        @ApiModelProperty("发船时间，使用上海时间")
        public LocalDateTime departureAt;
        @ApiModelProperty("票价，单位为元")
        public BigDecimal fare;
    }

    @ApiModel(description = "批量排班信息")
    public static class BatchSailing {
        @ApiModelProperty("航线 ID")
        public Long routeId;
        @ApiModelProperty("船舶 ID")
        public Long vesselId;
        @ApiModelProperty("排班开始日期，含当天")
        public LocalDate startDate;
        @ApiModelProperty("排班结束日期，含当天")
        public LocalDate endDate;
        @ApiModelProperty("每日发船时刻")
        public LocalTime departureTime;
        @ApiModelProperty("票价，单位为元")
        public BigDecimal fare;
    }

    @ApiModel(description = "座位选择信息")
    public static class Hold {
        @ApiModelProperty("要锁定的座位 ID 列表，传入空列表可释放未下单的座位")
        public List<Long> seatIds;
    }

    @ApiModel(description = "单张船票的乘客信息")
    public static class Passenger {
        @ApiModelProperty("座位 ID")
        public Long seatId;
        @ApiModelProperty("乘客姓名")
        public String passengerName;
        @ApiModelProperty("乘客身份证号")
        public String identityNo;
        @ApiModelProperty("乘客手机号，窗口出票时可选")
        public String mobile;
    }

    @ApiModel(description = "订单提交信息")
    public static class Booking {
        @ApiModelProperty("班次 ID")
        public Long sailingId;
        @ApiModelProperty("关联乘客的用户 ID，窗口出票时可选")
        public Long buyerId;
        @ApiModelProperty("乘客及座位列表，单笔最多五张票")
        public List<Passenger> passengers;
    }

    @ApiModel(description = "整单退票信息")
    public static class Refund {
        @ApiModelProperty("退票原因")
        public String reason;
    }

    @ApiModel(description = "船票取消通知查询")
    public static class TicketNoticeLookup {
        @ApiModelProperty("船票票号")
        public String ticketNo;
        @ApiModelProperty("该张船票的乘客身份证号")
        public String identityNo;
    }

    @ApiModel(description = "整单改签信息")
    public static class Exchange {
        @ApiModelProperty("目标班次 ID")
        public Long sailingId;
        @ApiModelProperty("目标座位 ID 列表，按原订单详情中的船票顺序填写")
        public List<Long> seatIds;
    }

    @ApiModel(description = "检票确认信息")
    public static class CheckIn {
        @ApiModelProperty("当前班次 ID")
        public Long sailingId;
        @ApiModelProperty("待检船票票号")
        public String ticketNo;
    }
}
