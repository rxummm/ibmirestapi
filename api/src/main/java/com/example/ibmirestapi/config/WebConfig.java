package com.example.ibmirestapi.config;

import com.example.ibmirestapi.capability.ServerInterceptor;
import com.example.ibmirestapi.web.GetOnlyEtagFilter;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import javax.servlet.Filter;

@Configuration
@RequiredArgsConstructor
public class WebConfig implements WebMvcConfigurer {

    private final ServerInterceptor serverInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(serverInterceptor);
    }

    @Bean
    public Filter etagFilter() {
        return new GetOnlyEtagFilter();
    }
}
