package com.tomato.messaging.repository;

import com.tomato.messaging.entity.ProcessedEvent;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ProcessedEventRepository
        extends JpaRepository<ProcessedEvent, String> {

    long countByOrderId(Long orderId);
}
