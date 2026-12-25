package com.kulvriksha.config;

import com.kulvriksha.user.UserPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;
import org.springframework.web.util.UrlPathHelper;

import java.io.IOException;
import java.time.Duration;

/** Limits sign-in attempts by network address, and everything else by member. Runs once we know who is asking. */
@RequiredArgsConstructor
public class RateLimitFilter extends OncePerRequestFilter {
    /** SIGN_IN is generous because mobile networks put many people behind one address. */
    enum Limit {
        SIGN_IN(60, Duration.ofMinutes(1)),
        /** Photos and profile pictures. */
        UPLOAD(30, Duration.ofMinutes(10)),
        /** Requests that reveal whether an email or phone number is already known. */
        CONTACT(100, Duration.ofMinutes(10)),
        /** A large tree loads many pictures at once. */
        PICTURE(1500, Duration.ofMinutes(1)),
        GENERAL(300, Duration.ofMinutes(1));

        final int max;
        final Duration per;

        Limit(int max, Duration per) {
            this.max = max;
            this.per = per;
        }
    }

    private final RateLimiter limiter;
    /** Header the host's proxy always overwrites with the real address. Blank = use the connection's address. */
    private final String clientIpHeader;

    @Override
    protected void doFilterInternal(HttpServletRequest req, HttpServletResponse res, FilterChain chain)
            throws ServletException, IOException {
        String path = UrlPathHelper.defaultInstance.getPathWithinApplication(req); // decoded, as the controllers see it
        String who = null;
        Limit limit = null;
        if (path.startsWith("/api/auth/")) {
            limit = Limit.SIGN_IN;
            who = "ip:" + clientIp(req);
        } else if (path.startsWith("/api/")) {
            var auth = SecurityContextHolder.getContext().getAuthentication();
            if (auth != null && auth.getPrincipal() instanceof UserPrincipal u) {
                limit = limitFor(req.getMethod(), path);
                who = "user:" + u.id();
            }
        }
        long wait = limit == null ? 0 : limiter.hit(limit + ":" + who, limit.max, limit.per);
        if (wait == 0) {
            chain.doFilter(req, res);
            return;
        }
        res.setStatus(429);
        res.setHeader("Retry-After", String.valueOf(wait));
        res.setContentType("application/json");
        String when = wait < 60 ? wait + " seconds" : wait < 120 ? "a minute or two" : (wait / 60 + 1) + " minutes";
        res.getWriter().write("{\"code\":\"RATE_LIMITED\",\"message\":\"That's a lot of requests. Please try again in " + when + ".\"}");
    }

    static Limit limitFor(String method, String path) {
        boolean picture = path.matches("/api/persons/[^/]+/avatar|/api/photos/[^/]+/file");
        if (picture && method.equals("GET")) return Limit.PICTURE;
        if (method.equals("POST") && path.matches("/api/persons/[^/]+/(photos|avatar)")) return Limit.UPLOAD;
        if (method.equals("POST") && path.matches("/api/persons/[^/]+/(relatives|same-as)")
                || method.equals("PUT") && path.matches("/api/persons/[^/]+")) return Limit.CONTACT;
        return Limit.GENERAL;
    }

    private String clientIp(HttpServletRequest req) {
        String ip = clientIpHeader == null || clientIpHeader.isBlank() ? null : req.getHeader(clientIpHeader);
        return ip == null || ip.isBlank() ? req.getRemoteAddr() : ip.trim();
    }
}
