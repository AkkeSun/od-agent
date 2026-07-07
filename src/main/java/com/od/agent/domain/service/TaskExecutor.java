package com.od.agent.domain.service;

import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

@Component
public class TaskExecutor {

    public String execute(String requestPayload) {
        if (!StringUtils.hasText(requestPayload)) {
            throw new IllegalArgumentException("requestPayload 가 비어있습니다.");
        }
        return "PROCESSED: " + requestPayload;
    }
}
