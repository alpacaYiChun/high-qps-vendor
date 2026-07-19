package io.highqps.vendor.flashsale.web;

import io.highqps.vendor.flashsale.service.DuplicatePurchaseException;
import io.highqps.vendor.flashsale.service.InventoryUnavailableException;
import io.highqps.vendor.flashsale.service.OrderExpiredException;
import io.highqps.vendor.flashsale.service.RateLimitExceededException;
import io.highqps.vendor.flashsale.service.ReservationPublicationException;
import io.highqps.vendor.flashsale.service.SoldOutException;
import jakarta.validation.ConstraintViolationException;
import java.net.URI;
import java.util.NoSuchElementException;
import java.util.concurrent.TimeUnit;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
public class ApiExceptionHandler {

    @ExceptionHandler(RateLimitExceededException.class)
    ResponseEntity<ProblemDetail> rateLimited(RateLimitExceededException exception) {
        ProblemDetail detail = problem(HttpStatus.TOO_MANY_REQUESTS, exception.getMessage(), "rate-limit");
        long seconds = Math.max(1, TimeUnit.MILLISECONDS.toSeconds(exception.getRetryAfterMillis() + 999));
        return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS)
                .header(HttpHeaders.RETRY_AFTER, Long.toString(seconds))
                .body(detail);
    }

    @ExceptionHandler(SoldOutException.class)
    ProblemDetail soldOut(SoldOutException exception) {
        return problem(HttpStatus.CONFLICT, exception.getMessage(), "sold-out");
    }

    @ExceptionHandler(DuplicatePurchaseException.class)
    ProblemDetail duplicate(DuplicatePurchaseException exception) {
        return problem(HttpStatus.CONFLICT, exception.getMessage(), "duplicate-purchase");
    }

    @ExceptionHandler(OrderExpiredException.class)
    ProblemDetail expired(OrderExpiredException exception) {
        return problem(HttpStatus.CONFLICT, exception.getMessage(), "order-expired");
    }

    @ExceptionHandler(InventoryUnavailableException.class)
    ProblemDetail unavailable(InventoryUnavailableException exception) {
        return problem(HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage(), "inventory-unavailable");
    }

    @ExceptionHandler(ReservationPublicationException.class)
    ProblemDetail publicationUnavailable(ReservationPublicationException exception) {
        ProblemDetail detail = problem(
                HttpStatus.SERVICE_UNAVAILABLE, exception.getMessage(), "reservation-publication-unavailable");
        detail.setProperty("retryable", true);
        detail.setProperty("outcome", "reservation-may-have-succeeded");
        return detail;
    }

    @ExceptionHandler(NoSuchElementException.class)
    ProblemDetail notFound(NoSuchElementException exception) {
        return problem(HttpStatus.NOT_FOUND, exception.getMessage(), "not-found");
    }

    @ExceptionHandler({ConstraintViolationException.class, MethodArgumentNotValidException.class})
    ProblemDetail invalidRequest(Exception exception) {
        return problem(HttpStatus.BAD_REQUEST, "Request validation failed", "invalid-request");
    }

    private ProblemDetail problem(HttpStatus status, String message, String code) {
        ProblemDetail detail = ProblemDetail.forStatusAndDetail(status, message);
        detail.setType(URI.create("urn:high-qps-vendor:problem:" + code));
        detail.setTitle(status.getReasonPhrase());
        detail.setProperty("code", code);
        return detail;
    }
}
