package com.od.agent.adapter.in.scheduler.task.poll_tasks;

import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.od.agent.application.port.in.task.PollTasksUseCase;
import com.od.agent.application.service.task.poll_tasks.PollTasksResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
class PollTasksSchedulerTest {

    @Mock
    PollTasksUseCase pollTasksUseCase;

    @Nested
    @DisplayName("[poll] 스케줄러 트리거에 따라 폴링 유스케이스를 실행한다")
    class Describe_poll {

        @Test
        @DisplayName("[success] polling.enabled 가 true 이면 유스케이스를 실행한다")
        void success1() {
            // given
            PollTasksScheduler scheduler = new PollTasksScheduler(pollTasksUseCase, true);
            given(pollTasksUseCase.execute()).willReturn(
                PollTasksResponse.builder().processedCount(0).successCount(0).failedCount(0).result(true).build());

            // when
            scheduler.poll();

            // then
            verify(pollTasksUseCase, times(1)).execute();
        }

        @Test
        @DisplayName("[success] polling.enabled 가 false 이면 유스케이스를 실행하지 않는다")
        void success2() {
            // given
            PollTasksScheduler scheduler = new PollTasksScheduler(pollTasksUseCase, false);

            // when
            scheduler.poll();

            // then
            verify(pollTasksUseCase, never()).execute();
        }

        @Test
        @DisplayName("[error] 유스케이스 실행 중 예외가 발생해도 스케줄러는 예외를 전파하지 않는다")
        void error1() {
            // given
            PollTasksScheduler scheduler = new PollTasksScheduler(pollTasksUseCase, true);
            given(pollTasksUseCase.execute()).willThrow(new RuntimeException("DB 순단"));

            // when & then (예외가 전파되지 않아야 한다)
            scheduler.poll();
            verify(pollTasksUseCase, times(1)).execute();
        }
    }
}
