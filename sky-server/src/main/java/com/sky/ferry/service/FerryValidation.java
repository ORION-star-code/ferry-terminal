package com.sky.ferry.service;

import com.sky.exception.BusinessException;

import java.util.Map;

final class FerryValidation {
    private FerryValidation() {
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
}
