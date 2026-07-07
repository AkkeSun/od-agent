# od-agent

외부(고객사) DB의 요청 큐 테이블을 주기적으로 폴링하여 대기 중인 작업을 조회하고, 정해진 로직을 실행한 뒤 처리 결과를 결과 테이블에 저장하고 원본 요청을 삭제하는 **배치형 에이전트**입니다.

---

## 1. 아키텍처 개요

od-agent 자체의 내부 DB는 두지 않습니다. 이 에이전트를 설치하는 고객사가 보유한 대상 DB(요청 큐 TASK + 결과 TASK_RESULT)가 유일한 DataSource입니다.

```
┌─────────────────────────────┐
│  PollTasksScheduler          │  adapter/in/scheduler
│  (@Scheduled, fixedDelay)     │
└──────────────┬────────────────┘
               │ execute()
┌──────────────▼────────────────────┐
│  PollTasksUseCase (port/in)        │
│  PollTasksService (service)        │  application
│  - 고정 크기 스레드풀로 병렬 처리     │
└──────────────┬────────────────────┘
               │ markWaitingAsPending(limit)
               │ findPending(limit)
               │ completeTask(task)          ← 결과 저장 + 원본 삭제 (1 트랜잭션)
┌──────────────▼────────────────────┐
│ TaskStoragePort (port/out)         │
│ TaskAdapter (JPA)                  │  adapter/out/persistence
└──────────────┬────────────────────┘
               │ UPDATE / SELECT / INSERT / DELETE
┌──────────────▼────────────────────────────────────────────┐
│                  대상(고객사) DB                            │
│     TASK (요청 큐)         TASK_RESULT (처리 결과)          │
└───────────────────────────────────────────────────────────┘

               ▲
               │ execute(requestPayload) -> resultPayload
        TaskExecutor (domain/service, 로직 교체 지점)
```

### 처리 흐름 (mark-then-select + 병렬 처리 + 결과 이관)

1. `PollTasksScheduler` 가 `agent.polling.interval-millis` 주기로 트리거된다. `agent.polling.enabled=false` 이면 즉시 스킵한다.
2. `PollTasksService.execute()` 가 `TaskStoragePort.markWaitingAsPending(limit)` 로 `status='WAITING'` 인 행을 `reg_dt` 오름차순으로 최대 `limit` 건 선점하여 `PENDING` 으로 마킹한다 (마킹 건수 0이면 즉시 스킵).
3. 방금 마킹된 `PENDING` 행만 `TaskStoragePort.findPending(limit)` 으로 조회한다 (mark-then-select — 같은 행이 다음 사이클에서 중복 조회되지 않음).
4. 조회된 작업을 **고정 크기 스레드풀** (`agent.polling.thread-pool-size`) 로 병렬 처리한다.
   - `TaskExecutor.execute(requestPayload)` 로 비즈니스 로직을 실행한다.
   - 성공 시 `task.complete(result)`, 예외 시 `task.fail(message)` 로 상태를 전이한 **새 `Task`** 를 만든다 (불변 객체).
5. `TaskStoragePort.completeTask(task)` 가 **결과 저장(INSERT) + 원본 요청 삭제(DELETE)** 를 하나의 트랜잭션으로 처리한다. 삭제가 실패하면 결과 저장도 롤백되어 결과 없이 요청만 사라지거나 재처리 시 결과가 중복 저장되는 것을 방지한다.
6. 처리 건수를 집계해 `PollTasksResponse` 로 반환하고 로그로 남긴다.

### 패키지 구조

```
com.od.agent
├── Application.java                                  # @SpringBootApplication, @EnableScheduling
├── adapter
│   ├── in.scheduler.task.poll_tasks                  # PollTasksScheduler
│   └── out.persistence.jpa.task                      # TaskEntity/Repository/Adapter, TaskResultEntity/Repository
├── application
│   ├── port.in.task                                  # PollTasksUseCase
│   ├── port.out                                      # TaskStoragePort (요청 큐 + 결과 저장 통합 포트)
│   └── service.task.poll_tasks                       # PollTasksService, PollTasksResponse
├── domain
│   ├── model                                          # Task, TaskStatus(WAITING/PENDING/DONE/FAILED)
│   └── service                                        # TaskExecutor (로직 교체 지점)
└── infrastructure.config                              # 기동 배너(StartupInfoLogger)
```

---

## 2. 실행 방법

### 2-1. 로컬 실행 (별도 DB/설정 불필요)

`config.yaml` 없이 `application.yml` 의 기본값(H2 in-memory)으로 바로 기동됩니다.

```bash
./gradlew bootRun
# 또는
./gradlew bootJar && java -jar build/libs/od-agent-*.jar
```

기동이 완료되면 로그에 **버전 / 설정 정보 배너**가 출력됩니다.

### 2-2. 서버 배포 실행 (config.yaml 우선)

빌드한 jar 를 서버에 올리고 `service.sh`(Linux/macOS) 또는 `service.bat`(Windows) 로 기동합니다. 스크립트가 `config.yaml` 을 `--spring.config.additional-location` 으로 전달하여 **application.yml 보다 우선** 적용합니다 (Spring Boot 표준 옵션, 커스텀 로더 없음).

```bash
./service.sh start      # 기동 (config.yaml 우선 로드)
./service.sh stop       # graceful 종료 (진행 중 작업 완료 후 종료)
./service.sh restart    # 재기동
./service.sh status     # 상태 확인
```

배치 레이아웃 — **jar / config.yaml / 스크립트를 모두 같은 디렉터리에 둡니다.** 스크립트가 자기 위치를 기준으로 jar 와 config.yaml 을 자동으로 찾습니다.

```
<배포 디렉터리>/
├── od-agent-x.y.z.jar        # 실행 jar (스크립트와 같은 위치, 자동 탐색)
├── config.yaml               # 우선 설정 파일 (스크립트와 같은 위치)
├── service.sh
├── service.bat
├── logs/od-agent.log         # 실행 로그 (자동 생성)
└── od-agent.pid              # PID 파일 (자동 생성)
```

JVM 옵션·종료 대기시간은 환경변수(`JAVA_OPTS`, `STOP_TIMEOUT`)로 재정의할 수 있습니다.

> graceful 종료: `stop` 은 프로세스에 SIGTERM(정상 종료 신호)을 보냅니다. `PollTasksService.execute()` 는 폴링 사이클마다 스레드풀을 새로 만들어 그 사이클의 작업이 모두 끝난 뒤 바로 정리하므로, `spring.task.scheduling.shutdown.await-termination=true` (`agent.polling.interval-millis` 스케줄러) 가 "현재 실행 중인 사이클"이 끝날 때까지 기다려주는 것만으로 진행 중이던 작업이 안전하게 마무리됩니다. `STOP_TIMEOUT`(기본 30초, `service.sh`) 은 이 과정이 비정상적으로 오래 걸릴 때만 개입하는 바깥쪽 안전망입니다.

### 2-3. config.yaml 설정

config.yaml 은 표준 Spring Boot 프로퍼티(`spring.datasource.*`, `agent.polling.*`)를 그대로 사용합니다. 커스텀 로더/파서 없이, `service.sh/bat` 이 `--spring.config.additional-location` 으로 이 파일을 전달하면 Spring Boot 자체 우선순위 규칙에 따라 `application.yml` 기본값(H2)보다 우선 적용됩니다.

```yaml
spring:
  datasource:
    url: jdbc:mysql://127.0.0.1:3306/od_agent?useUnicode=true&characterEncoding=utf-8&serverTimezone=Asia/Seoul
    driver-class-name: com.mysql.cj.jdbc.Driver
    username: username
    password: password
    hikari:
      maximum-pool-size: 10

agent:
  polling:
    enabled: false        # 폴링 실행 유무
    interval-millis: 5000 # 폴링 주기(ms)
    limit: 100            # 1회 처리 건수
    thread-pool-size: 5   # 작업 처리 스레드풀 크기
```

- 다른 DB 를 쓰려면 `url` / `driver-class-name` 만 바꾸면 됩니다 (MariaDB/Oracle/MS SQL/PostgreSQL 예시는 `config/config.yaml` 주석 참고).
- config.yaml 에 일부 키만 기재하면, 나머지는 `application.yml` 기본값이 사용됩니다.
- 접속 정보가 잘못된 경우 기동 시점에 HikariCP 초기화가 실패하여 **기동 자체가 실패(fail-fast)** 하므로 배포 초기에 문제를 바로 인지할 수 있습니다.

### 2-4. 빌드 / 테스트

```bash
./gradlew build   # 컴파일 + 테스트 + bootJar
./gradlew test    # 테스트만 실행 (H2 in-memory)
```

모든 DB 드라이버(MariaDB/MySQL/Oracle/MS SQL/PostgreSQL)가 런타임에 포함되어, config.yaml 의 `url`/`driver-class-name` 만 바꾸면 재빌드 없이 대상 DB 를 교체할 수 있습니다.

---

## 3. 설정 우선순위

```
config.yaml (--spring.config.additional-location 로 전달)  >  application.yml 기본값
```

- 배포: `service.sh/bat` 이 항상 `--spring.config.additional-location=file:config.yaml` 을 전달 → config.yaml 이 최우선.
- 로컬: 옵션 미전달 → application.yml 의 H2 기본값 사용.
- 커스텀 설정 로더 없이 Spring Boot 자체 config data 우선순위 규칙만 사용합니다 (`spring.config.additional-location` 으로 지정된 파일은 기본 위치인 application.yml 보다 나중에 적용되어 우선순위를 갖습니다).

---

## 4. 대상 DB 스키마

폴링 대상 테이블(`TASK`, `TASK_RESULT`) 스키마는 고객마다 다를 수 있으므로 표준 예시를 제공합니다. 지원 DB(MySQL/MariaDB/Oracle/MS SQL/PostgreSQL) 별 DDL 은 [`docs/schema-sample.sql`](docs/schema-sample.sql) 참고 (기동 시 자동 실행되지 않는 참고용, `spring.jpa.hibernate.ddl-auto=none`).

### TASK (요청 큐)

| 컬럼명 | 설명 |
|---|---|
| `id` | PK, AUTO_INCREMENT |
| `status` | `WAITING` → `PENDING` → 처리 후 행 삭제 |
| `request_payload` | 요청 payload |
| `reg_dt` | 등록시각 |

인덱스 `idx_task_status_regdt (status, reg_dt)` — 마킹/조회 쿼리를 커버.

### TASK_RESULT (처리 결과)

| 컬럼명 | 설명 |
|---|---|
| `id` | PK, AUTO_INCREMENT |
| `task_id` | 원본 TASK.id (원본 삭제되므로 FK 미설정) |
| `status` | `DONE` 또는 `FAILED` |
| `request_payload` | 원본 요청 보관(감사/추적용) |
| `result_payload` | 성공 시 결과값, 실패 시 에러 메시지 |
| `reg_dt` / `res_dt` | 원본 등록시각 / 처리 완료시각 |

---

## 5. 커스터마이징 가이드

### 5-1. 실제 비즈니스 로직 적용 (TaskExecutor 교체)

`domain/service/TaskExecutor.java` 의 `execute(String)` 내부만 실제 로직으로 교체하면 됩니다. 성공이면 문자열 반환, 실패면 예외를 던지는 계약만 지키면 `PollTasksService` 는 수정할 필요가 없습니다. 여러 스레드가 동시에 호출하므로 상태를 갖는다면 스레드 세이프하게 구현하십시오.

### 5-2. 대상 테이블 스키마가 다른 경우

`adapter/out/persistence/jpa/task` 패키지의 `TaskEntity` / `TaskRepository` / `TaskAdapter` / `TaskResultEntity` / `TaskResultRepository` 만 수정하면 됩니다. `domain.model.Task`, `TaskStoragePort`, `PollTasksService` 는 변경할 필요가 없습니다.

### 5-3. 마킹 쿼리(ORDER BY + LIMIT) 대상 DB 교체

`TaskRepository.markWaitingAsPending()` 은 `UPDATE ... ORDER BY ... LIMIT` 네이티브 쿼리(MySQL/H2 기준)입니다. Oracle/MSSQL 등으로 교체 시 해당 DB 문법(ROWNUM, TOP, FETCH FIRST 등)에 맞게 이 쿼리만 수정하면 됩니다.

---

## 6. 제약사항 (샘플 목적)

- **단일 인스턴스 배포 가정**: mark-then-select 로 같은 사이클 내 중복 처리는 방지하지만, 다중 인스턴스에서는 같은 WAITING 행을 동시에 마킹하려는 경쟁이 발생할 수 있습니다. 완전한 다중 인스턴스 확장에는 owner id 컬럼 기반 클레임 로직이 필요합니다(범위 외).
- **재시도 정책 없음**: 개별 작업 실패는 `TASK_RESULT` 에 `FAILED` 로 기록만 하고 자동 재시도하지 않습니다. 폴링 사이클 자체의 실패는 다음 스케줄에서 재시도됩니다.
- **비밀번호 암호화 미포함**: 운영 시 Jasypt 등으로 config.yaml 값을 암호화하는 것은 선택 적용 사항입니다(범위 외).
