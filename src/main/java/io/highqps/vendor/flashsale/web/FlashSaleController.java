package io.highqps.vendor.flashsale.web;

import io.highqps.vendor.flashsale.service.FlashSaleService;
import io.highqps.vendor.flashsale.service.FlashSaleService.PurchaseAccepted;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.net.URI;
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
            @PathVariable @Positive long productId,
            @RequestHeader("X-User-Id") @Size(min = 1, max = 100) String userId,
            @RequestHeader("Idempotency-Key")
                    @Pattern(regexp = "[A-Za-z0-9._:-]{8,80}") String idempotencyKey) {
        PurchaseAccepted accepted = flashSaleService.purchase(productId, userId, idempotencyKey);
        return ResponseEntity.accepted()
                .location(URI.create("/api/v1/orders/by-request/" + idempotencyKey))
                .body(accepted);
    }
}
