package com.tomato.order;

import com.tomato.auth.entity.Role;
import com.tomato.auth.entity.User;
import com.tomato.auth.repository.UserRepository;
import com.tomato.comman.exception.ForbiddenOperationException;
import com.tomato.comman.exception.ResourceNotFoundException;
import com.tomato.customer.entity.Customer;
import com.tomato.customer.repository.CustomerRepository;
import com.tomato.dispatch.entity.AssignmentStatus;
import com.tomato.dispatch.entity.DeliveryAssignment;
import com.tomato.dispatch.repository.DeliveryAssignmentRepository;
import com.tomato.order.dto.OrderTrackingResponse;
import com.tomato.order.entity.CustomerOrder;
import com.tomato.order.entity.OrderStatus;
import com.tomato.order.entity.PaymentStatus;
import com.tomato.order.repository.CustomerOrderRepository;
import com.tomato.order.service.OrderService;
import com.tomato.restaurant.entity.Restaurant;
import com.tomato.restaurant.repository.RestaurantRepository;
import com.tomato.rider.entity.Rider;
import com.tomato.rider.repository.RiderRepository;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.geo.Point;
import org.springframework.data.redis.core.GeoOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import org.mockito.Mockito;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.when;

/**
 * Integration tests for the customer live-tracking endpoint against
 * the REAL local MySQL: the service must return the rider's live GEO
 * position, fall back to the persisted rider coordinates, and refuse
 * access to unassigned / foreign orders.
 *
 * <p>The Redis template is mocked ({@link MockitoBean}) because no
 * local Redis runs in this environment; each test stubs the GEO
 * lookup it needs.</p>
 *
 * <p>The background outbox scheduler is disabled for all test
 * classes ({@code outbox.publisher.enabled=false}). Every test seeds
 * its own rows and removes them afterwards.</p>
 */
@SpringBootTest(properties = "outbox.publisher.enabled=false")
class OrderTrackingIntegrationTest {

    private static final String RIDER_GEO_KEY = "riders:locations";

    @Autowired
    private OrderService orderService;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private CustomerRepository customerRepository;

    @Autowired
    private RestaurantRepository restaurantRepository;

    @Autowired
    private CustomerOrderRepository orderRepository;

    @Autowired
    private RiderRepository riderRepository;

    @Autowired
    private DeliveryAssignmentRepository assignmentRepository;

    @MockitoBean
    private StringRedisTemplate redisTemplate;

    private GeoOperations<String, String> geoOperations;

    private final List<Long> createdUserIds = new ArrayList<>();
    private final List<Long> createdCustomerIds = new ArrayList<>();
    private final List<Long> createdRestaurantIds = new ArrayList<>();
    private final List<Long> createdOrderIds = new ArrayList<>();
    private final List<Long> createdRiderIds = new ArrayList<>();
    private final List<Long> createdAssignmentIds = new ArrayList<>();

    @BeforeEach
    void stubRedis() {
        geoOperations = Mockito.mock(GeoOperations.class);
        when(redisTemplate.opsForGeo()).thenReturn(geoOperations);
    }

    @AfterEach
    void cleanUp() {
        for (Long id : createdAssignmentIds) {
            assignmentRepository.deleteById(id);
        }
        createdAssignmentIds.clear();

        for (Long id : createdOrderIds) {
            orderRepository.deleteById(id);
        }
        createdOrderIds.clear();

        for (Long id : createdRiderIds) {
            riderRepository.deleteById(id);
        }
        createdRiderIds.clear();

        for (Long id : createdRestaurantIds) {
            restaurantRepository.deleteById(id);
        }
        createdRestaurantIds.clear();

        for (Long id : createdCustomerIds) {
            customerRepository.deleteById(id);
        }
        createdCustomerIds.clear();

        for (Long id : createdUserIds) {
            userRepository.deleteById(id);
        }
        createdUserIds.clear();
    }

    // ------------------------------------------------------------------
    // Happy path: live Redis GEO position is returned
    // ------------------------------------------------------------------
    @Test
    void tracking_returnsLiveRedisGeoPosition() {

        Fixture f = seedFixture();

        when(geoOperations.position(
                RIDER_GEO_KEY, f.rider.getId().toString()
        )).thenReturn(List.of(new Point(77.2090, 28.6139)));

        OrderTrackingResponse response = orderService.getOrderTracking(
                f.order.getId(), f.customerUser
        );

        assertEquals(f.order.getId(), response.orderId());
        assertEquals(f.rider.getId(), response.riderId());
        assertEquals(
                28.6139,
                response.latitude().doubleValue(),
                0.000001
        );
        assertEquals(
                77.2090,
                response.longitude().doubleValue(),
                0.000001
        );
        assertNotNull(response.lastUpdatedAt());
    }

    // ------------------------------------------------------------------
    // Fallback: no Redis entry -> persisted rider coordinates
    // ------------------------------------------------------------------
    @Test
    void tracking_fallsBackToPersistedRiderCoordinates() {

        Fixture f = seedFixture();

        f.rider.setLastLatitude(new BigDecimal("12.9716000"));
        f.rider.setLastLongitude(new BigDecimal("77.5946000"));
        riderRepository.save(f.rider);

        OrderTrackingResponse response = orderService.getOrderTracking(
                f.order.getId(), f.customerUser
        );

        assertEquals(f.rider.getId(), response.riderId());
        assertEquals(
                0,
                response.latitude().compareTo(
                        new BigDecimal("12.9716000")
                )
        );
        assertEquals(
                0,
                response.longitude().compareTo(
                        new BigDecimal("77.5946000")
                )
        );
    }

    // ------------------------------------------------------------------
    // Unassigned order -> 404
    // ------------------------------------------------------------------
    @Test
    void tracking_unassignedOrder_isNotFound() {

        Fixture f = seedFixture();

        for (Long id : createdAssignmentIds) {
            assignmentRepository.deleteById(id);
        }
        createdAssignmentIds.clear();

        assertThrows(ResourceNotFoundException.class, () ->
                orderService.getOrderTracking(
                        f.order.getId(), f.customerUser
                )
        );
    }

    // ------------------------------------------------------------------
    // Completed assignment -> 404
    // ------------------------------------------------------------------
    @Test
    void tracking_completedAssignment_isNotFound() {

        Fixture f = seedFixture();

        f.assignment.setStatus(AssignmentStatus.COMPLETED);
        assignmentRepository.save(f.assignment);

        assertThrows(ResourceNotFoundException.class, () ->
                orderService.getOrderTracking(
                        f.order.getId(), f.customerUser
                )
        );
    }

    // ------------------------------------------------------------------
    // Rider without any location -> 404
    // ------------------------------------------------------------------
    @Test
    void tracking_riderWithoutLocation_isNotFound() {

        Fixture f = seedFixture();

        assertThrows(ResourceNotFoundException.class, () ->
                orderService.getOrderTracking(
                        f.order.getId(), f.customerUser
                )
        );
    }

    // ------------------------------------------------------------------
    // A different customer must not track someone else's order
    // ------------------------------------------------------------------
    @Test
    void tracking_foreignCustomer_isForbidden() {

        Fixture f = seedFixture();

        User otherUser = saveUser(
                "Other Customer", "tracking-other@example.com",
                Role.CUSTOMER
        );
        Customer other = customerRepository.save(
                Customer.builder().user(otherUser).build()
        );
        createdCustomerIds.add(other.getId());

        assertThrows(ForbiddenOperationException.class, () ->
                orderService.getOrderTracking(
                        f.order.getId(), otherUser
                )
        );
    }

    // ------------------------------------------------------------------
    // Helpers
    // ------------------------------------------------------------------

    private record Fixture(
            User customerUser,
            CustomerOrder order,
            Rider rider,
            DeliveryAssignment assignment
    ) {
    }

    private Fixture seedFixture() {

        User customerUser = saveUser(
                "Tracking Customer", "tracking-customer@example.com",
                Role.CUSTOMER
        );
        Customer customer = customerRepository.save(
                Customer.builder().user(customerUser).build()
        );
        createdCustomerIds.add(customer.getId());

        User restaurantUser = saveUser(
                "Tracking Restaurant", "tracking-restaurant@example.com",
                Role.RESTAURANT
        );
        Restaurant restaurant = restaurantRepository.save(
                Restaurant.builder()
                        .user(restaurantUser)
                        .name("Tracking Test Restaurant")
                        .address("1 Test Street")
                        .latitude(new BigDecimal("28.6139000"))
                        .longitude(new BigDecimal("77.2090000"))
                        .active(true)
                        .build()
        );
        createdRestaurantIds.add(restaurant.getId());

        CustomerOrder order = new CustomerOrder();
        order.setCustomer(customer);
        order.setRestaurant(restaurant);
        order.setOrderStatus(OrderStatus.READY);
        order.setPaymentStatus(PaymentStatus.SUCCEEDED);
        order.setTotalAmount(new BigDecimal("250.00"));
        order.setDeliveryAddress("2 Test Street");
        order.setIdempotencyKey("tracking-" + System.nanoTime());
        order.setRequestHash(
                "tracking-hash-" + System.nanoTime()
        );
        CustomerOrder savedOrder = orderRepository.save(order);
        createdOrderIds.add(savedOrder.getId());

        User riderUser = saveUser(
                "Tracking Rider", "tracking-rider@example.com",
                Role.RIDER
        );
        Rider rider = riderRepository.save(
                Rider.builder().user(riderUser).build()
        );
        rider.setLastLocationUpdate(java.time.LocalDateTime.now());
        rider = riderRepository.save(rider);
        createdRiderIds.add(rider.getId());

        DeliveryAssignment assignment = new DeliveryAssignment();
        assignment.setOrder(savedOrder);
        assignment.setRider(rider);
        DeliveryAssignment savedAssignment =
                assignmentRepository.save(assignment);
        createdAssignmentIds.add(savedAssignment.getId());

        return new Fixture(
                customerUser, savedOrder, rider, savedAssignment
        );
    }

    private User saveUser(String name, String email, Role role) {
        User user = User.builder()
                .name(name)
                .email(email.replace(
                        "@", "." + System.nanoTime() + "@"
                ))
                .passwordHash("test-password-hash")
                .role(role)
                .active(true)
                .build();
        User saved = userRepository.save(user);
        createdUserIds.add(saved.getId());
        return saved;
    }
}
