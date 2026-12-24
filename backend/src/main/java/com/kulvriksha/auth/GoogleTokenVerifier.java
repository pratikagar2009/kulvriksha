package com.kulvriksha.auth;

import com.kulvriksha.common.ApiException;
import com.kulvriksha.config.AppProperties;
import com.kulvriksha.person.PersonService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.jwt.*;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

/** Checks the ID token from the Google button: Google's signature, meant for this site, not expired, email verified. */
@Slf4j
@Component
public class GoogleTokenVerifier {
    private static final Set<String> ISSUERS = Set.of("https://accounts.google.com", "accounts.google.com");
    private final NimbusJwtDecoder decoder;

    public record GoogleAccount(String sub, String email) {}

    public GoogleTokenVerifier(AppProperties props) {
        decoder = NimbusJwtDecoder.withJwkSetUri(props.google().jwksUri()).build();
        decoder.setJwtValidator(new DelegatingOAuth2TokenValidator<>(
                new JwtTimestampValidator(),
                new JwtClaimValidator<Object>("iss", iss -> iss != null && ISSUERS.contains(iss.toString())),
                new JwtClaimValidator<List<String>>("aud", aud -> aud != null && aud.contains(props.google().clientId()))));
    }

    public GoogleAccount verify(String credential) {
        Jwt jwt;
        try {
            jwt = decoder.decode(credential);
        } catch (BadJwtException e) {
            log.warn("Google sign-in refused: {}", e.getMessage());
            throw refused("Google sign-in didn't work. Please try again.");
        } catch (JwtException e) {
            log.error("Could not check a Google sign-in: {}", e.getMessage());
            throw new ApiException(HttpStatus.BAD_GATEWAY, "GOOGLE_FAILED", "Could not reach Google. Please try again.");
        }
        String email = PersonService.normalizeEmail(jwt.getClaimAsString("email"));
        if (jwt.getSubject() == null || email == null || !Boolean.TRUE.equals(jwt.getClaimAsBoolean("email_verified")))
            throw refused("Your Google account needs a verified email address.");
        return new GoogleAccount(jwt.getSubject(), email);
    }

    private static ApiException refused(String message) {
        return new ApiException(HttpStatus.UNAUTHORIZED, "GOOGLE_REFUSED", message);
    }
}
