package com.od.agent.application.port.in.task;

import com.od.agent.application.service.task.poll_tasks.PollTasksResponse;

public interface PollTasksUseCase {

    PollTasksResponse execute();
}
