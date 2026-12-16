package com.example.ibmirestapi.ibmi;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.RestController;

import java.lang.reflect.Field;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The command/program services are design-first: no controller may expose them
 * until the whitelist and audit trail have been reviewed.
 */
class Jt400ExposureTest {

    @Test
    void commandAndProgramServicesAreNotExposedByControllers() throws Exception {
        ClassPathScanningCandidateComponentProvider scanner =
                new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
        scanner.addIncludeFilter(new AnnotationTypeFilter(Controller.class));

        boolean foundController = false;
        for (BeanDefinition definition : scanner.findCandidateComponents("com.example.ibmirestapi")) {
            foundController = true;
            Class<?> controller = Class.forName(definition.getBeanClassName());
            for (Field field : controller.getDeclaredFields()) {
                assertThat(field.getType())
                        .as("controller %s must not expose %s",
                                controller.getSimpleName(), field.getType().getSimpleName())
                        .isNotEqualTo(Jt400CommandService.class)
                        .isNotEqualTo(Jt400ProgramService.class);
            }
        }
        assertThat(foundController).as("expected to scan at least one controller").isTrue();
    }
}
