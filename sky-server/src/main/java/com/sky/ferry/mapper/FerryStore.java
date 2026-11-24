package com.sky.ferry.mapper;

import com.sky.result.PageResult;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.support.GeneratedKeyHolder;
import org.springframework.stereotype.Repository;

import java.sql.Timestamp;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Repository
public class FerryStore {
    private final NamedParameterJdbcTemplate jdbc;

    public FerryStore(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public static Map<String, Object> args(Object... pairs) {
        Map<String, Object> result = new LinkedHashMap<>();
        for (int index = 0; index < pairs.length; index += 2) {
            result.put((String) pairs[index], pairs[index + 1]);
        }
        return result;
    }

    public List<Map<String, Object>> list(String sql, Object... parameters) {
        return rows(sql, args(parameters));
    }

    private List<Map<String, Object>> rows(String sql, Map<String, Object> parameters) {
        return jdbc.queryForList(sql, parameters).stream().map(FerryStore::camelCase).collect(Collectors.toList());
    }

    public Map<String, Object> get(String sql, Object... parameters) {
        List<Map<String, Object>> rows = list(sql, parameters);
        return rows.isEmpty() ? null : rows.get(0);
    }

    public long count(String sql, Object... parameters) {
        return jdbc.queryForObject(sql, args(parameters), Long.class);
    }

    public int update(String sql, Object... parameters) {
        return jdbc.update(sql, args(parameters));
    }

    public long insert(String sql, Object... parameters) {
        GeneratedKeyHolder key = new GeneratedKeyHolder();
        jdbc.update(sql, new MapSqlParameterSource(args(parameters)), key, new String[]{"id"});
        return key.getKey().longValue();
    }

    public PageResult<Map<String, Object>> page(String select, String from, String order, int page, int size, Object... parameters) {
        if (page < 1 || size < 1 || size > 100) {
            throw com.sky.exception.BusinessException.badRequest("页码须大于 0，每页 1 至 100 条");
        }
        Map<String, Object> values = args(parameters);
        long total = jdbc.queryForObject("SELECT COUNT(*) " + from, values, Long.class);
        values.put("offset", (long) (page - 1) * size);
        values.put("size", size);
        return new PageResult<>(total, rows(select + " " + from + " " + order + " LIMIT :size OFFSET :offset", values));
    }

    private static Map<String, Object> camelCase(Map<String, Object> row) {
        Map<String, Object> result = new LinkedHashMap<>();
        row.forEach((name, value) -> {
            StringBuilder property = new StringBuilder();
            boolean upper = false;
            for (char c : name.toCharArray()) {
                if (c == '_') {
                    upper = true;
                } else {
                    property.append(upper ? Character.toUpperCase(c) : c);
                    upper = false;
                }
            }
            result.put(property.toString(), value instanceof Timestamp ? ((Timestamp) value).toLocalDateTime() : value);
        });
        return result;
    }

    public static long id(Map<String, Object> row, String key) {
        return ((Number) row.get(key)).longValue();
    }

    public static String text(Map<String, Object> row, String key) {
        return (String) row.get(key);
    }

    public static LocalDateTime time(Map<String, Object> row, String key) {
        return (LocalDateTime) row.get(key);
    }

    public static BigDecimal money(Map<String, Object> row, String key) {
        return (BigDecimal) row.get(key);
    }

    public static LocalDateTime now() {
        return LocalDateTime.now(ZoneId.of("Asia/Shanghai"));
    }

    public static String reference() {
        return UUID.randomUUID().toString().replace("-", "");
    }
}
