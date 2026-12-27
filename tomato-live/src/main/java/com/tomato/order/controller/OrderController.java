
package com.tomato.order.controller;

import com.tomato.auth.entity.User;
import com.tomato.order.dto.CreateOrderRequest;
import com.tomato.order.dto.CreateOrderResponse;
import com.tomato.order.service.OrderService;
import com.tomato.order.dto.OrderPageResponse;
import com.tomato.order.entity.OrderStatus;
import org.springframework.web.bind.annotation.RequestParam;
import jakarta.validation.Valid;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.*;
import com.tomato.order.dto.OrderDetailsResponse;
import com.tomato.order.dto.OrderTrackingResponse;
import com.tomato.order.dto.UpdateOrderStatusRequest;
import com.tomato.order.entity.OrderStatus;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;

@RestController
@RequestMapping("/api/orders")
public class OrderController {

    private final OrderService orderService;

    public OrderController(OrderService orderService) {
        this.orderService = orderService;
    }

    @PostMapping
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<CreateOrderResponse> createOrder(

            @AuthenticationPrincipal User currentUser,

            @RequestHeader("Idempotency-Key")
            String idempotencyKey,

            @Valid @RequestBody
            CreateOrderRequest request) {

        CreateOrderResponse response = orderService.createOrder(
                currentUser.getId(),
                idempotencyKey,
                request
        );

        return ResponseEntity
                .status(HttpStatus.CREATED)
                .body(response);
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<OrderDetailsResponse> getOrderById(
            @PathVariable Long orderId,
            @AuthenticationPrincipal User currentUser) {

        OrderDetailsResponse response =
                orderService.getOrderById(orderId, currentUser);

        return ResponseEntity.ok(response);
    }

    @GetMapping("/{orderId}/tracking")
    @PreAuthorize("hasRole('CUSTOMER')")
    public ResponseEntity<OrderTrackingResponse> getOrderTracking(
            @PathVariable Long orderId,
            @AuthenticationPrincipal User currentUser) {

        OrderTrackingResponse response =
                orderService.getOrderTracking(orderId, currentUser);

        return ResponseEntity.ok(response);
    }

    @PostMapping("/{orderId}/status")
    public ResponseEntity<OrderDetailsResponse> updateOrderStatus(
            @PathVariable Long orderId,

            @AuthenticationPrincipal User currentUser,

            @Valid @RequestBody
            UpdateOrderStatusRequest request) {

        OrderDetailsResponse response =
                orderService.updateOrderStatus(
                        orderId,
                        currentUser,
                        request.status()
                );

        return ResponseEntity.ok(response);
    }

    @GetMapping
    public ResponseEntity<OrderPageResponse> getOrders(
            @AuthenticationPrincipal User currentUser,

            @RequestParam(defaultValue = "0")
            int page,

            @RequestParam(defaultValue = "20")
            int size,

            @RequestParam(required = false)
            OrderStatus status
    ) {

        OrderPageResponse response = orderService.getOrders(
                currentUser,
                page,
                size,
                status
        );

        return ResponseEntity.ok(response);
    }
}
