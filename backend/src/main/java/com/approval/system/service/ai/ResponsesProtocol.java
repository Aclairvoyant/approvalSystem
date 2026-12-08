package com.approval.system.service.ai;

import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * OpenAI Responses API：{@code {model, instructions, input, store:false}} →
 * {@code output[type=message].content[type=output_text].text}。
 * <p>
 * 不传 temperature：Responses API 上常用的推理模型不接受这个参数，传了会直接 400。
 * {@code store=false}：申请内容和对局数据不需要在服务商侧保存。
 */
@Component
public class ResponsesProtocol implements ChatProtocol {

    public static final String PATH = "/responses";

    @Override
    public ChatApiFormat format() {
        return ChatApiFormat.OPENAI_RESPONSES;
    }

    @Override
    public String path() {
        return PATH;
    }

    @Override
    public Map<String, Object> requestBody(String model, ChatPrompt prompt) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", model);
        if (StringUtils.hasText(prompt.systemPrompt())) {
            body.put("instructions", prompt.systemPrompt());
        }
        body.put("input", prompt.userPrompt());
        body.put("store", false);
        return body;
    }

    @Override
    public String extractText(JsonNode response) {
        if (response == null) {
            return "";
        }
        // 部分兼容服务会直接给出汇总好的 output_text
        if (response.path("output_text").isTextual() && StringUtils.hasText(response.path("output_text").asText())) {
            return response.path("output_text").asText();
        }

        boolean hasFinalAnswer = false;
        for (JsonNode item : response.path("output")) {
            if (isMessage(item) && "final_answer".equals(item.path("phase").asText())) {
                hasFinalAnswer = true;
                break;
            }
        }

        StringBuilder text = new StringBuilder();
        String refusal = null;
        for (JsonNode item : response.path("output")) {
            // 跳过 reasoning 等非消息项；有 final_answer 时忽略中间的 commentary
            if (!isMessage(item) || (hasFinalAnswer && !"final_answer".equals(item.path("phase").asText()))) {
                continue;
            }
            for (JsonNode part : item.path("content")) {
                String type = part.path("type").asText();
                if ("output_text".equals(type)) {
                    text.append(part.path("text").asText());
                } else if ("refusal".equals(type)) {
                    refusal = part.path("refusal").asText();
                }
            }
        }

        if (text.isEmpty() && refusal != null) {
            throw new IllegalStateException("模型拒绝了请求：" + refusal);
        }
        if (text.isEmpty() && "incomplete".equals(response.path("status").asText())) {
            String reason = response.path("incomplete_details").path("reason").asText("");
            throw new IllegalStateException("模型输出不完整" + (reason.isEmpty() ? "" : "：" + reason));
        }
        return text.toString();
    }

    private static boolean isMessage(JsonNode item) {
        return "message".equals(item.path("type").asText());
    }
}
