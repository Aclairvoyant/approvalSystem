package com.approval.system.service.ai;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * OpenAI Chat Completions：{@code {model, messages, temperature}} → {@code choices[0].message.content}
 */
@Component
public class ChatCompletionsProtocol implements ChatProtocol {

    public static final String PATH = "/chat/completions";

    @Override
    public ChatApiFormat format() {
        return ChatApiFormat.OPENAI_CHAT;
    }

    @Override
    public String path() {
        return PATH;
    }

    @Override
    public Map<String, Object> requestBody(String model, ChatPrompt prompt) {
        List<Map<String, Object>> messages = new ArrayList<>();
        if (StringUtils.hasText(prompt.systemPrompt())) {
            messages.add(Map.of("role", "system", "content", prompt.systemPrompt()));
        }
        messages.add(Map.of("role", "user", "content", prompt.userPrompt()));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        body.put("messages", messages);
        if (prompt.temperature() != null) {
            body.put("temperature", prompt.temperature());
        }
        return body;
    }

    @Override
    public String extractText(JsonNode response) {
        return messageContent(response);
    }

    /**
     * choices[0].message.content，兼容 content 为字符串或 [{type:text, text}] 数组两种写法。ASR 响应也走这里。
     */
    static String messageContent(JsonNode response) {
        if (response == null) {
            return "";
        }
        JsonNode content = response.path("choices").path(0).path("message").path("content");
        if (content.isTextual()) {
            return content.asText();
        }
        if (content.isArray()) {
            StringBuilder text = new StringBuilder();
            for (JsonNode part : content) {
                if (part.path("text").isTextual()) {
                    text.append(part.path("text").asText());
                }
            }
            return text.toString();
        }
        return "";
    }
}
