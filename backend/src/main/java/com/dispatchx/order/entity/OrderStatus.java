package com.dispatchx.order.entity;

import java.util.EnumSet;
import java.util.Set;

public enum OrderStatus {
    CREATED {
        @Override
        public Set<OrderStatus> allowedTransitions() {
            return EnumSet.of(INVENTORY_RESERVED, CANCELLED);
        }
    },
    INVENTORY_RESERVED {
        @Override
        public Set<OrderStatus> allowedTransitions() {
            return EnumSet.of(PAYMENT_CONFIRMED, PAYMENT_FAILED, CANCELLED);
        }
    },
    PAYMENT_CONFIRMED {
        @Override
        public Set<OrderStatus> allowedTransitions() {
            return EnumSet.of(PREPARING, CANCELLED);
        }
    },
    PREPARING {
        @Override
        public Set<OrderStatus> allowedTransitions() {
            return EnumSet.of(READY_FOR_PICKUP, CANCELLED);
        }
    },
    READY_FOR_PICKUP {
        @Override
        public Set<OrderStatus> allowedTransitions() {
            return EnumSet.of(OUT_FOR_DELIVERY, CANCELLED);
        }
    },
    OUT_FOR_DELIVERY {
        @Override
        public Set<OrderStatus> allowedTransitions() {
            return EnumSet.of(DELIVERED, DELIVERY_FAILED);
        }
    },
    DELIVERED {
        @Override
        public Set<OrderStatus> allowedTransitions() {
            return EnumSet.noneOf(OrderStatus.class);
        }
    },
    CANCELLED {
        @Override
        public Set<OrderStatus> allowedTransitions() {
            return EnumSet.noneOf(OrderStatus.class);
        }
    },
    PAYMENT_FAILED {
        @Override
        public Set<OrderStatus> allowedTransitions() {
            return EnumSet.noneOf(OrderStatus.class);
        }
    },
    DELIVERY_FAILED {
        @Override
        public Set<OrderStatus> allowedTransitions() {
            return EnumSet.noneOf(OrderStatus.class);
        }
    };

    public abstract Set<OrderStatus> allowedTransitions();

    public boolean canTransitionTo(OrderStatus target) {
        return target != null && allowedTransitions().contains(target);
    }

    public boolean isTerminal() {
        return allowedTransitions().isEmpty();
    }
}
