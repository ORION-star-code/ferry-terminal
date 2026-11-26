package com.sky.ferry.service;

import java.io.IOException;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

public interface FerryReportService {
    Map<String, List<Map<String, Object>>> report(LocalDate from, LocalDate to, String period, Long route);

    Map<String, Object> personal(long user, LocalDate from, LocalDate to);

    byte[] export(LocalDate startDate, LocalDate endDate, String period, Long routeId) throws IOException;

    String print(LocalDate startDate, LocalDate endDate, String period, Long routeId);
}
