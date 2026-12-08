package com.approval.system.service.ai;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.Map;

/**
 * 一种文本模型接入格式的请求组装和响应解析。HTTP 发送、鉴权和错误处理统一在 {@link AiModelClient}。
 */
public interface ChatProtocol {

    ChatApiFormat format();

    /**
     * 拼在 baseUrl 后面的接口路径，例如 {@code /chat/completions}
     */
    String path();

    Map<String, Object> requestBody(String model, ChatPrompt prompt);

    /**
     * 从响应中取出模型回复的文字；没有文字时返回空串。
     *
     * @throws IllegalStateException 响应明确表示失败（如拒绝回答、输出不完整），消息会作为失败原因展示给管理员
     */
    String extractText(JsonNode response);
}
