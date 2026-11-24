package com.sky.utils;

import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.stereotype.Component;

import javax.annotation.PostConstruct;
import javax.annotation.Resource;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * Redis 分布式锁工具类
 * 使用 Lua 脚本保证原子性
 */
@Component
@Slf4j
public class RedisDistributedLockUtil {

    @Resource
    private RedisTemplate<String, String> redisTemplate;

    private DefaultRedisScript<Long> unlockScript;

    /**
     * 锁的前缀
     */
    private static final String LOCK_PREFIX = "lock:";

    /**
     * 默认锁的过期时间（秒）
     */
    private static final int DEFAULT_EXPIRE_TIME = 30;

    /**
     * 初始化解锁 Lua 脚本
     */
    @PostConstruct
    public void init() {
        unlockScript = new DefaultRedisScript<>();
        // Lua 脚本：只有锁的持有者才能释放锁
        String luaScript = 
            "if redis.call('get', KEYS[1]) == ARGV[1] then " +
            "    return redis.call('del', KEYS[1]) " +
            "else " +
            "    return 0 " +
            "end";
        
        unlockScript.setScriptText(luaScript);
        unlockScript.setResultType(Long.class);
        log.info("Redis分布式锁Lua脚本初始化完成");
    }

    /**
     * 尝试获取分布式锁
     * 
     * @param key 锁的key
     * @param expireTime 锁的过期时间（秒）
     * @return 锁的value（用于释放锁时验证）
     */
    public String tryLock(String key, int expireTime) {
        String lockKey = LOCK_PREFIX + key;
        String lockValue = UUID.randomUUID().toString();
        
        try {
            Boolean result = redisTemplate.opsForValue().setIfAbsent(
                lockKey, lockValue, expireTime, TimeUnit.SECONDS);
            
            if (Boolean.TRUE.equals(result)) {
                log.debug("获取分布式锁成功，key: {}, value: {}", lockKey, lockValue);
                return lockValue;
            } else {
                log.debug("获取分布式锁失败，key: {}", lockKey);
                return null;
            }
        } catch (Exception e) {
            log.error("获取分布式锁异常，key: {}", lockKey, e);
            return null;
        }
    }

    /**
     * 尝试获取分布式锁（使用默认过期时间）
     * 
     * @param key 锁的key
     * @return 锁的value（用于释放锁时验证）
     */
    public String tryLock(String key) {
        return tryLock(key, DEFAULT_EXPIRE_TIME);
    }

    /**
     * 尝试获取分布式锁（带重试）
     * 
     * @param key 锁的key
     * @param expireTime 锁的过期时间（秒）
     * @param retryTimes 重试次数
     * @param retryInterval 重试间隔（毫秒）
     * @return 锁的value（用于释放锁时验证）
     */
    public String tryLockWithRetry(String key, int expireTime, int retryTimes, long retryInterval) {
        String lockValue = null;
        int count = 0;
        
        while (count < retryTimes && lockValue == null) {
            lockValue = tryLock(key, expireTime);
            if (lockValue == null) {
                count++;
                if (count < retryTimes) {
                    try {
                        Thread.sleep(retryInterval);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                        log.warn("获取锁重试时被中断，key: {}", key);
                        break;
                    }
                }
            }
        }
        
        return lockValue;
    }

    /**
     * 释放分布式锁
     * 
     * @param key 锁的key
     * @param lockValue 锁的value（获取锁时返回的值）
     * @return true-释放成功，false-释放失败
     */
    public boolean unlock(String key, String lockValue) {
        if (key == null || lockValue == null) {
            return false;
        }
        
        String lockKey = LOCK_PREFIX + key;
        
        try {
            Long result = redisTemplate.execute(unlockScript, 
                Collections.singletonList(lockKey), lockValue);
            
            if (result != null && result == 1) {
                log.debug("释放分布式锁成功，key: {}, value: {}", lockKey, lockValue);
                return true;
            } else {
                log.warn("释放分布式锁失败，可能锁已过期或不是锁的持有者，key: {}, value: {}", 
                    lockKey, lockValue);
                return false;
            }
        } catch (Exception e) {
            log.error("释放分布式锁异常，key: {}", lockKey, e);
            return false;
        }
    }

    /**
     * 续期锁（延长锁的过期时间）
     * 
     * @param key 锁的key
     * @param lockValue 锁的value
     * @param expireTime 新的过期时间（秒）
     * @return true-续期成功，false-续期失败
     */
    public boolean renewLock(String key, String lockValue, int expireTime) {
        if (key == null || lockValue == null) {
            return false;
        }
        
        String lockKey = LOCK_PREFIX + key;
        
        try {
            // 使用 Lua 脚本保证原子性：只有锁的持有者才能续期
            String luaScript = 
                "if redis.call('get', KEYS[1]) == ARGV[1] then " +
                "    return redis.call('expire', KEYS[1], ARGV[2]) " +
                "else " +
                "    return 0 " +
                "end";
            
            DefaultRedisScript<Long> script = new DefaultRedisScript<>();
            script.setScriptText(luaScript);
            script.setResultType(Long.class);
            
            Long result = redisTemplate.execute(script, 
                Collections.singletonList(lockKey), lockValue, String.valueOf(expireTime));
            
            if (result != null && result == 1) {
                log.debug("续期分布式锁成功，key: {}, expireTime: {}s", lockKey, expireTime);
                return true;
            } else {
                log.warn("续期分布式锁失败，可能锁已过期或不是锁的持有者，key: {}", lockKey);
                return false;
            }
        } catch (Exception e) {
            log.error("续期分布式锁异常，key: {}", lockKey, e);
            return false;
        }
    }
}




