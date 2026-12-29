package com.couzydrezz.payment.controller;

import com.couzydrezz.payment.gateway.PaymentGatewayConfig;
import org.springframework.context.annotation.Condition;
import org.springframework.context.annotation.ConditionContext;
import org.springframework.core.type.AnnotatedTypeMetadata;

/**
 * Registers the local simulator only when the configured payment provider
 * resolves to the fake adapter. A real provider must not expose the simulate
 * route at all.
 */
public class FakeGatewayEnabledCondition implements Condition {

    @Override
    public boolean matches(ConditionContext context, AnnotatedTypeMetadata metadata) {
        String provider = context.getEnvironment()
                .getProperty("app.payments.provider", PaymentGatewayConfig.FAKE_PROVIDER);
        String merchantId = context.getEnvironment().getProperty("app.payments.payhere-merchant-id", "");
        String merchantSecret = context.getEnvironment().getProperty("app.payments.payhere-merchant-secret", "");
        return PaymentGatewayConfig.usesFakeAdapter(provider, merchantId, merchantSecret);
    }
}
