package com.gaurav.ticketing.ratelimit;

import com.gaurav.ticketing.observability.BookingMetrics;
import com.gaurav.ticketing.security.AppUserPrincipal;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.http.MediaType;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.web.filter.OncePerRequestFilter;

public class RateLimitFilter extends OncePerRequestFilter {

    private final AtomicWindowLimiter limiter;
    private final RateLimitProperties properties;
    private final BookingMetrics bookingMetrics;

    public RateLimitFilter(
            AtomicWindowLimiter limiter,
            RateLimitProperties properties,
            BookingMetrics bookingMetrics
    ) {
        this.limiter = limiter;
        this.properties = properties;
        this.bookingMetrics = bookingMetrics;
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain
    ) throws ServletException, IOException {
        if (!properties.enabled()) {
            filterChain.doFilter(request, response);
            return;
        }

        String path = request.getRequestURI();
        String method = request.getMethod();

        if ("POST".equalsIgnoreCase(method) && path.startsWith("/api/auth/")) {
            String bucket = "auth:" + resolveClientAddress(request);
            if (!applyLimit("auth", bucket, properties.auth(), response)) {
                return;
            }
        } else if ("POST".equalsIgnoreCase(method) && (path.equals("/api/bookings") || path.matches("^/api/shows/\\d+/holds$"))) {
            String bucket = "booking:" + resolvePrincipalOrClient(request);
            if (!applyLimit("booking", bucket, properties.booking(), response)) {
                return;
            }
        }

        filterChain.doFilter(request, response);
    }

    private boolean applyLimit(
            String scope,
            String bucket,
            RateLimitProperties.Policy policy,
            HttpServletResponse response
    ) throws IOException {
        AtomicWindowLimiter.RateLimitDecision decision = limiter.check(bucket, policy.limit(), policy.window());
        response.setHeader("X-RateLimit-Limit", String.valueOf(decision.limit()));
        response.setHeader("X-RateLimit-Remaining", String.valueOf(decision.remaining()));

        if (!decision.allowed()) {
            bookingMetrics.incrementRateLimitRejected(scope);
            response.setStatus(429);
            response.setHeader("Retry-After", String.valueOf(decision.retryAfterSeconds()));
            response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
            response.getWriter().write(
                    "{\"type\":\"about:blank\",\"title\":\"Too Many Requests\",\"status\":429,\"detail\":\"Rate limit exceeded. Please retry later.\",\"errorCode\":\"RATE_LIMIT_EXCEEDED\"}"
            );
            return false;
        }
        return true;
    }

    private String resolvePrincipalOrClient(HttpServletRequest request) {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AppUserPrincipal principal) {
            return "user:" + principal.getId();
        }
        return "ip:" + resolveClientAddress(request);
    }

    private String resolveClientAddress(HttpServletRequest request) {
        String addr = request.getRemoteAddr();
        return (addr == null || addr.isBlank()) ? "unknown" : addr;
    }
}
