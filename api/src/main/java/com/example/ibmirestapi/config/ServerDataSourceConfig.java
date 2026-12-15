package com.example.ibmirestapi.config;

import com.example.ibmirestapi.control.ControlRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;

/**
 * Creates the routing datasource. The actual Hikari pools are owned by
 * {@link ServerPoolManager}, which also supports reloading them at runtime.
 */
@Configuration
@RequiredArgsConstructor
public class ServerDataSourceConfig {

    private final ServerProperties serverProperties;
    private final SecurityProperties securityProperties;
    private final ControlRepository controlRepository;

    @Bean
    @Primary
    public ServerRoutingDataSource dataSource() {
        // The control registry (when populated) is authoritative over
        // application.yml; pools are created from the resulting properties.
        controlRepository.applyTo(serverProperties, securityProperties);
        return new ServerRoutingDataSource();
    }
}
