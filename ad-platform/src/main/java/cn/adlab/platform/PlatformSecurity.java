package cn.adlab.platform;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.userdetails.User;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.security.core.userdetails.UsernameNotFoundException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

@Configuration
class PlatformSecurity {
  @Bean
  SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
    return http.csrf(c -> c.ignoringRequestMatchers("/partner/v1/**"))
        .authorizeHttpRequests(
            a ->
                a.requestMatchers(
                        "/error",
                        "/api/health",
                        "/api/csrf",
                        "/api/login",
                        "/partner/v1/**")
                    .permitAll()
                    .requestMatchers("/api/admin/**")
                    .hasRole("ADMIN")
                    .requestMatchers("/api/advertiser/**")
                    .hasRole("ADVERTISER")
                    .requestMatchers("/api/publisher/**")
                    .hasRole("PUBLISHER")
                    .anyRequest()
                    .authenticated())
        .exceptionHandling(
            e -> e.authenticationEntryPoint((request, response, ex) -> response.sendError(401)))
        .formLogin(
            f ->
                f.loginProcessingUrl("/api/login")
                    .successHandler((request, response, auth) -> response.setStatus(204))
                    .failureHandler((request, response, ex) -> response.sendError(401, "账号或密码有误")))
        .logout(
            l ->
                l.logoutUrl("/api/logout")
                    .logoutSuccessHandler((request, response, auth) -> response.setStatus(204)))
        .requestCache(c -> c.disable())
        .build();
  }

  @Bean
  PasswordEncoder passwordEncoder() {
    return new BCryptPasswordEncoder();
  }

  @Bean
  UserDetailsService accounts(MemberDao dao) {
    return username ->
        dao.account(username)
            .map(
                a ->
                    User.withUsername(a.username())
                        .password(a.passwordHash())
                        .roles(a.role())
                        .build())
            .orElseThrow(() -> new UsernameNotFoundException("Unknown platform account"));
  }

  @Bean
  ApplicationRunner bootstrap(MemberDao dao, PasswordEncoder encoder, Environment env) {
    return args -> {
      seedMember(dao, env, "shop", "山野商店", "SHOP");
      seedMember(dao, env, "news", "新闻媒体", "MEDIA");
      seedMember(dao, env, "video", "短视频媒体", "MEDIA");
      if (dao.byId("news").isPresent()) dao.addSlot("news-detail", "news", "新闻详情页", "IMAGE", true);
      if (dao.byId("video").isPresent())
        dao.addSlot("video-feed", "video", "短视频信息流", "VIDEO", true);
      seedAccount(dao, encoder, env, "ADMIN", "admin", null);
      seedAccount(dao, encoder, env, "ADVERTISER", "advertiser", "shop");
      seedAccount(dao, encoder, env, "NEWS", "news-publisher", "news");
      seedAccount(dao, encoder, env, "VIDEO", "video-publisher", "video");
    };
  }

  private void seedMember(MemberDao dao, Environment env, String id, String name, String kind) {
    String token = env.getProperty("ADS_" + id.toUpperCase(java.util.Locale.ROOT) + "_TOKEN", "");
    if (!token.isBlank()) {
      if (token.length() < 24)
        throw new IllegalStateException("Partner tokens must have at least 24 characters");
      dao.add(id, name, kind, hash(token), true);
    }
  }

  private void seedAccount(
      MemberDao dao,
      PasswordEncoder encoder,
      Environment env,
      String key,
      String fallback,
      String member) {
    String pass = env.getProperty("ADS_" + key + "_PASSWORD", "");
    if (pass.isBlank()) return;
    if (!validPassword(pass))
      throw new IllegalStateException(
          "Bootstrap password must be 12+ characters and at most 72 UTF-8 bytes");
    String role = member == null ? "ADMIN" : member.equals("shop") ? "ADVERTISER" : "PUBLISHER";
    dao.addAccount(
        env.getProperty("ADS_" + key + "_USERNAME", fallback),
        encoder.encode(pass),
        role,
        member,
        true);
  }

  static boolean validPassword(String value) {
    return value != null
        && value.length() >= 12
        && value.getBytes(StandardCharsets.UTF_8).length <= 72;
  }

  static String hash(String value) {
    try {
      return HexFormat.of()
          .formatHex(
              MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)));
    } catch (NoSuchAlgorithmException e) {
      throw new IllegalStateException(e);
    }
  }
}
