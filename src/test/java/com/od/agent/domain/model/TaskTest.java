package com.od.agent.domain.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.time.LocalDateTime;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class TaskTest {

    @Nested
    @DisplayName("[complete] 작업을 완료 상태로 전이한다")
    class Describe_complete {

        @Test
        @DisplayName("[success] 결과값을 반영한 DONE 상태의 새 Task를 반환한다")
        void success1() {
            // given
            LocalDateTime regDt = LocalDateTime.now().minusMinutes(1);
            Task task = Task.builder()
                .id(1L)
                .status(TaskStatus.WAITING)
                .requestPayload("request")
                .regDt(regDt)
                .build();

            // when
            Task result = task.complete("result payload");

            // then
            assertThat(result.getId()).isEqualTo(1L);
            assertThat(result.getStatus()).isEqualTo(TaskStatus.DONE);
            assertThat(result.getResultPayload()).isEqualTo("result payload");
            assertThat(result.getRegDt()).isEqualTo(regDt);
            assertThat(result.getResDt()).isNotNull();
        }

        @Test
        @DisplayName("[success] 원본 Task 는 변경되지 않는다 (불변)")
        void success2() {
            // given
            Task task = Task.builder()
                .id(1L)
                .status(TaskStatus.WAITING)
                .requestPayload("request")
                .regDt(LocalDateTime.now())
                .build();

            // when
            task.complete("result payload");

            // then
            assertThat(task.getStatus()).isEqualTo(TaskStatus.WAITING);
            assertThat(task.getResultPayload()).isNull();
        }
    }

    @Nested
    @DisplayName("[fail] 작업을 실패 상태로 전이한다")
    class Describe_fail {

        @Test
        @DisplayName("[success] 에러 메시지를 결과로 반영한 FAILED 상태의 새 Task를 반환한다")
        void success1() {
            // given
            Task task = Task.builder()
                .id(1L)
                .status(TaskStatus.WAITING)
                .requestPayload("request")
                .regDt(LocalDateTime.now())
                .build();

            // when
            Task result = task.fail("error message");

            // then
            assertThat(result.getStatus()).isEqualTo(TaskStatus.FAILED);
            assertThat(result.getResultPayload()).isEqualTo("error message");
            assertThat(result.getResDt()).isNotNull();
        }
    }
}
