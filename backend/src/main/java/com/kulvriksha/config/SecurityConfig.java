package com.kulvriksha.config;

import com.kulvriksha.auth.SessionCookies;
import com.kulvriksha.user.User;
import com.kulvriksha.user.UserPrincipal;
import com.kulvriksha.user.UserRepository;
import com.nimbusds.jose.jwk.source.ImmutableSecret;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.convert.converter.Converter;
import org.springframework.http.HttpMethod;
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
import org.springframework.security.oauth2.server.resource.web.authentication.BearerTokenAuthenticationFilter;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.HttpStatusEntryPoint;
import org.springframework.web.util.WebUtils;

import jakarta.servlet.DispatcherType;

import javax.crypto.SecretKey;
import javax.crypto.spec.SecretKeySpec;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;

@Configuration
@EnableScheduling
public class SecurityConfig {
    private static final String CSP = "default-src 'self'; img-src 'self' data: blob:; "
            + "style-src 'self' 'unsafe-inline' https://fonts.googleapis.com https://accounts.google.com/gsi/style; font-src 'self' https://fonts.gstatic.com; "
            + "script-src 'self' https://accounts.google.com/gsi/client; connect-src 'self' https://accounts.google.com/gsi/; "
            + "frame-src https://accounts.google.com/gsi/; frame-ancestors 'none'; base-uri 'self'; form-action 'self'";

    @Bean
    SecretKey jwtKey(AppProperties props) throws Exception {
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

    /** Reads the JWT from our httpOnly cookie (or a Bearer header for API clients). Ignored on login endpoints and
     *  on the public pages, so a session that no longer works can't keep anyone from the sign-in page. */
    @Bean
    BearerTokenResolver bearerTokenResolver() {
        DefaultBearerTokenResolver header = new DefaultBearerTokenResolver();
        return request -> {
            String path = request.getRequestURI();
            if (!path.startsWith("/api/") || path.startsWith("/api/auth/")) return null;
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
                                    Converter<Jwt, AbstractAuthenticationToken> converter,
                                    RateLimiter limiter, AppProperties props) throws Exception {
        http
                // Session cookie is SameSite=Strict + httpOnly and the API is same-origin only, so CSRF tokens are not needed.
                .csrf(c -> c.disable())
                .cors(c -> c.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(a -> a
                        .dispatcherTypeMatchers(DispatcherType.FORWARD, DispatcherType.ERROR).permitAll()
                        .requestMatchers("/api/auth/**", "/actuator/health/**", "/actuator/health").permitAll()
                        .requestMatchers("/api/admin/**").hasRole("ADMIN")
                        .requestMatchers("/api/**").authenticated()
                        // Everything else is the public web app shell (HTML, scripts, icons).
                        .requestMatchers(HttpMethod.GET, "/**").permitAll()
                        .requestMatchers(HttpMethod.HEAD, "/**").permitAll()
                        .anyRequest().denyAll())
                .oauth2ResourceServer(o -> o
                        .bearerTokenResolver(resolver)
                        .authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED))
                        .jwt(j -> j.jwtAuthenticationConverter(converter)))
                .addFilterAfter(new RateLimitFilter(limiter, props.clientIpHeader()), BearerTokenAuthenticationFilter.class)
                .exceptionHandling(e -> e.authenticationEntryPoint(new HttpStatusEntryPoint(HttpStatus.UNAUTHORIZED)))
                .headers(h -> h
                        .contentSecurityPolicy(c -> c.policyDirectives(CSP))
                        .permissionsPolicyHeader(p -> p.policy("camera=(), microphone=(), geolocation=()"))
                        .frameOptions(f -> f.deny())
                        // Google's button needs to see which site it is on.
                        .referrerPolicy(r -> r.policy(org.springframework.security.web.header.writers.ReferrerPolicyHeaderWriter.ReferrerPolicy.STRICT_ORIGIN_WHEN_CROSS_ORIGIN)));
        return http.build();
    }
}
