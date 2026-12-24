package com.yahyaelomari.healthpack.billing.config;

import com.yahyaelomari.healthpack.billing.repository.PriceRepository;
import jakarta.annotation.PostConstruct;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * Without this, a wrong currency would only show in the log: every visit's invoice would fail, and Kafka would bring the
 * same visit again and again.
 */
@Component
@RequiredArgsConstructor
class CurrencyCheck {

    private final PriceRepository prices;
    private final BillingProperties settings;

    /** @throws IllegalStateException so that the service doesn't start */
    @PostConstruct
    void compareWithThePriceList() {
        List<String> others = prices.findCurrenciesOtherThan(settings.currency());
        if (!others.isEmpty()) {
            throw new IllegalStateException(
                    "BILLING_CURRENCY is " + settings.currency()
                            + ", but the table \"price\" has prices in " + String.join(", ", others)
                            + ". Set BILLING_CURRENCY to the currency of the prices, or change the prices with a new migration");
        }
    }
}
