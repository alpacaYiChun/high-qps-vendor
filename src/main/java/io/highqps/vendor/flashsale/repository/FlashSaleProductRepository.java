package io.highqps.vendor.flashsale.repository;

import io.highqps.vendor.flashsale.domain.FlashSaleProduct;
import org.springframework.data.jpa.repository.JpaRepository;

public interface FlashSaleProductRepository extends JpaRepository<FlashSaleProduct, Long> {
}
