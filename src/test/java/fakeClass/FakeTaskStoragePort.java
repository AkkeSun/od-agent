package fakeClass;

import com.od.agent.application.port.out.TaskStoragePort;
import com.od.agent.domain.model.Task;
import com.od.agent.domain.model.TaskStatus;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * PollTasksService 단위 테스트용 Fake TaskStoragePort.
 * 실제 DB 없이 메모리 리스트로 요청 큐(TASK)와 처리 결과(TASK_RESULT)를 흉내낸다.
 * PollTasksService 가 다중 스레드로 마킹/완료 처리를 호출할 수 있어 스레드 세이프한 컬렉션을 사용하며,
 * 어떤 스레드에서 완료 처리가 호출됐는지도 기록해 병렬 처리 테스트에 활용한다.
 */
public class FakeTaskStoragePort implements TaskStoragePort {

    private final List<Task> tasks = new CopyOnWriteArrayList<>();
    private final List<Task> savedResults = new CopyOnWriteArrayList<>();
    private final List<Long> deletedTaskIds = new CopyOnWriteArrayList<>();
    private final Set<String> completedThreadNames = ConcurrentHashMap.newKeySet();

    public void addTask(Task task) {
        tasks.add(task);
    }

    @Override
    public synchronized int markWaitingAsPending(int limit) {
        List<Task> waitingTasks = tasks.stream()
            .filter(task -> TaskStatus.WAITING.equals(task.getStatus()))
            .limit(limit)
            .toList();

        for (Task task : waitingTasks) {
            tasks.remove(task);
            tasks.add(Task.builder()
                .id(task.getId())
                .status(TaskStatus.PENDING)
                .requestPayload(task.getRequestPayload())
                .regDt(task.getRegDt())
                .build());
        }

        return waitingTasks.size();
    }

    @Override
    public List<Task> findPending(int limit) {
        return tasks.stream()
            .filter(task -> TaskStatus.PENDING.equals(task.getStatus()))
            .limit(limit)
            .toList();
    }

    @Override
    public void completeTask(Task task) {
        // 실제 처리 대상 로직(TaskExecutor)이 즉시 끝나버리면 스레드풀이 작업을 다 소진하기 전에
        // 첫 워커 스레드가 큐를 모두 비워버릴 수 있다. 병렬 처리 테스트에서 여러 스레드가
        // 실제로 동시에 관여했음을 관찰할 수 있도록 약간의 지연을 준다.
        sleepBriefly();
        savedResults.add(task);
        deletedTaskIds.add(task.getId());
        tasks.removeIf(t -> t.getId().equals(task.getId()));
        completedThreadNames.add(Thread.currentThread().getName());
    }

    private void sleepBriefly() {
        try {
            Thread.sleep(30);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }

    public List<Task> getSavedResults() {
        return savedResults;
    }

    public List<Long> getDeletedTaskIds() {
        return deletedTaskIds;
    }

    public Set<String> getCompletedThreadNames() {
        return completedThreadNames;
    }
}
