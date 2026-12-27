
package com.tomato.rider.entity;

import com.tomato.auth.entity.User;
import jakarta.persistence.*;
import lombok.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Entity
@Table(name = "riders")
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Rider {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id", nullable = false, unique = true)
    private User user;

    @Builder.Default
    @Column(nullable = false)
    private Integer capacity = 2;

    @Builder.Default
    @Column(name = "active_count", nullable = false)
    private Integer activeCount = 0;

    @Builder.Default
    @Column(name = "is_online", nullable = false)
    private boolean online = false;

    @Column(name = "created_at", nullable = false, updatable = false)
    private LocalDateTime createdAt;

    @Column(precision = 10, scale = 7)
    private BigDecimal lastLatitude;

    @Column(precision = 10, scale = 7)
    private BigDecimal lastLongitude;

    private LocalDateTime lastLocationUpdate;

    private LocalDateTime lastHeartbeat;

    @Builder.Default
    @Column(name = "is_available", nullable = false)
    private boolean available = false;

    @Builder.Default
    @Column(name = "is_accepting_orders", nullable = false)
    private boolean acceptingOrders = true;

    @PrePersist
    protected void onCreate() {
        createdAt = LocalDateTime.now();
    }
}
