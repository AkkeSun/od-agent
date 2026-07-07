#!/bin/bash
# =============================================================================
# od-agent 실행 스크립트 (Linux / macOS)
#
#   ./service.sh start     기동 (config.yaml 을 우선 설정으로 로드)
#   ./service.sh stop      graceful 종료 (SIGTERM -> 진행 중 작업 완료 후 종료)
#   ./service.sh restart   재기동
#   ./service.sh status    실행 상태 확인
#
# 경로/JVM 옵션은 아래 변수 또는 동일 이름의 환경변수로 재정의할 수 있다.
# =============================================================================
set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$SCRIPT_DIR"   # java 의 현재 디렉터리를 스크립트 위치로 고정 - application.yml 의 상대경로 logs/ 가 여기 기준으로 쌓인다.

JAR="$(ls "$SCRIPT_DIR"/*.jar 2>/dev/null | grep -v -- '-plain\.jar$' | head -n 1 || true)"

CONFIG="$SCRIPT_DIR/config.yaml"
PID_FILE="$SCRIPT_DIR/od-agent.pid"
LOG_DIR="$SCRIPT_DIR/logs"
APP_LOG_FILE="$LOG_DIR/od-agent.log"    # Logback 이 관리 (application.yml 참고) - 날짜별로 로테이션되고 7일간 보관된다.
BOOT_LOG_FILE="$LOG_DIR/boot.out"       # Logback 초기화 전 단계(JVM 기동 실패 등)의 원시 출력만 담는 부트스트랩 로그. 매 start 마다 비운다.
JAVA_OPTS="${JAVA_OPTS:-}"
STOP_TIMEOUT="${STOP_TIMEOUT:-60}"

is_running() {
  [ -f "$PID_FILE" ] || return 1
  local pid
  pid="$(cat "$PID_FILE")"
  [ -n "$pid" ] && kill -0 "$pid" 2>/dev/null
}

start() {
  if is_running; then
    echo "od-agent 는 이미 실행 중입니다 (PID $(cat "$PID_FILE"))."
    return 0
  fi
  if [ -z "$JAR" ] || [ ! -f "$JAR" ]; then
    echo "[ERROR] 실행할 jar 를 찾을 수 없습니다. 스크립트와 같은 디렉터리에 jar 를 두세요: $SCRIPT_DIR" >&2
    exit 1
  fi
  if [ ! -f "$CONFIG" ]; then
    echo "[ERROR] 설정 파일을 찾을 수 없습니다: $CONFIG" >&2
    exit 1
  fi

  mkdir -p "$LOG_DIR"
  : > "$BOOT_LOG_FILE"   # 부트스트랩 로그는 매 기동마다 비워서 무한정 커지지 않게 한다.
  echo "od-agent 를 기동합니다..."
  echo "  jar    : $JAR"
  echo "  config : $CONFIG"
  echo "  log    : $APP_LOG_FILE (날짜별 로테이션, 7일 보관)"

  nohup java $JAVA_OPTS -jar "$JAR" --spring.config.additional-location="file:$CONFIG" >> "$BOOT_LOG_FILE" 2>&1 &
  echo $! > "$PID_FILE"

  sleep 2
  if is_running; then
    echo "기동 완료 (PID $(cat "$PID_FILE")). 로그: tail -f $APP_LOG_FILE"
  else
    echo "[ERROR] 기동에 실패했습니다. 로그를 확인하세요: $BOOT_LOG_FILE" >&2
    rm -f "$PID_FILE"
    exit 1
  fi
}

stop() {
  if ! is_running; then
    echo "od-agent 가 실행 중이 아닙니다."
    rm -f "$PID_FILE"
    return 0
  fi

  local pid
  pid="$(cat "$PID_FILE")"
  echo "od-agent 를 graceful 종료합니다 (PID $pid, 최대 ${STOP_TIMEOUT}s 대기)..."
  kill "$pid" 2>/dev/null || true

  local waited=0
  while is_running; do
    if [ "$waited" -ge "$STOP_TIMEOUT" ]; then
      echo "종료 대기 시간을 초과하여 강제 종료합니다 (SIGKILL)."
      kill -9 "$pid" 2>/dev/null || true
      break
    fi
    sleep 1
    waited=$((waited + 1))
  done

  rm -f "$PID_FILE"
  echo "종료 완료."
}

status() {
  if is_running; then
    echo "od-agent 실행 중 (PID $(cat "$PID_FILE"))."
  else
    echo "od-agent 정지 상태."
  fi
}

case "${1:-}" in
  start)   start ;;
  stop)    stop ;;
  restart) stop; start ;;
  status)  status ;;
  *)
    echo "사용법: $0 {start|stop|restart|status}" >&2
    exit 1
    ;;
esac