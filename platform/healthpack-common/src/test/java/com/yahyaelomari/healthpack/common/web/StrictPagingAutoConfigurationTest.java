package com.yahyaelomari.healthpack.common.web;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.data.autoconfigure.web.DataWebAutoConfiguration;
import org.springframework.boot.test.context.runner.WebApplicationContextRunner;
import org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode;
import org.springframework.data.web.config.SpringDataWebSettings;

class StrictPagingAutoConfigurationTest {

    @Test
    void pagesHaveTheFormatSpringPromisesToKeep() {
        new WebApplicationContextRunner()
                .withConfiguration(
                        AutoConfigurations.of(DataWebAutoConfiguration.class, StrictPagingAutoConfiguration.class))
                .run(service -> assertThat(
                                service.getBean(SpringDataWebSettings.class).pageSerializationMode())
                        .isEqualTo(PageSerializationMode.VIA_DTO));
    }
}
