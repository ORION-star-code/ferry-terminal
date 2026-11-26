package com.sky.ferry.service.impl;

import com.sky.exception.BusinessException;
import com.sky.ferry.mapper.FerryReportMapper;
import com.sky.ferry.service.FerryReportService;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.stereotype.Service;
import org.springframework.web.util.HtmlUtils;
import org.springframework.transaction.annotation.Transactional;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import static com.sky.ferry.service.impl.FerryServiceSupport.args;
import static com.sky.ferry.service.impl.FerryServiceSupport.money;
import static com.sky.ferry.service.impl.FerryServiceSupport.now;

@Service
@RequiredArgsConstructor
public class FerryReportServiceImpl implements FerryReportService {
    private final FerryReportMapper mapper;

    @Override
    @Transactional(readOnly = true)
    public Map<String, List<Map<String, Object>>> report(LocalDate from, LocalDate to, String period, Long route) {
        DateRange days = range(from, to);
        String unit = period == null ? "DAY" : period.toUpperCase(Locale.ROOT);
        if (!Arrays.asList("DAY", "WEEK", "MONTH").contains(unit)) {
            throw BusinessException.badRequest("统计粒度须为 DAY、WEEK 或 MONTH");
        }
        LocalDateTime start = days.start.atStartOfDay();
        LocalDateTime end = days.end.plusDays(1).atStartOfDay();
        Map<String, List<Map<String, Object>>> sections = new LinkedHashMap<>();
        List<Map<String, Object>> summary = mapper.summarizeCashFlow(start, end, route);
        BigDecimal grossIncome = money(summary.get(0), "grossIncome");
        sections.put("summary", summary);
        sections.put("dailySales", mapper.dailySales(start, end, route));
        sections.put("incomeTrend", mapper.incomeTrend(start, end, route, unit));
        sections.put("routes", withIncomeShare(mapper.salesByRoute(start, end, route), grossIncome));
        sections.put("sailings", mapper.salesBySailing(start, end, route));
        sections.put("vesselTypes", withIncomeShare(mapper.salesByVesselType(start, end, route), grossIncome));
        sections.put("occupancy", mapper.sailingOccupancy(start, end, route));
        sections.put("routeOccupancy", mapper.routeOccupancy(start, end, route));
        sections.put("timeOccupancy", mapper.timeOccupancy(start, end, route));
        sections.put("refundReasons", mapper.refundReasons(start, end, route));
        sections.put("refundRate", mapper.refundRate(start, end, route));
        sections.put("staff", mapper.staffSales(start, end, route));
        return sections;
    }

    private static List<Map<String, Object>> withIncomeShare(List<Map<String, Object>> rows, BigDecimal grossIncome) {
        for (Map<String, Object> row : rows) {
            BigDecimal share = grossIncome.signum() == 0 ? BigDecimal.ZERO.setScale(2)
                    : money(row, "grossIncome").movePointRight(2).divide(grossIncome, 2, RoundingMode.HALF_UP);
            row.put("incomeSharePct", share);
        }
        return rows;
    }

    @Override
    public Map<String, Object> personal(long user, LocalDate from, LocalDate to) {
        DateRange days = range(from, to);
        Map<String, Object> result = mapper.personalSales(user, days.start.atStartOfDay(), days.end.plusDays(1).atStartOfDay());
        return args("staffId", user, "startDate", days.start, "endDate", days.end, "totals", result);
    }

    @Override
    @Transactional(readOnly = true)
    public byte[] export(LocalDate startDate, LocalDate endDate, String period, Long routeId) throws IOException {
        Map<String, List<Map<String, Object>>> sections = report(startDate, endDate, period, routeId);
        try (XSSFWorkbook workbook = new XSSFWorkbook(); ByteArrayOutputStream output = new ByteArrayOutputStream()) {
            for (Map.Entry<String, List<Map<String, Object>>> section : sections.entrySet()) {
                Sheet sheet = workbook.createSheet(section.getKey());
                List<Map<String, Object>> values = section.getValue();
                if (values.isEmpty()) {
                    sheet.createRow(0).createCell(0).setCellValue("暂无数据");
                    continue;
                }
                List<String> columns = new ArrayList<>(values.get(0).keySet());
                Row header = sheet.createRow(0);
                for (int column = 0; column < columns.size(); column++) {
                    header.createCell(column).setCellValue(columns.get(column));
                }
                int rowIndex = 1;
                for (Map<String, Object> value : values) {
                    Row row = sheet.createRow(rowIndex++);
                    for (int column = 0; column < columns.size(); column++) {
                        Object item = value.get(columns.get(column));
                        Cell cell = row.createCell(column);
                        if (item instanceof Number) {
                            cell.setCellValue(((Number) item).doubleValue());
                        } else if (item != null) {
                            cell.setCellValue(item.toString());
                        }
                    }
                }
                sheet.createFreezePane(0, 1);
            }
            workbook.write(output);
            return output.toByteArray();
        }
    }

    @Override
    @Transactional(readOnly = true)
    public String print(LocalDate startDate, LocalDate endDate, String period, Long routeId) {
        StringBuilder html = new StringBuilder("<!doctype html><html lang='zh-CN'><meta charset='UTF-8'>"
                + "<title>轮渡运营报表</title><style>body{font:14px sans-serif;margin:24px;color:#172637}"
                + "table{border-collapse:collapse;width:100%}td,th{padding:6px;border:1px solid #adbac7}"
                + "thead{display:table-header-group}tr{break-inside:avoid}h2{break-after:avoid}@media print{body{margin:0}}"
                + "</style><h1>轮渡运营报表</h1>");
        report(startDate, endDate, period, routeId).forEach((section, rows) -> {
            html.append("<h2>").append(HtmlUtils.htmlEscape(section)).append("</h2>");
            if (rows.isEmpty()) {
                html.append("<p>暂无数据</p>");
                return;
            }
            html.append("<table><thead><tr>");
            rows.get(0).keySet().forEach(key -> html.append("<th>").append(HtmlUtils.htmlEscape(key)).append("</th>"));
            html.append("</tr></thead><tbody>");
            rows.forEach(row -> {
                html.append("<tr>");
                row.values().forEach(value -> html.append("<td>")
                        .append(value == null ? "" : HtmlUtils.htmlEscape(value.toString())).append("</td>"));
                html.append("</tr>");
            });
            html.append("</tbody></table>");
        });
        return html.append("</html>").toString();
    }

    private static DateRange range(LocalDate from, LocalDate to) {
        LocalDate end = to == null ? now().toLocalDate() : to;
        LocalDate start = from == null ? end.minusDays(29) : from;
        if (start.isAfter(end) || end.isAfter(start.plusDays(365))) {
            throw BusinessException.badRequest("报表日期范围须为 1 至 366 天");
        }
        return new DateRange(start, end);
    }

    private static final class DateRange {
        private final LocalDate start;
        private final LocalDate end;

        private DateRange(LocalDate start, LocalDate end) {
            this.start = start;
            this.end = end;
        }
    }
}
