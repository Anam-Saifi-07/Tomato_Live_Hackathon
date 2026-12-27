
package com.tomato.order.service;

import com.tomato.messaging.service.OutboxService;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import com.tomato.comman.exception.IdempotencyConflictException;
import com.tomato.comman.exception.ResourceNotFoundException;
import com.tomato.customer.entity.Customer;
import com.tomato.customer.repository.CustomerRepository;
import com.tomato.dispatch.entity.AssignmentStatus;
import com.tomato.dispatch.entity.DeliveryAssignment;
import com.tomato.dispatch.repository.DeliveryAssignmentRepository;
import com.tomato.messaging.event.OrderEventFactory;
import com.tomato.messaging.publisher.OrderEventPublisher;
import com.tomato.order.dto.*;
import com.tomato.order.entity.*;
import com.tomato.order.repository.CustomerOrderRepository;
import com.tomato.restaurant.entity.MenuItem;
import com.tomato.restaurant.entity.Restaurant;
import com.tomato.restaurant.repository.MenuItemRepository;
import com.tomato.restaurant.repository.RestaurantRepository;

import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.function.Function;
import java.util.stream.Collectors;

import com.tomato.auth.entity.Role;
import com.tomato.auth.entity.User;
import com.tomato.comman.exception.ForbiddenOperationException;
import org.springframework.transaction.annotation.Transactional;
import com.tomato.order.entity.CustomerOrder;
import com.tomato.order.entity.OrderStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

@Service
public class OrderService {

    private static final String RIDER_GEO_KEY = "riders:locations";

//    private final OrderEventPublisher orderEventPublisher;
//    private final OrderEventFactory orderEventFactory;
private final OutboxService outboxService;
    private final CustomerRepository customerRepository;
    private final RestaurantRepository restaurantRepository;
    private final MenuItemRepository menuItemRepository;
    private final CustomerOrderRepository orderRepository;
    private final DeliveryAssignmentRepository assignmentRepository;
    private final StringRedisTemplate redisTemplate;

    public OrderService(
            CustomerRepository customerRepository,
            RestaurantRepository restaurantRepository,
            MenuItemRepository menuItemRepository,
            CustomerOrderRepository orderRepository,
            OrderEventPublisher orderEventPublisher,
            OrderEventFactory orderEventFactory,
            OutboxService outboxService,
            DeliveryAssignmentRepository assignmentRepository,
            StringRedisTemplate redisTemplate) {
        this.outboxService=outboxService;

        this.customerRepository = customerRepository;
        this.restaurantRepository = restaurantRepository;
        this.menuItemRepository = menuItemRepository;
        this.orderRepository = orderRepository;
        this.assignmentRepository = assignmentRepository;
        this.redisTemplate = redisTemplate;
//        this.orderEventPublisher=orderEventPublisher;
//        this.orderEventFactory=orderEventFactory;
    }

    @Transactional
    public CreateOrderResponse createOrder(
            Long customerUserId,
            String idempotencyKey,
            CreateOrderRequest request) {

        if (idempotencyKey == null
                || idempotencyKey.isBlank()
                || idempotencyKey.length() > 100) {
            throw new IllegalArgumentException(
                    "A valid Idempotency-Key header is required"
            );
        }

        // 1. Lock this customer's row to serialize concurrent
        // order creation requests for this customer.
        Customer customer = customerRepository
                .findByUserIdForUpdate(customerUserId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Customer profile not found"
                ));

        // 2. Calculate a fingerprint of the submitted request.
        String requestHash = calculateRequestHash(request);

        // 3. Check whether this key was already used.
        Optional<CustomerOrder> existingOrder =
                orderRepository
                        .findByCustomer_User_IdAndIdempotencyKey(
                                customerUserId,
                                idempotencyKey
                        );

        if (existingOrder.isPresent()) {

            CustomerOrder existing = existingOrder.get();

            if (!existing.getRequestHash().equals(requestHash)) {
                throw new IdempotencyConflictException(
                        "This Idempotency-Key was already used "
                                + "with a different request"
                );
            }

            return toResponse(existing);
        }

        // 4. Verify restaurant.
        Restaurant restaurant = restaurantRepository
                .findByUserId(request.restaurantUserId())
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Restaurant not found"
                ));

        if (!restaurant.isActive()) {
            throw new IllegalArgumentException(
                    "Restaurant is not active"
            );
        }

        // 5. Reject duplicate menu item IDs in one request.
        Set<Long> requestedIds = request.items().stream()
                .map(CreateOrderItemRequest::menuItemId)
                .collect(Collectors.toSet());

        if (requestedIds.size() != request.items().size()) {
            throw new IllegalArgumentException(
                    "Duplicate menu item IDs are not allowed"
            );
        }

        // 6. Load available items belonging to this restaurant.
        List<MenuItem> menuItems =
                menuItemRepository
                        .findByIdInAndRestaurant_User_IdAndAvailableTrue(
                                requestedIds,
                                restaurant.getUser().getId()
                        );

        if (menuItems.size() != requestedIds.size()) {
            throw new IllegalArgumentException(
                    "One or more menu items are unavailable "
                            + "or do not belong to this restaurant"
            );
        }

        Map<Long, MenuItem> menuItemMap = menuItems.stream()
                .collect(Collectors.toMap(
                        MenuItem::getId,
                        Function.identity()
                ));

        // 7. Create order.
        CustomerOrder order = new CustomerOrder();

        order.setCustomer(customer);
        order.setRestaurant(restaurant);
        order.setDeliveryAddress(request.deliveryAddress().trim());
        order.setOrderStatus(OrderStatus.PLACED);
        order.setPaymentStatus(PaymentStatus.PENDING);
        order.setIdempotencyKey(idempotencyKey);
        order.setRequestHash(requestHash);

        BigDecimal total = BigDecimal.ZERO;

        // 8. Calculate each item price from database values.
        for (CreateOrderItemRequest itemRequest : request.items()) {

            MenuItem menuItem =
                    menuItemMap.get(itemRequest.menuItemId());

            BigDecimal unitPrice = menuItem.getPrice();

            BigDecimal lineTotal = unitPrice.multiply(
                    BigDecimal.valueOf(itemRequest.quantity())
            ).setScale(2, RoundingMode.UNNECESSARY);

            OrderItem orderItem = new OrderItem();

            orderItem.setItemName(menuItem.getName());
            orderItem.setQuantity(itemRequest.quantity());
            orderItem.setUnitPrice(unitPrice);
            orderItem.setLineTotal(lineTotal);

            order.addItem(orderItem);

            total = total.add(lineTotal);
        }

        // 9. Save the server-calculated total.
        order.setTotalAmount(total.setScale(2, RoundingMode.UNNECESSARY));

        CustomerOrder savedOrder = orderRepository.save(order);

        return toResponse(savedOrder);
    }

    private String calculateRequestHash(CreateOrderRequest request) {

        String items = request.items().stream()
                .sorted(Comparator.comparing(
                        CreateOrderItemRequest::menuItemId
                ))
                .map(item ->
                        item.menuItemId() + ":" + item.quantity()
                )
                .collect(Collectors.joining(","));

        String canonicalRequest =
                request.restaurantUserId()
                        + "|"
                        + request.deliveryAddress().trim()
                        + "|"
                        + items;

        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");

            byte[] hash = digest.digest(
                    canonicalRequest.getBytes(StandardCharsets.UTF_8)
            );

            return HexFormat.of().formatHex(hash);

        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException(
                    "SHA-256 algorithm is unavailable",
                    exception
            );
        }
    }

    private CreateOrderResponse toResponse(CustomerOrder order) {

        List<OrderItemResponse> items = order.getItems().stream()
                .map(item -> new OrderItemResponse(
                        item.getItemName(),
                        item.getQuantity(),
                        item.getUnitPrice(),
                        item.getLineTotal()
                ))
                .toList();
        return new CreateOrderResponse(
                order.getId(),
                order.getOrderStatus(),
                order.getPaymentStatus(),
                order.getTotalAmount(),
                order.getDeliveryAddress(),
                items,
                order.getCreatedAt()
        );
    }

    @Transactional(readOnly = true)
    public OrderDetailsResponse getOrderById(
            Long orderId,
            User currentUser) {

        CustomerOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Order not found"
                ));

        validateOrderAccess(order, currentUser);

        return toDetailsResponse(order);
    }

    @Transactional(readOnly = true)
    public OrderTrackingResponse getOrderTracking(
            Long orderId,
            User currentUser) {

        CustomerOrder order = orderRepository.findById(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Order not found"
                ));

        validateOrderAccess(order, currentUser);

        DeliveryAssignment assignment = assignmentRepository
                .findByOrderId(orderId)
                .orElseThrow(() -> new ResourceNotFoundException(
                        "Rider is not assigned to this order yet"
                ));

        if (assignment.getStatus() != AssignmentStatus.ACTIVE) {
            throw new ResourceNotFoundException(
                    "Rider is not assigned to this order anymore"
            );
        }

        Long riderId = assignment.getRider().getId();

        BigDecimal latitude;
        BigDecimal longitude;

        // Prefer the live Redis GEO position, fall back to the
        // last persisted rider coordinates.
        List<Point> positions = redisTemplate.opsForGeo()
                .position(RIDER_GEO_KEY, riderId.toString());

        Point live = (positions == null || positions.isEmpty())
                ? null
                : positions.get(0);

        if (live != null) {
            latitude = BigDecimal.valueOf(live.getY());
            longitude = BigDecimal.valueOf(live.getX());
        } else {
            latitude = assignment.getRider().getLastLatitude();
            longitude = assignment.getRider().getLastLongitude();
        }

        if (latitude == null || longitude == null) {
            throw new ResourceNotFoundException(
                    "Rider location is not available yet"
            );
        }

        return new OrderTrackingResponse(
                order.getId(),
                riderId,
                latitude,
                longitude,
                assignment.getRider().getLastLocationUpdate()
        );
    }

    private void validateOrderAccess(
            CustomerOrder order,
            User currentUser) {

        Role role = currentUser.getRole();

        if (role == Role.ADMIN) {
            return;
        }

        if (role == Role.CUSTOMER) {

            Long orderCustomerId =
                    order.getCustomer().getUser().getId();

            if (!orderCustomerId.equals(currentUser.getId())) {
                throw new ForbiddenOperationException(
                        "You cannot access this order"
                );
            }

            return;
        }

        if (role == Role.RESTAURANT) {

            Long orderRestaurantId =
                    order.getRestaurant().getUser().getId();

            if (!orderRestaurantId.equals(currentUser.getId())) {
                throw new ForbiddenOperationException(
                        "You cannot access this order"
                );
            }

            return;
        }

        throw new ForbiddenOperationException(
                "You cannot access this order"
        );
    }

    private OrderDetailsResponse toDetailsResponse(
            CustomerOrder order) {

        List<OrderItemResponse> items = order.getItems().stream()
                .map(item -> new OrderItemResponse(
                        item.getItemName(),
                        item.getQuantity(),
                        item.getUnitPrice(),
                        item.getLineTotal()
                ))
                .toList();

        return new OrderDetailsResponse(
                order.getId(),
                order.getCustomer().getUser().getId(),
                order.getRestaurant().getUser().getId(),
                order.getOrderStatus(),
                order.getPaymentStatus(),
                order.getTotalAmount(),
                order.getDeliveryAddress(),
                items,
                order.getCreatedAt(),
                order.getUpdatedAt()
        );
    }

    @Transactional
    public OrderDetailsResponse updateOrderStatus(
            Long orderId,
            User currentUser,
            OrderStatus requestedStatus) {

        CustomerOrder order = orderRepository.findByIdForUpdate(orderId)
                .orElseThrow(() ->
                        new ResourceNotFoundException("Order not found")
                );

        validateOrderAccess(order, currentUser);

        OrderStatus currentStatus = order.getOrderStatus();

        if (currentStatus == requestedStatus) {
            throw new IllegalArgumentException(
                    "Order already has this status"
            );
        }

        Role role = currentUser.getRole();

        // Customer can cancel only an order that is still PLACED.
        if (requestedStatus == OrderStatus.CANCELLED) {

            if (role == Role.CUSTOMER
                    && currentStatus == OrderStatus.PLACED) {

                order.setOrderStatus(OrderStatus.CANCELLED);

            } else if (role == Role.RESTAURANT
                    && (currentStatus == OrderStatus.PLACED
                    || currentStatus == OrderStatus.ACCEPTED)) {

                order.setOrderStatus(OrderStatus.CANCELLED);

            } else {
                throw new ForbiddenOperationException(
                        "You are not allowed to cancel this order"
                );
            }

            return toDetailsResponse(order);
        }

        // Only restaurant can accept or mark food ready.
        if (role != Role.RESTAURANT) {
            throw new ForbiddenOperationException(
                    "Only the restaurant can update this order status"
            );
        }

        if (requestedStatus == OrderStatus.ACCEPTED) {

            if (currentStatus != OrderStatus.PLACED) {
                throw new IllegalArgumentException(
                        "Only PLACED orders can be ACCEPTED"
                );
            }

            if (order.getPaymentStatus() != PaymentStatus.SUCCEEDED) {
                throw new IllegalArgumentException(
                        "Order cannot be accepted before successful payment"
                );
            }

            order.setOrderStatus(OrderStatus.ACCEPTED);


        } else if (requestedStatus == OrderStatus.READY) {

            if (currentStatus != OrderStatus.ACCEPTED) {
                throw new IllegalArgumentException(
                        "Only ACCEPTED orders can be marked READY"
                );
            }

            order.setOrderStatus(OrderStatus.READY);

            // Publish the event only after the database transaction commits.
            outboxService.saveOrderReadyEvent(order.getId());

        } else {
            throw new IllegalArgumentException(
                    "Invalid order status transition"
            );
        }

        return toDetailsResponse(order);
    }


    //
    @Transactional(readOnly = true)
    public OrderPageResponse getOrders(
            User currentUser,
            int page,
            int size,
            OrderStatus status
    ) {

        if (page < 0) {
            throw new IllegalArgumentException("Page cannot be negative");
        }

        if (size < 1 || size > 100) {
            throw new IllegalArgumentException(
                    "Page size must be between 1 and 100"
            );
        }

        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Direction.DESC, "createdAt")
        );

        Page<CustomerOrder> orderPage;

        switch (currentUser.getRole()) {

            case CUSTOMER -> orderPage =
                    orderRepository.findCustomerOrders(
                            currentUser.getId(),
                            status,
                            pageable
                    );

            case RESTAURANT -> orderPage =
                    orderRepository.findRestaurantOrders(
                            currentUser.getId(),
                            status,
                            pageable
                    );

            case ADMIN -> orderPage =
                    orderRepository.findAllOrders(
                            status,
                            pageable
                    );

            default -> throw new ForbiddenOperationException(
                    "You cannot access order listings"
            );
        }

        List<OrderDetailsResponse> orders = orderPage.getContent()
                .stream()
                .map(this::toDetailsResponse)
                .toList();

        return new OrderPageResponse(
                orders,
                orderPage.getNumber(),
                orderPage.getSize(),
                orderPage.getTotalElements(),
                orderPage.getTotalPages(),
                orderPage.isLast()
        );
    }
}
