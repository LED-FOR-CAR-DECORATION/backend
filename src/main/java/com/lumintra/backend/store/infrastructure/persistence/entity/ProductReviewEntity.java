package com.lumintra.backend.store.infrastructure.persistence.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;

/** A customer's rating and optional comment on a product they bought. One per customer and product. */
@Entity
@Table(
        name = "product_review",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_product_review_product_customer",
                columnNames = {"product_id", "customer_id"}))
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ProductReviewEntity {

    public static final int MIN_RATING = 1;
    public static final int MAX_RATING = 5;
    public static final int MAX_COMMENT_LENGTH = 1000;

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "review_id")
    private Long reviewId;

    @Column(name = "product_id", nullable = false, updatable = false)
    private Long productId;

    /** Read-only; declares the fk_product_review_product constraint. Write productId instead. */
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "product_id", insertable = false, updatable = false,
            foreignKey = @ForeignKey(name = "fk_product_review_product"))
    @Getter(AccessLevel.NONE)
    private ProductEntity product;

    /** Owned by the iam module, so no foreign key. */
    @Column(name = "customer_id", nullable = false, updatable = false)
    private Long customerId;

    @Column(name = "rating", nullable = false)
    private int rating;

    @Column(name = "comment", length = MAX_COMMENT_LENGTH)
    private String comment;

    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    public static ProductReviewEntity create(Long productId, Long customerId, int rating, String comment) {
        ProductReviewEntity review = new ProductReviewEntity();
        review.productId = productId;
        review.customerId = customerId;
        review.edit(rating, comment);
        return review;
    }

    public void edit(int rating, String comment) {
        this.rating = rating;
        this.comment = comment == null || comment.isBlank() ? null : comment.strip();
    }
}
