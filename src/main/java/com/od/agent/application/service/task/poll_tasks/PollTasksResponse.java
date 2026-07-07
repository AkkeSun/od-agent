package com.od.agent.application.service.task.poll_tasks;

import lombok.Builder;

@Builder
public record PollTasksResponse(
    int processedCount,
    int successCount,
    int failedCount,
    boolean result
) {

    public static PollTasksResponse empty(){
        return PollTasksResponse.builder()
            .processedCount(0)
            .successCount(0)
            .failedCount(0)
            .result(true)
            .build();
    }
}
