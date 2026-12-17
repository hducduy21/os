package com.orivo.OS.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * Enables {@code @Async} and defines the executor used for background project activity logging.
 *
 * @author Claude Code
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    /** Bean name of the executor that persists project activities. */
    public static final String ACTIVITY_EXECUTOR = "activityExecutor";

    /**
     * Small bounded pool for activity writes; on shutdown it finishes queued writes before closing.
     *
     * @return the activity executor
     */
    @Bean(name = ACTIVITY_EXECUTOR)
    public TaskExecutor activityExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(2);
        executor.setMaxPoolSize(4);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("activity-");
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(10);
        executor.initialize();
        return executor;
    }
}
