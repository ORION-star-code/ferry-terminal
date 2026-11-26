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
import springfox.documentation.service.ApiKey;
import springfox.documentation.service.AuthorizationScope;
import springfox.documentation.service.SecurityReference;
import springfox.documentation.spi.service.contexts.SecurityContext;
import springfox.documentation.spring.web.plugins.Docket;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

@Configuration
@MapperScan("com.sky.ferry.mapper")
@RequiredArgsConstructor
public class FerryWebConfiguration implements WebMvcConfigurer {
    static final String TICKET_NOTICE_LOOKUP = "/api/notices/ticket-lookup";
    private static final List<String> PUBLIC_PATHS = Arrays.asList("/api/auth/login", "/api/auth/register", TICKET_NOTICE_LOOKUP);
    private final FerryAccountInterceptor accountInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(accountInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns(PUBLIC_PATHS);
    }

    @Bean
    public Docket ferryDocket() {
        return new Docket(DocumentationType.SWAGGER_2)
                .apiInfo(new ApiInfoBuilder().title("轮渡码头管理接口").version("1.0")
                        .description("先登录，再在 Knife4j 全局认证中填入 Bearer <token>。").build())
                .securitySchemes(Collections.singletonList(new ApiKey("BearerAuth", "Authorization", "header")))
                .securityContexts(Collections.singletonList(SecurityContext.builder()
                        .securityReferences(Collections.singletonList(new SecurityReference("BearerAuth", new AuthorizationScope[0])))
                        .operationSelector(operation -> !PUBLIC_PATHS.contains(operation.requestMappingPattern()))
                        .build()))
                .select()
                .apis(RequestHandlerSelectors.basePackage("com.sky.ferry.controller"))
                .build();
    }
}
