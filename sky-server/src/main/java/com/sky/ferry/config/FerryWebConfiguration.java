package com.sky.ferry.config;

import com.sky.ferry.security.FerryAccountInterceptor;
import lombok.RequiredArgsConstructor;
import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import springfox.documentation.builders.ApiInfoBuilder;
import springfox.documentation.builders.RequestHandlerSelectors;
import springfox.documentation.spi.DocumentationType;
import springfox.documentation.spring.web.plugins.Docket;

@Configuration
@MapperScan("com.sky.ferry.mapper")
@RequiredArgsConstructor
public class FerryWebConfiguration implements WebMvcConfigurer {
    private final FerryAccountInterceptor accountInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(accountInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/auth/login", "/api/auth/register");
    }

    @Bean
    public Docket ferryDocket() {
        return new Docket(DocumentationType.SWAGGER_2)
                .apiInfo(new ApiInfoBuilder().title("轮渡码头管理接口").version("1.0").build())
                .select()
                .apis(RequestHandlerSelectors.basePackage("com.sky.ferry.controller"))
                .build();
    }
}
