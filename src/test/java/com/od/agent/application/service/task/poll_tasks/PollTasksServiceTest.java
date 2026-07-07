package com.od.agent.application.service.task.poll_tasks;

import static org.assertj.core.api.Assertions.assertThat;

import com.od.agent.domain.model.Task;
import com.od.agent.domain.model.TaskStatus;
import com.od.agent.domain.service.TaskExecutor;
import fakeClass.FakeTaskStoragePort;
import java.time.LocalDateTime;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class PollTasksServiceTest {

    private static final int POLLING_LIMIT = 100;

    FakeTaskStoragePort fakeTaskStoragePort;

    @BeforeEach
    void setUp() {
        fakeTaskStoragePort = new FakeTaskStoragePort();
    }

    private PollTasksService newService(int threadPoolSize) {
        return new PollTasksService(
            fakeTaskStoragePort, new TaskExecutor(), POLLING_LIMIT, threadPoolSize);
    }

    @Nested
    @DisplayName("[execute] 대기중인 작업을 마킹 -> 조회 -> 처리한다")
    class Describe_execute {

        @Test
        @DisplayName("[success] WAITING 작업을 처리 후 결과 테이블에 저장하고 원본 요청은 삭제한다")
        void success1() {
            // given
            fakeTaskStoragePort.addTask(Task.builder()
                .id(1L)
                .status(TaskStatus.WAITING)
                .requestPayload("hello")
                .regDt(LocalDateTime.now())
                .build());

            // when
            PollTasksResponse response = newService(2).execute();

            // then
            assertThat(response.processedCount()).isEqualTo(1);
            assertThat(response.successCount()).isEqualTo(1);
            assertThat(response.failedCount()).isEqualTo(0);
            assertThat(response.result()).isTrue();

            assertThat(fakeTaskStoragePort.getSavedResults()).hasSize(1);
            Task savedResult = fakeTaskStoragePort.getSavedResults().get(0);
            assertThat(savedResult.getStatus()).isEqualTo(TaskStatus.DONE);
            assertThat(savedResult.getResultPayload()).isEqualTo("PROCESSED: hello");
            assertThat(savedResult.getResDt()).isNotNull();

            assertThat(fakeTaskStoragePort.getDeletedTaskIds()).containsExactly(1L);
        }

        @Test
        @DisplayName("[success] 대기중인 작업이 없으면 스레드풀을 구동하지 않고 즉시 스킵한다")
        void success2() {
            // when
            PollTasksResponse response = newService(2).execute();

            // then
            assertThat(response.processedCount()).isEqualTo(0);
            assertThat(response.successCount()).isEqualTo(0);
            assertThat(response.failedCount()).isEqualTo(0);
            assertThat(fakeTaskStoragePort.getSavedResults()).isEmpty();
            assertThat(fakeTaskStoragePort.getDeletedTaskIds()).isEmpty();
        }

        @Test
        @DisplayName("[success] WAITING 이 아닌 작업은 처리 대상에서 제외한다")
        void success3() {
            // given
            fakeTaskStoragePort.addTask(Task.builder()
                .id(1L)
                .status(TaskStatus.DONE)
                .requestPayload("already done")
                .regDt(LocalDateTime.now())
                .build());

            // when
            PollTasksResponse response = newService(2).execute();

            // then
            assertThat(response.processedCount()).isEqualTo(0);
            assertThat(fakeTaskStoragePort.getSavedResults()).isEmpty();
        }

        @Test
        @DisplayName("[error] 작업 실행 중 예외가 발생하면 해당 작업만 FAILED 로 결과를 저장하고 배치는 계속한다")
        void error1() {
            // given
            fakeTaskStoragePort.addTask(Task.builder()
                .id(1L)
                .status(TaskStatus.WAITING)
                .requestPayload(" ")
                .regDt(LocalDateTime.now())
                .build());
            fakeTaskStoragePort.addTask(Task.builder()
                .id(2L)
                .status(TaskStatus.WAITING)
                .requestPayload("normal")
                .regDt(LocalDateTime.now())
                .build());

            // when
            PollTasksResponse response = newService(2).execute();

            // then
            assertThat(response.processedCount()).isEqualTo(2);
            assertThat(response.successCount()).isEqualTo(1);
            assertThat(response.failedCount()).isEqualTo(1);

            // 병렬 처리로 완료 순서가 보장되지 않으므로 순서에 의존하지 않고 검증한다.
            assertThat(fakeTaskStoragePort.getSavedResults())
                .extracting(Task::getStatus)
                .containsExactlyInAnyOrder(TaskStatus.FAILED, TaskStatus.DONE);
            assertThat(fakeTaskStoragePort.getDeletedTaskIds())
                .containsExactlyInAnyOrder(1L, 2L);
        }

        @Test
        @DisplayName("[success] 여러 작업을 고정 크기 스레드풀로 병렬 처리한다")
        void success4() {
            // given
            int taskCount = 8;
            for (long i = 1; i <= taskCount; i++) {
                fakeTaskStoragePort.addTask(Task.builder()
                    .id(i)
                    .status(TaskStatus.WAITING)
                    .requestPayload("payload-" + i)
                    .regDt(LocalDateTime.now())
                    .build());
            }

            // when
            PollTasksResponse response = newService(4).execute();

            // then
            assertThat(response.processedCount()).isEqualTo(taskCount);
            assertThat(response.successCount()).isEqualTo(taskCount);
            assertThat(fakeTaskStoragePort.getSavedResults()).hasSize(taskCount);
            assertThat(fakeTaskStoragePort.getDeletedTaskIds()).hasSize(taskCount);

            // 스레드풀 크기(4) > 1 이므로, 작업들이 둘 이상의 서로 다른 워커 스레드에서 처리되었어야 한다.
            assertThat(fakeTaskStoragePort.getCompletedThreadNames().size()).isGreaterThan(1);
        }
    }
}
