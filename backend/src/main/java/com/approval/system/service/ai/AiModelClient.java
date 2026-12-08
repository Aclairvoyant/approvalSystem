package com.approval.system.service.ai;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.web.client.RestTemplateBuilder;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestTemplate;

import java.time.Duration;
import java.util.Base64;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 调用大模型接口的统一入口：按 {@link ChatApiFormat} 选择 {@link ChatProtocol} 组装请求和解析响应，
 * 统一处理鉴权头、超时和错误。所有失败都抛 {@link AiCallException}（给用户的是通用提示，服务商的原始错误只进日志）。
 */
@Slf4j
@Component
public class AiModelClient {

    private static final Duration CONNECT_TIMEOUT = Duration.ofSeconds(10);
    /** 推理模型可能要几十秒；前端语音解析和五子棋复盘的请求超时是 120 秒 */
    private static final Duration READ_TIMEOUT = Duration.ofSeconds(90);
    private static final int MAX_DETAIL_LENGTH = 300;

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final Map<ChatApiFormat, ChatProtocol> protocols = new EnumMap<>(ChatApiFormat.class);

    @Autowired
    public AiModelClient(RestTemplateBuilder restTemplateBuilder, ObjectMapper objectMapper, List<ChatProtocol> protocols) {
        this(restTemplateBuilder.connectTimeout(CONNECT_TIMEOUT).readTimeout(READ_TIMEOUT).build(), objectMapper, protocols);
    }

    AiModelClient(RestTemplate restTemplate, ObjectMapper objectMapper, List<ChatProtocol> protocols) {
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        protocols.forEach(protocol -> this.protocols.put(protocol.format(), protocol));
        for (ChatApiFormat format : ChatApiFormat.values()) {
            if (!this.protocols.containsKey(format)) {
                throw new IllegalStateException("缺少接入格式实现: " + format.getCode());
            }
        }
    }

    /**
     * 单轮文本对话，返回模型回复的文字（没有文字时返回空串）。
     *
     * @param stage 用于日志和错误提示的环节名，例如"字段抽取"
     */
    public String chat(ChatApiFormat format, AiEndpoint endpoint, ChatPrompt prompt, String stage) {
        ChatProtocol protocol = protocols.get(format == null ? ChatApiFormat.DEFAULT : format);
        JsonNode response = postJson(endpoint, protocol.path(), protocol.requestBody(endpoint.model(), prompt), stage);
        try {
            return protocol.extractText(response);
        } catch (IllegalStateException e) {
            log.warn("{} 响应无可用内容: {}", stage, e.getMessage());
            throw new AiCallException(stage, null, e.getMessage(), e);
        }
    }

    /**
     * 语音转文字。使用 Chat Completions 的音频输入格式（MiMo ASR）：
     * {@code input_audio.data} 为 data URL，语种放在 {@code asr_options.language}。
     */
    public String transcribe(AiEndpoint endpoint, byte[] audio, String mimeType, String language, String stage) {
        Map<String, Object> inputAudio = Map.of("data", "data:" + mimeType + ";base64," + Base64.getEncoder().encodeToString(audio));
        Map<String, Object> audioPart = Map.of("type", "input_audio", "input_audio", inputAudio);
        Map<String, Object> message = Map.of("role", "user", "content", List.of(audioPart));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("model", endpoint.model());
        body.put("messages", List.of(message));
        body.put("asr_options", Map.of("language", StringUtils.hasText(language) ? language : "zh"));

        return ChatCompletionsProtocol.messageContent(postJson(endpoint, ChatCompletionsProtocol.PATH, body, stage));
    }

    private JsonNode postJson(AiEndpoint endpoint, String path, Object body, String stage) {
        if (!StringUtils.hasText(endpoint.baseUrl())) {
            throw new AiCallException(stage, null, "服务地址未配置");
        }
        String url = endpoint.url(path);
        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        applyAuth(headers, endpoint);

        try {
            ResponseEntity<String> response = restTemplate.postForEntity(
                    url, new HttpEntity<>(objectMapper.writeValueAsString(body), headers), String.class);
            if (!response.getStatusCode().is2xxSuccessful()) {
                int status = response.getStatusCode().value();
                log.error("{} 请求失败: url={}, status={}", stage, url, status);
                throw new AiCallException(stage, status, providerError(response.getBody()));
            }
            return readTree(response.getBody(), stage);
        } catch (HttpStatusCodeException e) {
            int status = e.getStatusCode().value();
            String detail = providerError(e.getResponseBodyAsString());
            log.error("{} 请求失败: url={}, status={}, detail={}", stage, url, status, detail);
            throw new AiCallException(stage, status, detail, e);
        } catch (ResourceAccessException e) {
            log.error("{} 无法连接: url={}", stage, url, e);
            throw new AiCallException(stage, null, "无法连接到服务地址：" + rootMessage(e), e);
        } catch (RestClientException | JsonProcessingException e) {
            log.error("{} 调用异常: url={}", stage, url, e);
            throw new AiCallException(stage, null, rootMessage(e), e);
        }
    }

    private void applyAuth(HttpHeaders headers, AiEndpoint endpoint) {
        if (!StringUtils.hasText(endpoint.apiKey())) {
            return;
        }
        String apiKey = endpoint.apiKey().trim();
        if (endpoint.isBearer()) {
            headers.setBearerAuth(apiKey);
        } else {
            headers.set(endpoint.apiKeyHeaderOrDefault(), apiKey);
        }
    }

    private JsonNode readTree(String body, String stage) {
        if (!StringUtils.hasText(body)) {
            return null;
        }
        try {
            return objectMapper.readTree(body);
        } catch (JsonProcessingException e) {
            log.warn("{} 响应不是合法 JSON: {}", stage, truncate(body));
            return null;
        }
    }

    /**
     * 取服务商错误信息：OpenAI 风格 {error:{message}}，或 {message}，否则截断原文
     */
    private String providerError(String body) {
        if (!StringUtils.hasText(body)) {
            return "无响应内容";
        }
        try {
            JsonNode json = objectMapper.readTree(body);
            JsonNode error = json.path("error");
            if (error.path("message").isTextual()) {
                return truncate(error.path("message").asText());
            }
            if (error.isTextual()) {
                return truncate(error.asText());
            }
            if (json.path("message").isTextual()) {
                return truncate(json.path("message").asText());
            }
        } catch (JsonProcessingException ignored) {
            // 非 JSON 响应，直接返回截断后的原文
        }
        return truncate(body);
    }

    private static String rootMessage(Exception e) {
        Throwable root = e;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        return root.getMessage() == null ? root.getClass().getSimpleName() : root.getMessage();
    }

    private static String truncate(String text) {
        String trimmed = text.trim();
        return trimmed.length() > MAX_DETAIL_LENGTH ? trimmed.substring(0, MAX_DETAIL_LENGTH) + "…" : trimmed;
    }
}
