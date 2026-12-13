package com.dispatchx.payment.service;

import com.dispatchx.payment.entity.PaymentMethod;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

@Component
public class SimulatedPaymentGateway {

    public enum SimulatedOutcome {
        AUTO,
        FORCE_SUCCESS,
        FORCE_FAILURE
    }

    public record GatewayResult(boolean succeeded, String failureReason) {
    }

    public GatewayResult process(
            String paymentReference,
            BigDecimal amount,
            PaymentMethod method,
            SimulatedOutcome simulatedOutcome,
            String paymentToken
    ) {
        SimulatedOutcome effectiveOutcome = simulatedOutcome != null ? simulatedOutcome : SimulatedOutcome.AUTO;

        if (effectiveOutcome == SimulatedOutcome.FORCE_FAILURE) {
            return new GatewayResult(false, "Simulated payment gateway declined the transaction (" + method + ")");
        }
        if (effectiveOutcome == SimulatedOutcome.AUTO
                && paymentToken != null
                && paymentToken.trim().toUpperCase().contains("FAIL")) {
            return new GatewayResult(false, "Payment rejected for deterministic test token");
        }
        return new GatewayResult(true, null);
    }
}
