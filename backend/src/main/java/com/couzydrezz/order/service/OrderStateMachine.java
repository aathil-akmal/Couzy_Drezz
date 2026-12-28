package com.couzydrezz.order.service;

import com.couzydrezz.common.exception.ApiException;
import com.couzydrezz.order.entity.OrderEntity;
import java.util.Map;
import java.util.Set;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

/** Order lifecycle state machine (Section 6.5). Every transition records history in the caller. */
@Service
public class OrderStateMachine {

    private static final Map<String, Set<String>> ALLOWED = Map.of(
            OrderEntity.STATUS_AWAITING_PAYMENT,
            Set.of(OrderEntity.STATUS_PROCESSING, OrderEntity.STATUS_CANCELLED),
            OrderEntity.STATUS_PROCESSING,
            Set.of(OrderEntity.STATUS_SHIPPED, OrderEntity.STATUS_CANCELLED),
            OrderEntity.STATUS_SHIPPED,
            Set.of(OrderEntity.STATUS_DELIVERED),
            OrderEntity.STATUS_DELIVERED,
            Set.of(),
            OrderEntity.STATUS_CANCELLED,
            Set.of());

    public boolean canTransition(String from, String to) {
        return ALLOWED.getOrDefault(from, Set.of()).contains(to);
    }

    public void assertTransition(String from, String to) {
        if (!canTransition(from, to)) {
            throw new ApiException(
                    HttpStatus.CONFLICT,
                    "INVALID_STATE_TRANSITION",
                    "Invalid state transition",
                    "Order cannot move from " + from + " to " + to + ".");
        }
    }

    public static boolean isOpenCodStatus(String status) {
        return !OrderEntity.STATUS_DELIVERED.equals(status) && !OrderEntity.STATUS_CANCELLED.equals(status);
    }
}
