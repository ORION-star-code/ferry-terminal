package com.sky.ferry.mapper;

import java.sql.Timestamp;
import java.util.LinkedHashMap;

/**
 * 将查询结果映射为现有接口使用的驼峰字段，保留报表列顺序。
 */
public class FerryRow extends LinkedHashMap<String, Object> {
    @Override
    public Object put(String column, Object value) {
        Object normalized = value instanceof Timestamp ? ((Timestamp) value).toLocalDateTime() : value;
        return super.put(camelCase(column), normalized);
    }

    private static String camelCase(String column) {
        StringBuilder property = new StringBuilder(column.length());
        boolean upper = false;
        for (char character : column.toCharArray()) {
            if (character == '_') {
                upper = true;
            } else {
                property.append(upper ? Character.toUpperCase(character) : character);
                upper = false;
            }
        }
        return property.toString();
    }
}
