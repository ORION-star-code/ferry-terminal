package com.sky.utils;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import org.springframework.beans.factory.annotation.Qualifier;
import java.util.Collections;
import java.util.List;

/**
 * Redis + Lua 脚本实现分布式限流工具类
 * 使用固定时间窗口计数
 */
@Component
@Slf4j
public class RedisRateLimiterUtil {

    private final RedisTemplate<String, ?> redisTemplate;

    private DefaultRedisScript<Long> rateLimiterScript;

    public RedisRateLimiterUtil(@Qualifier("redisTemplate") RedisTemplate<String, ?> redisTemplate) {
        this.redisTemplate = redisTemplate;
    }

    /**
     * 初始化 Lua 脚本
     */
    @PostConstruct
    public void init() {
        rateLimiterScript = new DefaultRedisScript<>();
        // Lua 脚本内容
        String luaScript = 
            "local key = KEYS[1] " +
            "local limit = tonumber(ARGV[1]) " +
            "local window = tonumber(ARGV[2]) " +
            "local current = redis.call('GET', key) " +
            "if current == false then " +
            "    redis.call('SET', key, 1) " +
            "    redis.call('EXPIRE', key, window) " +
            "    return 1 " +
            "elseif tonumber(current) < limit then " +
            "    redis.call('INCR', key) " +
            "    return 1 " +
            "else " +
            "    return 0 " +
            "end";
        
        rateLimiterScript.setScriptText(luaScript);
        rateLimiterScript.setResultType(Long.class);
        log.info("Redis限流Lua脚本初始化完成");
    }

    /**
     * 尝试获取令牌（限流检查）
     * 
     * @param key 限流的key（如：接口路径、用户ID等）
     * @param limit 限制的请求数
     * @param window 时间窗口（秒）
     * @return true-允许通过，false-被限流
     */
    public boolean tryAcquire(String key, int limit, int window) {
        try {
            List<String> keys = Collections.singletonList(key);
            Object resultObj = redisTemplate.execute(rateLimiterScript, keys, 
                String.valueOf(limit), String.valueOf(window));
            Long result = resultObj != null ? Long.valueOf(resultObj.toString()) : 0L;
            
            if (result != null && result == 1) {
                return true; // 允许通过
            } else {
                log.warn("请求被限流，key: {}, limit: {}, window: {}s", key, limit, window);
                return false; // 被限流
            }
        } catch (Exception e) {
            log.error("限流检查异常，key: {}", key, e);
            // 异常时允许通过，避免影响正常业务
            return true;
        }
    }

    /**
     * 尝试获取令牌（限流检查）- 使用默认时间窗口1秒
     * 
     * @param key 限流的key
     * @param limit 限制的请求数
     * @return true-允许通过，false-被限流
     */
    public boolean tryAcquire(String key, int limit) {
        return tryAcquire(key, limit, 1);
    }
}

