package io.highqps.vendor.flashsale.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;

@Entity
@Table(name = "flash_sale_product")
public class FlashSaleProduct {

    @Id
    private Long id;

    @Column(nullable = false, length = 200)
    private String name;

    @Column(name = "total_stock", nullable = false)
    private int totalStock;

    @Column(name = "created_at", nullable = false)
    private Instant createdAt;

    protected FlashSaleProduct() {
    }

    public Long getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public int getTotalStock() {
        return totalStock;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
