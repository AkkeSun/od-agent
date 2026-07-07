package com.od.agent.support;

import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * Persistence Out Adapter 통합 테스트 공통 지원 클래스.
 * od-agent 는 Redis 를 사용하지 않으므로, 표준 프로젝트의 IntegrationTestSupport 와 달리
 * Embedded Redis 초기화 로직 없이 H2 in-memory DB(application-test.yml) 만으로 구성한다.
 */
@SpringBootTest
@ActiveProfiles("test")
public abstract class IntegrationTestSupport {

}
