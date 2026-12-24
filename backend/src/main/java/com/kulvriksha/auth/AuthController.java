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
    private final UserRepository users;
    private final SessionCookies cookies;
    private final AppProperties props;
    private final MeController me;
    private final AuditService audit;

    public record OtpRequest(@NotBlank String phone) {}

    public record VerifyRequest(@NotBlank String phone, @NotBlank @Pattern(regexp = "\\d{6}") String code) {}

    @PostMapping("/otp/request")
    public Map<String, Object> request(@Valid @RequestBody OtpRequest req, HttpServletRequest http) {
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
        String phone = otp.verify(req.phone(), req.code());
        User u = users.findByPhone(phone).orElseGet(() -> {
            User n = new User();
            n.setPhone(phone);
            return n;
        });
        if (!u.isActive()) throw ApiException.forbidden("This account has been deactivated. Contact your family admin.");
        if (props.adminPhoneList().contains(phone)) u.setRole(Role.ADMIN);
        boolean isNew = u.getId() == null;
        u.setLastLoginAt(Instant.now());
        u = users.save(u);
        audit.log(u.getId(), isNew ? "SIGNUP" : "LOGIN", "USER", u.getId(), null);
        return ResponseEntity.ok()
                .header(HttpHeaders.SET_COOKIE, cookies.issue(u).toString())
                .body(me.build(u));
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout() {
        return ResponseEntity.noContent().header(HttpHeaders.SET_COOKIE, cookies.clear().toString()).build();
    }
}
