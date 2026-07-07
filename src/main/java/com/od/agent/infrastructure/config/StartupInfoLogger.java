package com.od.agent.infrastructure.config;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.info.BuildProperties;
import org.springframework.context.ApplicationListener;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.ContextRefreshedEvent;
import org.springframework.stereotype.Component;

@Slf4j
@Component
@Profile("!test")
class StartupInfoLogger implements ApplicationListener<ContextRefreshedEvent> {

    private final ObjectProvider<BuildProperties> buildProperties;

    @Value("${spring.datasource.url:}")
    private String datasourceUrl;
    @Value("${spring.datasource.driver-class-name:}")
    private String driverClassName;
    @Value("${spring.datasource.username:}")
    private String datasourceUsername;
    @Value("${spring.datasource.password:}")
    private String datasourcePassword;
    @Value("${spring.datasource.hikari.maximum-pool-size:10}")
    private int maxPoolSize;
    @Value("${agent.polling.enabled:false}")
    private boolean pollingEnabled;
    @Value("${agent.polling.interval-millis:5000}")
    private long pollingIntervalMillis;
    @Value("${agent.polling.limit:100}")
    private int pollingLimit;
    @Value("${agent.polling.thread-pool-size:5}")
    private int threadPoolSize;

    StartupInfoLogger(ObjectProvider<BuildProperties> buildProperties) {
        this.buildProperties = buildProperties;
    }

    @Override
    public void onApplicationEvent(ContextRefreshedEvent event) {
        String banner = """

             ==========================================================================
             Version         : %s
             --------------------------------------------------------------------------
             [ DataSource ]
             URL             : %s
             Driver          : %s
             Username        : %s
             Password        : %s
             Max Pool Size   : %d
             --------------------------------------------------------------------------
             [ Polling ]
             Enabled         : %s
             Interval        : %d ms
             Limit           : %d
             Thread Pool Size: %d
            ==========================================================================
            """.formatted(
            resolveVersion(),
            datasourceUrl,
            driverClassName,
            datasourceUsername,
            mask(datasourcePassword),
            maxPoolSize,
            pollingEnabled,
            pollingIntervalMillis,
            pollingLimit,
            threadPoolSize
        );

        log.info(banner);
    }

    private String resolveVersion() {
        BuildProperties props = buildProperties.getIfAvailable();
        return props != null ? props.getVersion() : "unknown";
    }

    private String mask(String value) {
        if (value == null || value.isEmpty()) {
            return "(none)";
        }
        return "*".repeat(value.length());
    }
}
