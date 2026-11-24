package com.sky.ferry.controller;

import com.sky.context.BaseContext;
import com.sky.ferry.security.RequireFerryRole;
import com.sky.ferry.service.FerryReportService;
import com.sky.result.Result;
import io.swagger.annotations.Api;
import lombok.RequiredArgsConstructor;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.format.annotation.DateTimeFormat;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.util.HtmlUtils;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static com.sky.enumeration.FerryRole.*;
import static org.springframework.format.annotation.DateTimeFormat.ISO.DATE;

@Api(tags = "运营统计和报表导出")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class FerryReportController {
    private final FerryReportService reports;

    @GetMapping("/admin/reports")
    @RequireFerryRole(ADMIN)
    public Result<Map<String, List<Map<String, Object>>>> report(
            @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate startDate,
            @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate endDate,
            @RequestParam(defaultValue="DAY") String period, @RequestParam(required=false) Long routeId) {
        return Result.success(reports.report(startDate, endDate, period, routeId));
    }

    @GetMapping("/staff/reports/me")
    @RequireFerryRole(CLERK)
    public Result<Map<String, Object>> personal(@RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate startDate,
            @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate endDate) {
        return Result.success(reports.personal(BaseContext.getCurrentId(), startDate, endDate));
    }

    @GetMapping("/admin/reports/export")
    @RequireFerryRole(ADMIN)
    public ResponseEntity<byte[]> export(@RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate startDate,
            @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate endDate,
            @RequestParam(defaultValue="DAY") String period, @RequestParam(required=false) Long routeId) throws IOException {
        Map<String, List<Map<String, Object>>> sections = reports.report(startDate, endDate, period, routeId);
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
            return ResponseEntity.ok().header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=ferry-report.xlsx")
                    .contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                    .body(output.toByteArray());
        }
    }

    @GetMapping(value="/admin/reports/print", produces="text/html;charset=UTF-8")
    @RequireFerryRole(ADMIN)
    public String print(@RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate startDate,
            @RequestParam(required=false) @DateTimeFormat(iso=DATE) LocalDate endDate,
            @RequestParam(defaultValue="DAY") String period, @RequestParam(required=false) Long routeId) {
        StringBuilder html = new StringBuilder("<!doctype html><html lang='zh-CN'><meta charset='UTF-8'>"
                + "<title>轮渡运营报表</title><style>body{font:14px sans-serif;margin:24px;color:#172637}"
                + "table{border-collapse:collapse;width:100%}td,th{padding:6px;border:1px solid #adbac7}"
                + "thead{display:table-header-group}tr{break-inside:avoid}h2{break-after:avoid}@media print{body{margin:0}}"
                + "</style><h1>轮渡运营报表</h1>");
        reports.report(startDate, endDate, period, routeId).forEach((section, rows) -> {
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
}
