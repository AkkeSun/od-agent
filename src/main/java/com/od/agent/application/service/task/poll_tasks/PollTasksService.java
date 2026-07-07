package com.od.agent.application.service.task.poll_tasks;

import com.od.agent.application.port.in.task.PollTasksUseCase;
import com.od.agent.application.port.out.TaskStoragePort;
import com.od.agent.domain.model.Task;
import com.od.agent.domain.model.TaskStatus;
import com.od.agent.domain.service.TaskExecutor;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

@Slf4j
@Service
class PollTasksService implements PollTasksUseCase {

    private final TaskStoragePort taskStoragePort;
    private final TaskExecutor taskExecutor;
    private final int pollingLimit;
    private final int threadPoolSize;

    PollTasksService(
        TaskStoragePort taskStoragePort,
        TaskExecutor taskExecutor,
        @Value("${agent.polling.limit:100}") int pollingLimit,
        @Value("${agent.polling.thread-pool-size:5}") int threadPoolSize
    ) {
        this.taskStoragePort = taskStoragePort;
        this.taskExecutor = taskExecutor;
        this.pollingLimit = pollingLimit;
        this.threadPoolSize = threadPoolSize;
    }

    @Override
    public PollTasksResponse execute() {
        // ========== 처리할 큐 마킹 : STATUS = PENDING ==========
        int markedCount = taskStoragePort.markWaitingAsPending(pollingLimit);
        if (markedCount == 0) {
            log.info("대기중인 task 가 없어 폴링을 스킵합니다.");
            return PollTasksResponse.empty();
        }

        // ========== PENDING 상태의 큐 조회 ==========
        List<Task> pendingTasks = taskStoragePort.findPending(pollingLimit);
        if (pendingTasks.isEmpty()) {
            log.debug("마킹된 task 조회 결과가 없어 폴링을 스킵합니다.");
            return PollTasksResponse.empty();
        }

        // ========== 병렬 프로세스 처리 ==========
        log.info("task polling 시작 - {}", pendingTasks.size());
        ExecutorService executorService = Executors.newFixedThreadPool(threadPoolSize);
        List<String> resultStatuses;
        try {
            List<CompletableFuture<String>> futures = pendingTasks.stream()
                .map(task -> CompletableFuture.supplyAsync(() -> processAndComplete(task), executorService))
                .toList();

            resultStatuses = futures.stream()
                .map(CompletableFuture::join)
                .toList();

        } finally {
            executorService.shutdown();
        }

        long successCount = resultStatuses.stream().filter(TaskStatus.DONE::equals).count();
        long failedCount = resultStatuses.size() - successCount;
        int processedCount = resultStatuses.size();

        log.info("task polling 처리 완료 - processedCount={}, successCount={}, failedCount={}",
            processedCount, successCount, failedCount);

        return PollTasksResponse.builder()
            .processedCount(processedCount)
            .successCount((int) successCount)
            .failedCount((int) failedCount)
            .result(true)
            .build();
    }

    private String processAndComplete(Task task) {
        Task processedTask;
        // ========== 비즈니스 로직 실행 ==========
        try {
            String resultPayload = taskExecutor.execute(task.getRequestPayload());
            processedTask = task.complete(resultPayload);
        } catch (Exception e) {
            log.warn("task 처리 실패 - taskId={}, message={}", task.getId(), e.getMessage());
            processedTask = task.fail(e.getMessage());
        }

        // ========== 큐 삭제 및 결과 저장 ==========
        try {
            taskStoragePort.completeTask(processedTask);
            return processedTask.getStatus();
        } catch (Exception e) {
            log.error("task 완료 처리(결과 저장/요청 삭제) 중 오류가 발생했습니다 - taskId={}", task.getId(), e);
            return TaskStatus.FAILED;
        }
    }
}
