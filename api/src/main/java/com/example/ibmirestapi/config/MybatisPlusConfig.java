package com.example.ibmirestapi.config;

import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.DynamicTableNameInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.Locale;
import java.util.Map;

/**
 * Enables MyBatis-Plus optimistic locking ({@code @Version} columns) and
 * rewrites logical entity table names to their configured physical names.
 */
@Configuration
public class MybatisPlusConfig {

    @Bean
    public MybatisPlusInterceptor mybatisPlusInterceptor(TableProperties tableProperties) {
        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();

        Map<String, String> tables = tableProperties.logicalToPhysical();
        DynamicTableNameInnerInterceptor dynamicTableName = new DynamicTableNameInnerInterceptor();
        dynamicTableName.setTableNameHandler((sql, tableName) ->
                tables.getOrDefault(tableName.toUpperCase(Locale.ROOT), tableName));
        interceptor.addInnerInterceptor(dynamicTableName);

        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        return interceptor;
    }
}
