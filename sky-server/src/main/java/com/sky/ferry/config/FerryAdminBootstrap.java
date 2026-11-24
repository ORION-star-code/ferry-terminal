package com.sky.ferry.config;

import com.sky.dto.FerryRegistrationDTO;
import com.sky.ferry.service.FerryAccountService;
import org.springframework.boot.ApplicationRunner;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class FerryAdminBootstrap {
    @Bean
    @ConfigurationProperties(prefix = "ferry.bootstrap")
    public FerryRegistrationDTO initialFerryAdmin() {
        return new FerryRegistrationDTO();
    }

    @Bean
    public ApplicationRunner createInitialFerryAdmin(FerryAccountService accounts,
                                                       FerryRegistrationDTO initialFerryAdmin) {
        return args -> {
            String password = initialFerryAdmin.getPassword();
            if (password != null && !password.isEmpty()) {
                accounts.bootstrapAdmin(initialFerryAdmin);
            }
        };
    }
}
