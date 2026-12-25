package dev.bored.labs.common.dev;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;

/** DEV ONLY (profile "dev"): lets the unauthenticated /dev/token endpoint through. */
@Profile("dev")
@Configuration
public class DevSecurityConfig {

    @Bean
    @Order(1)
    SecurityFilterChain devChain(HttpSecurity http) throws Exception {
        http.securityMatcher("/dev/**")
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(a -> a.anyRequest().permitAll());
        return http.build();
    }
}
