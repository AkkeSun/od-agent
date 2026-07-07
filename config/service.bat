@echo off
REM ============================================================================
REM  od-agent 실행 스크립트 (Windows)
REM
REM    service.bat start     기동 (config.yaml 을 우선 설정으로 로드)
REM    service.bat stop      graceful 종료 (진행 중 작업 완료 후 종료)
REM    service.bat restart   재기동
REM    service.bat status    실행 상태 확인
REM
REM  경로/JVM 옵션은 아래 변수 또는 동일 이름의 환경변수로 재정의할 수 있다.
REM ============================================================================
setlocal enabledelayedexpansion

set "SCRIPT_DIR=%~dp0"

set "JAR="
for %%F in ("%SCRIPT_DIR%*.jar") do (
  echo %%~nxF | findstr /i /c:"-plain.jar" >nul || set "JAR=%%~fF"
)

set "CONFIG=%SCRIPT_DIR%config.yaml"
set "PID_FILE=%SCRIPT_DIR%od-agent.pid"
set "LOG_DIR=%SCRIPT_DIR%logs"
set "APP_LOG_FILE=%LOG_DIR%\od-agent.log"
REM Logback 초기화 전 단계(JVM 기동 실패 등)의 원시 출력만 담는 부트스트랩 로그. 매 start 마다 비운다.
set "BOOT_LOG_FILE=%LOG_DIR%\boot.out"
if not defined JAVA_OPTS set "JAVA_OPTS="
if not defined STOP_TIMEOUT set "STOP_TIMEOUT=30"

set "ACTION=%~1"
if "%ACTION%"=="start"   goto :start
if "%ACTION%"=="stop"    goto :stop
if "%ACTION%"=="restart" goto :restart
if "%ACTION%"=="status"  goto :status
echo 사용법: %~nx0 {start^|stop^|restart^|status}
exit /b 1

:start
call :isRunning
if "%RUNNING%"=="1" (
  echo od-agent 는 이미 실행 중입니다 ^(PID !CURPID!^).
  exit /b 0
)
if not exist "%JAR%" (
  echo [ERROR] 실행할 jar 를 찾을 수 없습니다. 스크립트와 같은 디렉터리에 jar 를 두세요: %SCRIPT_DIR%
  exit /b 1
)
if not exist "%CONFIG%" (
  echo [ERROR] 설정 파일을 찾을 수 없습니다: %CONFIG%
  exit /b 1
)
if not exist "%LOG_DIR%" mkdir "%LOG_DIR%"
type nul > "%BOOT_LOG_FILE%"

echo od-agent 를 기동합니다...
echo   jar    : %JAR%
echo   config : %CONFIG%
echo   log    : %APP_LOG_FILE% (날짜별 로테이션, 7일 보관)

REM config.yaml 을 Spring Boot 표준 옵션으로 전달한다 - application.yml 기본값보다 우선 적용된다
REM (Spring Boot 의 config data 우선순위 규칙, 커스텀 로더 불필요).
REM cd /d 로 java 의 현재 디렉터리를 스크립트 위치로 고정 - application.yml 의 상대경로 logs/ 가 여기 기준으로 쌓인다.
REM PID 는 WMIC 로 조회해 파일에 기록.
for /f "usebackq tokens=2 delims==" %%P in (`wmic process call create "cmd /c cd /d \"%SCRIPT_DIR%\" && java %JAVA_OPTS% -jar \"%JAR%\" --spring.config.additional-location=\"file:%CONFIG%\" >> \"%BOOT_LOG_FILE%\" 2>&1" ^| find "ProcessId"`) do (
  set "NEWPID=%%P"
)
REM 위에서 만든 것은 wrapper cmd 이므로, 실제 java PID 를 잠시 후 조회한다.
timeout /t 2 /nobreak >nul
for /f "usebackq skip=1 tokens=*" %%J in (`wmic process where "name='java.exe' and commandline like '%%spring.config.additional-location%%'" get processid ^| findstr /r "[0-9]"`) do (
  for /f "tokens=1" %%K in ("%%J") do set "JAVAPID=%%K"
)
if defined JAVAPID (
  > "%PID_FILE%" echo !JAVAPID!
  echo 기동 완료 ^(PID !JAVAPID!^). 로그: %APP_LOG_FILE%
) else (
  echo [ERROR] 기동에 실패했습니다. 로그를 확인하세요: %BOOT_LOG_FILE%
  exit /b 1
)
exit /b 0

:stop
call :isRunning
if not "%RUNNING%"=="1" (
  echo od-agent 가 실행 중이 아닙니다.
  if exist "%PID_FILE%" del /q "%PID_FILE%"
  exit /b 0
)
echo od-agent 를 graceful 종료합니다 ^(PID !CURPID!, 최대 %STOP_TIMEOUT%s 대기^)...
REM taskkill(/T) 은 정상 종료 신호를 보내 Spring shutdown hook(@PreDestroy)이 동작한다. /F 는 미사용.
taskkill /pid !CURPID! /t >nul 2>&1

set /a WAITED=0
:stopWait
call :isRunning
if not "%RUNNING%"=="1" goto :stopDone
if !WAITED! geq %STOP_TIMEOUT% (
  echo 종료 대기 시간을 초과하여 강제 종료합니다.
  taskkill /pid !CURPID! /t /f >nul 2>&1
  goto :stopDone
)
timeout /t 1 /nobreak >nul
set /a WAITED+=1
goto :stopWait
:stopDone
if exist "%PID_FILE%" del /q "%PID_FILE%"
echo 종료 완료.
exit /b 0

:restart
call :stop
call :start
exit /b 0

:status
call :isRunning
if "%RUNNING%"=="1" (
  echo od-agent 실행 중 ^(PID !CURPID!^).
) else (
  echo od-agent 정지 상태.
)
exit /b 0

REM 실행 여부 판정: PID_FILE 의 PID 가 살아있는 java 프로세스면 RUNNING=1
:isRunning
set "RUNNING=0"
set "CURPID="
if not exist "%PID_FILE%" exit /b 0
set /p CURPID=<"%PID_FILE%"
if not defined CURPID exit /b 0
tasklist /fi "PID eq %CURPID%" 2>nul | findstr /r "[0-9]" >nul && set "RUNNING=1"
exit /b 0
