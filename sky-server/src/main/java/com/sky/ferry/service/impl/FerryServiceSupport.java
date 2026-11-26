package com.sky.ferry.service.impl;

import com.sky.exception.BusinessException;

import com.sky.result.PageResult;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongFunction;
import java.util.function.LongSupplier;

final class FerryServiceSupport {
    private FerryServiceSupport() {
    }

    static String required(String value, String label, int maximum) {
        if (value == null || value.trim().isEmpty() || value.trim().length() > maximum) {
            throw BusinessException.badRequest(label + "必填且长度不得超过 " + maximum);
        }
        return value.trim();
    }

    static long positive(Long value, String label) {
        if (value == null || value < 1) {
            throw BusinessException.badRequest(label + "无效");
        }
        return value;
    }

    static Map<String, Object> found(Map<String, Object> row, String label) {
        if (row == null) {
            throw BusinessException.missing(label + "不存在");
        }
        return row;
    }

    static Map<String, Object> args(Object... pairs) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (int index = 0; index < pairs.length; index += 2) {
            values.put((String) pairs[index], pairs[index + 1]);
        }
        return values;
    }

    static PageResult<Map<String, Object>> page(int page, int size, LongSupplier count,
                                                   LongFunction<List<Map<String, Object>>> records) {
        if (page < 1 || size < 1 || size > 100) {
            throw BusinessException.badRequest("页码须大于 0，每页 1 至 100 条");
        }
        long offset = (long) (page - 1) * size;
        return new PageResult<>(count.getAsLong(), records.apply(offset));
    }

    static long id(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }

    static String text(Map<String, Object> row, String key) {
        return (String) row.get(key);
    }

    static LocalDateTime time(Map<String, Object> row, String key) {
        return (LocalDateTime) row.get(key);
    }

    static BigDecimal money(Map<String, Object> row, String key) {
        return (BigDecimal) row.get(key);
    }

    static LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
    }

    static String reference() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
