
package com.tomato.restaurant.repository;

import com.tomato.restaurant.entity.MenuItem;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Collection;
import java.util.List;

public interface MenuItemRepository extends JpaRepository<MenuItem, Long> {

    List<MenuItem> findByIdInAndRestaurant_User_IdAndAvailableTrue(
            Collection<Long> ids,
            Long restaurantUserId
    );
}
