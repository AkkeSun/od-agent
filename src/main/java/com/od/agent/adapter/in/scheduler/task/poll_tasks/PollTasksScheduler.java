package com.od.agent.adapter.in.scheduler.task.poll_tasks;

import com.od.agent.application.port.in.task.PollTasksUseCase;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Slf4j
@Component
class PollTasksScheduler {

    private final PollTasksUseCase pollTasksUseCase;
    private final boolean pollingEnabled;

    PollTasksScheduler(
        PollTasksUseCase pollTasksUseCase,
        @Value("${agent.polling.enabled:true}") boolean pollingEnabled
    ) {
        this.pollTasksUseCase = pollTasksUseCase;
        this.pollingEnabled = pollingEnabled;
    }

    @Scheduled(fixedDelayString = "${agent.polling.interval-millis:5000}")
    void poll() {
        if (!pollingEnabled) {
            log.info("polling 이 비활성화 되어 있어 스킵합니다.");
            return;
        }

        try {
            pollTasksUseCase.execute();
        } catch (Exception e) {
            log.error("task polling 처리 중 오류가 발생했습니다.", e);
        }
    }
}
