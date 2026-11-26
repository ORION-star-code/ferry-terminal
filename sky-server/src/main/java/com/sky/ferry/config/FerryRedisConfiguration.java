package com.sky.ferry.config;

import com.sky.exception.BusinessException;
import com.sky.utils.RedisRateLimiterUtil;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisPassword;
import org.springframework.data.redis.connection.RedisStandaloneConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceClientConfiguration;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import java.time.Duration;

@Configuration(proxyBeanMethods = false)
@ConditionalOnProperty(prefix="ferry.redis", name="enabled", havingValue="true")
public class FerryRedisConfiguration {
    @Bean
    LettuceConnectionFactory ferryRedisConnectionFactory(@Value("${ferry.redis.host}") String host,
            @Value("${ferry.redis.port}") int port, @Value("${ferry.redis.password}") String password) {
        RedisStandaloneConfiguration server = new RedisStandaloneConfiguration(host, port);
        if (!password.isEmpty()) {
            server.setPassword(RedisPassword.of(password));
        }
        return new LettuceConnectionFactory(server, LettuceClientConfiguration.builder()
                .commandTimeout(Duration.ofSeconds(1)).build());
    }

    @Bean
    RedisRateLimiterUtil ferryRedisRateLimiter(LettuceConnectionFactory factory) {
        return new RedisRateLimiterUtil(new StringRedisTemplate(factory));
    }

    @Bean
    WebMvcConfigurer authRateLimit(RedisRateLimiterUtil limiter) {
        return new WebMvcConfigurer() {
            @Override
            public void addInterceptors(InterceptorRegistry registry) {
                registry.addInterceptor(new HandlerInterceptor() {
                    @Override
                    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                        String key = "ferry:auth:" + request.getServletPath() + ":" + request.getRemoteAddr();
                        if (!limiter.tryAcquire(key, 30, 60)) {
                            throw new BusinessException(429, "请求过于频繁，请稍后重试");
                        }
                        return true;
                    }
                }).addPathPatterns("/api/auth/login", "/api/auth/register", FerryWebConfiguration.TICKET_NOTICE_LOOKUP);
            }
        };
    }
}
