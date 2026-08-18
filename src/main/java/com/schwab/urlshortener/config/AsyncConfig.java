package com.schwab.urlshortener.config;

import java.util.concurrent.Executor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Dedicated thread pool for click-event logging, kept separate from the servlet request-handling
 * pool so a burst of redirects can't starve other async work (or vice versa).
 *
 * <p>Bounded queue (500) is a deliberate backpressure choice: if analytics logging falls behind
 * under sustained load, we drop the oldest pending events (CallerRunsPolicy would instead block
 * the calling thread, which risks slowing redirects - the one path we most want to stay fast).
 */
@Configuration
public class AsyncConfig {

  @Bean(name = "clickEventExecutor")
  public Executor clickEventExecutor() {
    ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
    executor.setCorePoolSize(4);
    executor.setMaxPoolSize(8);
    executor.setQueueCapacity(500);
    executor.setThreadNamePrefix("click-event-");
    executor.setRejectedExecutionHandler(new java.util.concurrent.ThreadPoolExecutor.DiscardOldestPolicy());
    executor.initialize();
    return executor;
  }
}
