package io.highqps.vendor.flashsale.web;

import io.highqps.vendor.flashsale.service.FlashSaleService;
import io.highqps.vendor.flashsale.service.FlashSaleService.PurchaseAccepted;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import java.net.URI;
import java.util.UUID;
import org.springframework.http.ResponseEntity;
import org.springframework.validation.annotation.Validated;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@Validated
@RestController
@RequestMapping("/api/v1/products")
public class FlashSaleController {

    private final FlashSaleService flashSaleService;

    public FlashSaleController(FlashSaleService flashSaleService) {
        this.flashSaleService = flashSaleService;
    }

    @PostMapping("/{productId}/purchase")
    public ResponseEntity<PurchaseAccepted> purchase(
            @PathVariable long productId,
            @RequestHeader("X-User-Id") @Size(min = 1, max = 100) String userId,
            @RequestHeader(value = "Idempotency-Key", required = false)
                    @Pattern(regexp = "[A-Za-z0-9._:-]{8,80}") String idempotencyKey) {
        String requestId = idempotencyKey == null ? UUID.randomUUID().toString() : idempotencyKey;
        PurchaseAccepted accepted = flashSaleService.purchase(productId, userId, requestId);
        return ResponseEntity.accepted()
                .location(URI.create("/api/v1/orders/by-request/" + requestId))
                .body(accepted);
    }
}
