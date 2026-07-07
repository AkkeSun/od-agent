package com.od.agent.domain.model;

import java.time.LocalDateTime;
import lombok.Builder;
import lombok.Getter;

@Getter
@Builder
public class Task {

    private final Long id;
    private final String status;
    private final String requestPayload;
    private final String resultPayload;
    private final LocalDateTime regDt;
    private final LocalDateTime resDt;

    public Task complete(String resultPayload) {
        return Task.builder()
            .id(id)
            .status(TaskStatus.DONE)
            .requestPayload(requestPayload)
            .resultPayload(resultPayload)
            .regDt(regDt)
            .resDt(LocalDateTime.now())
            .build();
    }

    public Task fail(String errorMessage) {
        return Task.builder()
            .id(id)
            .status(TaskStatus.FAILED)
            .requestPayload(requestPayload)
            .resultPayload(errorMessage)
            .regDt(regDt)
            .resDt(LocalDateTime.now())
            .build();
    }
}
