package com.example.adnews.account;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
public class SecurityConfiguration {
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UserDetailsService users(PublisherDao publishers) {
        return username -> publishers.passwordHash(username)
                .map(hash -> User.withUsername(username).password(hash).roles("PUBLISHER").build())
                .orElseThrow(() -> new UsernameNotFoundException("Unknown publisher"));
    }

    @Bean
    ApplicationRunner configuredPublisher(
            PublisherDao publishers, PasswordEncoder encoder,
            @Value("${news.admin.username}") String username,
            @Value("${news.admin.password}") String password) {
        return args -> {
            if (username.isBlank() && password.isBlank()) {
                return;
            }
            if (username.isBlank() || username.length() > 80 || password.length() < 12
                    || password.getBytes(java.nio.charset.StandardCharsets.UTF_8).length > 72) {
                throw new IllegalStateException("Set a publisher username and a 12–72 byte password.");
            }
            if (publishers.passwordHash(username).filter(hash -> encoder.matches(password, hash)).isEmpty()) {
                publishers.savePublisher(username, encoder.encode(password));
            }
        };
    }

    @Bean
    SecurityFilterChain siteSecurity(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(routes -> routes
                        .requestMatchers("/api/admin/**").hasRole("PUBLISHER")
                        .requestMatchers(HttpMethod.GET, "/api/auth/**").permitAll()
                        .anyRequest().permitAll())
                .requestCache(cache -> cache.disable())
                .exceptionHandling(errors -> errors.authenticationEntryPoint((request, response, ex) ->
                        response.setStatus(HttpServletResponse.SC_UNAUTHORIZED)))
                .formLogin(login -> login.loginProcessingUrl("/api/auth/login").permitAll()
                        .successHandler((request, response, auth) -> response.setStatus(204))
                        .failureHandler((request, response, problem) -> response.setStatus(401)))
                .logout(logout -> logout.logoutUrl("/api/auth/logout")
                        .logoutSuccessHandler((request, response, auth) -> response.setStatus(204)))
                .build();
    }
}
