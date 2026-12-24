package com.kulvriksha.auth;

import com.kulvriksha.config.AppProperties;
import com.kulvriksha.user.MeController;
import com.kulvriksha.user.Role;
import com.kulvriksha.user.User;
import com.kulvriksha.user.UserRepository;
import com.kulvriksha.audit.AuditService;
import com.kulvriksha.common.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpHeaders;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.time.Instant;
import java.util.HashMap;
import java.util.Map;

@RestController
@RequestMapping("/api/auth")
@RequiredArgsConstructor
public class AuthController {
    private final OtpService otp;
    private final GoogleTokenVerifier google;
    private final UserRepository users;
    private final SessionCookies cookies;
    private final AppProperties props;
    private final MeController me;
    private final AuditService audit;

    public record OtpRequest(@NotBlank String phone) {}

    public record GoogleRequest(@NotBlank String credential) {}

    public record LoginConfig(String googleClientId, boolean phoneLogin) {}

    public record VerifyRequest(@NotBlank String phone, @NotBlank @Pattern(regexp = "\\d{6}") String code) {}

    @PostMapping("/otp/request")
    public Map<String, Object> request(@Valid @RequestBody OtpRequest req, HttpServletRequest http) {
        requirePhoneLogin();
        var r = otp.request(req.phone(), http.getRemoteAddr());
        Map<String, Object> out = new HashMap<>();
        out.put("sent", true);
        out.put("phone", PhoneService.mask(r.phone()));
        if (r.devCode() != null) out.put("devCode", r.devCode());
        return out;
    }

    @PostMapping("/otp/verify")
    @Transactional
    public ResponseEntity<MeController.MeResponse> verify(@Valid @RequestBody VerifyRequest req) {
        requirePhoneLogin();
        String phone = otp.verify(req.phone(), req.code());
        User u = users.findByPhone(phone).orElseGet(() -> {
            User n = new User();
            n.setPhone(phone);
            return n;
        });
        return signIn(u, props.adminPhoneList().contains(phone));
    }

    /** Which sign-in buttons the login page shows. The client id is public by design. */
    @GetMapping("/config")
    public LoginConfig config() {
        return new LoginConfig(props.googleLogin() ? props.google().clientId() : null, props.phoneLogin());
    }

    @PostMapping("/google")
    @Transactional
    public ResponseEntity<MeController.MeResponse> google(@Valid @RequestBody GoogleRequest req) {
        if (!props.googleLogin()) throw ApiException.forbidden("Google sign-in is switched off");
        var g = google.verify(req.credential());
        User u = users.findByGoogleSub(g.sub()).orElseGet(User::new);
        if (!g.email().equals(u.getEmail())) {
            // An email that moved to a different Google account must not open the old member's profile.
            if (users.findByEmail(g.email()).isPresent())
                throw ApiException.conflict("EMAIL_IN_USE", "This email belongs to another member. Contact your family admin.");
            u.setEmail(g.email());
        }
        u.setGoogleSub(g.sub());
        return signIn(u, props.adminEmailList().contains(g.email()));
    }

    private ResponseEntity<MeController.MeResponse> signIn(User u, boolean admin) {
        if (!u.isActive()) throw ApiException.forbidden("This account has been deactivated. Contact your family admin.");
        if (admin) u.setRole(Role.ADMIN);
        boolean isNew = u.getId() == null;
        u.setLastLoginAt(Instant.now());
        u = users.save(u);
        audit.log(u.getId(), isNew ? "SIGNUP" : "LOGIN", "USER", u.getId(), null);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookies.issue(u).toString())
                .body(me.build(u));
    }

    private void requirePhoneLogin() {
        if (!props.phoneLogin()) throw ApiException.forbidden("Phone sign-in is switched off");
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookies.clear().toString()).build();
    }
}
