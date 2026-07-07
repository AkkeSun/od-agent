package com.od.agent.domain.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

class TaskExecutorTest {

    TaskExecutor taskExecutor = new TaskExecutor();

    @Nested
    @DisplayName("[execute] 요청 데이터에 비즈니스 로직을 실행한다")
    class Describe_execute {

        @Test
        @DisplayName("[success] 정상 요청이면 처리 결과 문자열을 반환한다")
        void success1() {
            // when
            String result = taskExecutor.execute("hello");

            // then
            assertThat(result).isEqualTo("PROCESSED: hello");
        }

        @Test
        @DisplayName("[error] requestPayload 가 빈 값이면 예외가 발생한다")
        void error1() {
            // when & then
            assertThatThrownBy(() -> taskExecutor.execute(" "))
                .isInstanceOf(IllegalArgumentException.class);
        }

        @Test
        @DisplayName("[error] requestPayload 가 null 이면 예외가 발생한다")
        void error2() {
            // when & then
            assertThatThrownBy(() -> taskExecutor.execute(null))
                .isInstanceOf(IllegalArgumentException.class);
        }
    }
}
