package io.highqps.vendor.flashsale.web;

import io.highqps.vendor.flashsale.config.FlashSaleProperties;
import io.highqps.vendor.flashsale.service.LocalAdmissionGate;
import io.highqps.vendor.flashsale.service.RedisRateLimiter;
import io.highqps.vendor.flashsale.service.RedisRateLimiter.Decision;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

@Component
public class PurchaseRateLimitFilter extends OncePerRequestFilter {

    private static final Logger log = LoggerFactory.getLogger(PurchaseRateLimitFilter.class);

    private final RedisRateLimiter rateLimiter;
    private final LocalAdmissionGate localAdmissionGate;
    private final ClientIpResolver clientIpResolver;
    private final FlashSaleProperties properties;
    private final ObjectMapper objectMapper;

    public PurchaseRateLimitFilter(
            RedisRateLimiter rateLimiter,
            LocalAdmissionGate localAdmissionGate,
            ClientIpResolver clientIpResolver,
            FlashSaleProperties properties,
            ObjectMapper objectMapper) {
        this.rateLimiter = rateLimiter;
        this.localAdmissionGate = localAdmissionGate;
        this.clientIpResolver = clientIpResolver;
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        return !"POST".equals(request.getMethod()) || !request.getRequestURI().endsWith("/purchase");
    }

    @Override
    protected void doFilterInternal(
            HttpServletRequest request,
            HttpServletResponse response,
            FilterChain filterChain) throws ServletException, IOException {
        try {
            String clientIp = clientIpResolver.resolve(request);
            Decision localDecision = localAdmissionGate.tryAcquire(
                    "ip", clientIp, properties.rateLimit().localIp());
            if (!localDecision.allowed()) {
                reject(response, localDecision, "Local client burst exceeded");
                return;
            }
            Decision decision = rateLimiter.tryAcquire(
                    "ip", clientIp, properties.rateLimit().distributedIp());
            if (!decision.allowed()) {
                reject(response, decision, "Distributed client rate exceeded");
                return;
            }
        } catch (Exception exception) {
            // Perimeter throttling fails open; the business limiter and reservation script
            // still fail closed because both require Redis.
            log.warn("IP rate limiter unavailable; allowing request to reach business limits", exception);
        }
        filterChain.doFilter(request, response);
    }

    private void reject(HttpServletResponse response, Decision decision, String detail) throws IOException {
        long retrySeconds = Math.max(1, TimeUnit.MILLISECONDS.toSeconds(decision.retryAfterMillis() + 999));
        response.setStatus(429);
        response.setHeader("Retry-After", Long.toString(retrySeconds));
        response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
        objectMapper.writeValue(response.getOutputStream(), Map.of(
                "title", "Too Many Requests",
                "status", 429,
                "detail", detail));
    }
}
