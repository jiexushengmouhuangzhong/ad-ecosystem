package cn.adlab.video;

import java.nio.charset.StandardCharsets;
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
import org.springframework.security.web.csrf.CsrfTokenRequestAttributeHandler;

@Configuration
class SecurityConfig {
    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        return http.authorizeHttpRequests(auth -> auth
                .requestMatchers(HttpMethod.POST, "/api/admin/login").permitAll()
                .requestMatchers("/api/admin/**").hasRole("PUBLISHER")
                .anyRequest().permitAll())
            .csrf(csrf -> csrf.csrfTokenRequestHandler(new CsrfTokenRequestAttributeHandler()))
            .requestCache(cache -> cache.disable())
            .formLogin(form -> form.loginProcessingUrl("/api/admin/login")
                .successHandler((req, res, auth) -> res.setStatus(204))
                .failureHandler((req, res, error) -> res.setStatus(401)))
            .logout(logout -> logout.logoutUrl("/api/admin/logout")
                .logoutSuccessHandler((req, res, auth) -> res.setStatus(204)))
            .exceptionHandling(exceptions -> exceptions.authenticationEntryPoint((req, res, error) -> res.setStatus(401)))
            .build();
    }

    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    UserDetailsService users(PublisherDao publishers) {
        return username -> publishers.passwordHash(username)
            .map(hash -> User.withUsername(username).password(hash).roles("PUBLISHER").build())
            .orElseThrow(() -> new UsernameNotFoundException("Publisher not found"));
    }

    @Bean
    ApplicationRunner provisionPublisher(PublisherDao publishers, PasswordEncoder passwords,
        @Value("${video.publisher-username}") String username, @Value("${video.publisher-password}") String password) {
        return args -> {
            if (username.isEmpty() && password.isEmpty()) return;
            if (username.isBlank() || username.length() > 80 || password.length() < 12
                    || password.getBytes(StandardCharsets.UTF_8).length > 72) {
                throw new IllegalArgumentException("Set publisher username and a password of 12 to 72 UTF-8 bytes");
            }
            if (publishers.passwordHash(username).isEmpty()) {
                publishers.createIfMissing(username, passwords.encode(password));
            }
        };
    }
}
