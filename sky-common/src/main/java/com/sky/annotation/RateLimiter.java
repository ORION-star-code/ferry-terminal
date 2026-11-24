package com.sky.annotation;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 限流注解
 * 用于标记需要限流的接口
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface RateLimiter {
    
    /**
     * 限流的key，支持SpEL表达式
     * 如：#{#userId}、#{#request.getHeader('token')}
     * 如果为空，则使用 类名:方法名 作为key
     */
    String key() default "";
    
    /**
     * 限制的请求数（时间窗口内的最大请求数）
     */
    int limit() default 100;
    
    /**
     * 时间窗口（秒）
     */
    int window() default 1;
    
    /**
     * 限流提示信息
     */
    String message() default "请求过于频繁，请稍后再试";
}




