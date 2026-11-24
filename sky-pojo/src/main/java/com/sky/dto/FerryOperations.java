package com.sky.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

public final class FerryOperations {
    private FerryOperations() {
    }

    public static class Route {
        public String name;
        public String originPort;
        public String destinationPort;
        public int durationMinutes;
        public String description;
    }

    public static class Vessel {
        public String name;
        public String vesselType;
        public int capacity;
        public String description;
    }

    public static class Sailing {
        public Long routeId;
        public Long vesselId;
        public LocalDateTime departureAt;
        public BigDecimal fare;
    }

    public static class BatchSailing {
        public Long routeId;
        public Long vesselId;
        public LocalDate startDate;
        public LocalDate endDate;
        public LocalTime departureTime;
        public BigDecimal fare;
    }

    public static class Hold {
        public List<Long> seatIds;
    }

    public static class Passenger {
        public Long seatId;
        public String passengerName;
        public String identityNo;
        public String mobile;
    }

    public static class Booking {
        public Long sailingId;
        public Long buyerId;
        public List<Passenger> passengers;
    }

    public static class Refund {
        public String reason;
    }

    public static class Exchange {
        public Long sailingId;
        public List<Long> seatIds;
    }

    public static class CheckIn {
        public Long sailingId;
        public String ticketNo;
    }
}
