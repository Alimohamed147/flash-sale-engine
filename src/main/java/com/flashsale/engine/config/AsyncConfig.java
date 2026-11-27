package com.flashsale.engine.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

/**
 * Async thread-pool configuration for the order fulfilment worker.
 *
 * <h3>Sizing rationale</h3>
 * <ul>
 *   <li><strong>Core pool (20)</strong> — threads kept alive permanently; handles
 *       sustained load without spin-up latency.</li>
 *   <li><strong>Max pool (100)</strong> — burst capacity for traffic spikes.</li>
 *   <li><strong>Queue capacity (5000)</strong> — absorbs order bursts between pool
 *       scaling events; prevents task rejection during 100x traffic spikes.</li>
 *   <li><strong>keepAlive (60 s)</strong> — excess threads above core are released
 *       after the sale rush subsides.</li>
 * </ul>
 *
 * <p>The pool is named {@code "orderProcessingPool"} and referenced by
 * {@code @Async("orderProcessingPool")} in
 * {@link com.flashsale.engine.worker.OrderFulfillmentWorker}.
 */
@Configuration
@EnableScheduling
public class AsyncConfig {

    @Bean(name = "orderProcessingPool")
    public Executor orderProcessingPool() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(20);
        executor.setMaxPoolSize(100);
        executor.setQueueCapacity(5_000);
        executor.setKeepAliveSeconds(60);
        executor.setThreadNamePrefix("order-worker-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        executor.initialize();
        return executor;
    }
}
