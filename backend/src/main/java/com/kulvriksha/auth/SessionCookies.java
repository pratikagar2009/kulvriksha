package com.kulvriksha.auth;

import com.kulvriksha.config.AppProperties;
import com.kulvriksha.user.User;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseCookie;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.Instant;

@Component
@RequiredArgsConstructor
public class SessionCookies {
    public static final String NAME = "KV_SESSION";
    private final JwtEncoder encoder;
    private final AppProperties props;

    public ResponseCookie issue(User u) {
        Instant now = Instant.now();
        Duration ttl = Duration.ofDays(props.jwtTtlDays());
        JwtClaimsSet claims = JwtClaimsSet.builder()
                .issuer("kulvriksha").subject(String.valueOf(u.getId()))
                .issuedAt(now).expiresAt(now.plus(ttl)).build();
        String token = encoder.encode(JwtEncoderParameters.from(
                JwsHeader.with(MacAlgorithm.HS256).build(), claims)).getTokenValue();
        return base(token).maxAge(ttl).build();
    }

    public ResponseCookie clear() {
        return base("").maxAge(0).build();
    }

    private ResponseCookie.ResponseCookieBuilder base(String value) {
        return ResponseCookie.from(NAME, value).httpOnly(true).secure(props.cookieSecure())
                .sameSite("Strict").path("/");
    }
}
