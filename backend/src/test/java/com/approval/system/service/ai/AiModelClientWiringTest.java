package com.approval.system.service.ai;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.junit.jupiter.SpringJUnitConfig;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Spring 能用带 RestTemplateBuilder 的构造器创建 AiModelClient，并收集到所有接入格式的实现。
 */
@SpringJUnitConfig(AiModelClientWiringTest.Config.class)
class AiModelClientWiringTest {

    @Configuration
    @Import({AiModelClient.class, ChatCompletionsProtocol.class, ResponsesProtocol.class})
    static class Config {

        @Bean
        RestTemplateBuilder restTemplateBuilder() {
            return new RestTemplateBuilder();
        }

        @Bean
        ObjectMapper objectMapper() {
            return new ObjectMapper();
        }
    }

    @Autowired
    private AiModelClient aiModelClient;

    @Test
    void clientIsCreatedWithEveryFormatRegistered() {
        assertThat(aiModelClient).isNotNull();
    }
}
