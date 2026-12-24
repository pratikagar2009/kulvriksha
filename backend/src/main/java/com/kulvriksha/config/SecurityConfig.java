package com.kulvriksha.config;

import com.kulvriksha.auth.SessionCookies;
import com.kulvriksha.user.User;
import com.kulvriksha.user.UserPrincipal;
import com.kulvriksha.user.UserRepository;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpStatus;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.security.authentication.AbstractAuthenticationToken;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.web.util.WebUtils;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

@Slf4j
@Configuration
@EnableScheduling
public class SecurityConfig {

    @Bean
    SecretKey jwtKey(AppProperties props) throws Exception {
        if (props.jwtSecret().startsWith("dev-only")) log.warn("Using the DEV JWT secret. Set APP_JWT_SECRET in production!");
        byte[] key = MessageDigest.getInstance("SHA-256").digest(props.jwtSecret().getBytes(StandardCharsets.UTF_8));
        return new SecretKeySpec(key, "HmacSHA256");
    }

    @Bean
    JwtEncoder jwtEncoder(SecretKey key) {
        return new NimbusJwtEncoder(new ImmutableSecret<>(key));
    }

    @Bean
    JwtDecoder jwtDecoder(SecretKey key) {
        return NimbusJwtDecoder.withSecretKey(key).macAlgorithm(MacAlgorithm.HS256).build();
    }

    /** Reads the JWT from our httpOnly cookie (or a Bearer header for API clients). Ignored on login endpoints. */
    @Bean
    BearerTokenResolver bearerTokenResolver() {
        DefaultBearerTokenResolver header = new DefaultBearerTokenResolver();
        return request -> {
            if (request.getRequestURI().startsWith("/api/auth/")) return null;
            var c = WebUtils.getCookie(request, SessionCookies.NAME);
            if (c != null && !c.getValue().isBlank()) return c.getValue();
            return header.resolve(request);
        };
    }

    /** Loads the user on every request so deactivation and role changes take effect immediately. */
    @Bean
    Converter<Jwt, AbstractAuthenticationToken> userConverter(UserRepository users) {
        return jwt -> {
            User u = users.findById(Long.valueOf(jwt.getSubject())).filter(User::isActive)
                    .orElseThrow(() -> new BadCredentialsException("Account inactive"));
            return new UsernamePasswordAuthenticationToken(UserPrincipal.of(u), jwt,
                    List.of(new SimpleGrantedAuthority("ROLE_" + u.getRole().name())));
        };
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http, BearerTokenResolver resolver,
                                    Converter<Jwt, AbstractAuthenticationToken> converter) throws Exception {
        http
                // Session cookie is SameSite=Strict + httpOnly and the API is same-origin only, so CSRF tokens are not needed.
                .csrf(c -> c.disable())
                .cors(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .requestMatchers("/api/auth/**", "/actuator/health/**", "/actuator/health").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/**").authenticated()
                        .anyRequest().denyAll())
                .oauth2ResourceServer(o -> o
                        .bearerTokenResolver(resolver)
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                        .jwt(j -> j.jwtAuthenticationConverter(converter)))
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .headers(h -> h
                        .frameOptions(f -> f.deny())
                        .referrerPolicy(r -> r.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.SAME_ORIGIN)));
        return http.build();
    }
}
