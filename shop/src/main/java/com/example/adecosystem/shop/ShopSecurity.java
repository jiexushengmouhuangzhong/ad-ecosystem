package com.example.adecosystem.shop;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;

@Configuration
class ShopSecurity {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UserDetailsService merchant(PasswordEncoder encoder, @Value("${SHOP_MERCHANT_USERNAME:merchant}") String username,
                                @Value("${SHOP_MERCHANT_PASSWORD:}") String password) {
        if (password.isBlank()) {
            return ignored -> { throw new UsernameNotFoundException("Merchant login is disabled"); };
        }
        String passwordHash = encoder.encode(password);
        return requested -> {
            if (!username.equals(requested)) {
                throw new UsernameNotFoundException("Unknown merchant");
            }
            return User.withUsername(username).password(passwordHash).roles("MERCHANT").build();
        };
    }

    @Bean
    SecurityFilterChain shopFilters(HttpSecurity http) throws Exception {
        return http
                .authorizeHttpRequests(access -> access
                        .requestMatchers(HttpMethod.GET, "/api/products/**", "/api/csrf", "/api/health", "/health",
                                "/actuator/health", "/error").permitAll()
                        .requestMatchers(HttpMethod.POST, "/api/products/*/ad-arrival", "/api/ad-personalization/code",
                                "/api/ad-personalization/revoke").permitAll()
                        .requestMatchers("/api/merchant/**").hasRole("MERCHANT")
                        .anyRequest().denyAll())
                .exceptionHandling(errors -> errors.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .formLogin(form -> form.loginProcessingUrl("/api/merchant/login")
                        .successHandler((request, response, user) -> response.setStatus(204))
                        .failureHandler((request, response, failure) -> response.setStatus(401)).permitAll())
                .logout(logout -> logout.logoutUrl("/api/merchant/logout")
                        .deleteCookies("shop_session").logoutSuccessHandler((request, response, user) -> response.setStatus(204)))
                .build();
    }
}
