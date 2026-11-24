package com.sky.interceptor;

import com.sky.annotation.RateLimiter;
import com.sky.exception.BaseException;
import com.sky.utils.RedisRateLimiterUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.lang.reflect.Method;

/**
 * 限流拦截器
 */
@Component
@Slf4j
public class RateLimiterInterceptor implements HandlerInterceptor {

    @Autowired
    private RedisRateLimiterUtil rateLimiterUtil;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        // 只处理方法级别的请求
        if (!(handler instanceof HandlerMethod)) {
            log.info("handler不是HandlerMethod，直接放行:{}", handler);
            return true;
        }

        HandlerMethod handlerMethod = (HandlerMethod) handler;
        Method method = handlerMethod.getMethod();
        
        // 检查方法是否有@RateLimiter注解
        RateLimiter rateLimiter = method.getAnnotation(RateLimiter.class);
        if (rateLimiter == null) {
            // 检查类上是否有注解
            rateLimiter = method.getDeclaringClass().getAnnotation(RateLimiter.class);
        }
        
        if (rateLimiter == null) {
            return true; // 没有限流注解，直接放行
        }

        // 构建限流的key
        String key = buildKey(rateLimiter, request, handlerMethod);
        
        // 执行限流检查
        boolean allowed = rateLimiterUtil.tryAcquire(key, rateLimiter.limit(), rateLimiter.window());
        
        if (!allowed) {
            log.warn("请求被限流，key: {}, limit: {}, window: {}s, uri: {}", 
                key, rateLimiter.limit(), rateLimiter.window(), request.getRequestURI());
            throw new BaseException(rateLimiter.message());
        }

        return true;
    }

    /**
     * 构建限流的key
     */
    private String buildKey(RateLimiter rateLimiter, HttpServletRequest request, HandlerMethod handlerMethod) {
        String key = rateLimiter.key();
        
        // 如果key为空，使用默认key：类名:方法名
        if (key == null || key.trim().isEmpty()) {
            String className = handlerMethod.getBeanType().getSimpleName();
            String methodName = handlerMethod.getMethod().getName();
            key = "rateLimiter:" + className + ":" + methodName;
        } else {
            // 如果key不为空，添加前缀
            key = "rateLimiter:" + key;
        }
        
        // 可以添加IP、用户ID等作为key的一部分
        String ip = getClientIp(request);
        key = key + ":" + ip;
        
        return key;
    }

    /**
     * 获取客户端IP地址
     */
    private String getClientIp(HttpServletRequest request) {
        String ip = request.getHeader("X-Forwarded-For");
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("Proxy-Client-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("WL-Proxy-Client-IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("HTTP_CLIENT_IP");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getHeader("HTTP_X_FORWARDED_FOR");
        }
        if (ip == null || ip.isEmpty() || "unknown".equalsIgnoreCase(ip)) {
            ip = request.getRemoteAddr();
        }
        // 处理多个IP的情况，取第一个
        if (ip != null && ip.contains(",")) {
            ip = ip.split(",")[0].trim();
        }
        return ip != null ? ip : "unknown";
    }
}

