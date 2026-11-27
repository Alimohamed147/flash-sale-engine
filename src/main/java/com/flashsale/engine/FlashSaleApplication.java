package com.flashsale.engine;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.scheduling.annotation.EnableAsync;

/**
 * Entry point for the Flash Sale &amp; Reservation Engine.
 *
 * <p>Key capabilities enabled here:
 * <ul>
 *   <li>{@code @EnableCaching} – activates the Caffeine in-memory stock cache</li>
 *   <li>{@code @EnableAsync}  – enables the asynchronous order-processing worker pool</li>
 * </ul>
 */
@SpringBootApplication
@EnableCaching
@EnableAsync
public class FlashSaleApplication {

    public static void main(String[] args) {
        SpringApplication.run(FlashSaleApplication.class, args);
    }
}
