package com.sky;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Profile;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.transaction.annotation.EnableTransactionManagement;

@SpringBootApplication(scanBasePackages = "com.sky.handler")
@Import({SkyApplication.FerryConfiguration.class, SkyApplication.TakeoutConfiguration.class})
@EnableTransactionManagement //开启注解方式的事务管理
@Slf4j
@EnableCaching//开发缓存注解功能
@EnableScheduling //开启任务调度
public class SkyApplication {
    @Configuration(proxyBeanMethods = false)
    @Profile("ferry")
    @ComponentScan("com.sky.ferry")
    static class FerryConfiguration {
    }

    @Configuration(proxyBeanMethods = false)
    @Profile("!ferry")
    @ComponentScan(basePackages = "com.sky", excludeFilters = {
            @ComponentScan.Filter(type = FilterType.REGEX, pattern = "com\\.sky\\.ferry\\..*")
    })
    static class TakeoutConfiguration {
    }

    public static void main(String[] args) {
        SpringApplication.run(SkyApplication.class, args);
        log.info("server started");
    }
}
