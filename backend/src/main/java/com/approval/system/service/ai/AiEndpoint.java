package com.approval.system.service.ai;

import com.approval.system.dto.EffectiveVoiceModelSettings;
import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * 调用一个模型接口所需的连接信息。
 *
 * @param authScheme   bearer：Authorization: Bearer {key}；api_key：把 key 放进 {@code apiKeyHeader} 指定的请求头
 * @param apiKeyHeader api_key 模式下的请求头名，默认 {@code api-key}
 */
public record AiEndpoint(String baseUrl, String authScheme, String apiKeyHeader, String apiKey, String model) {

    public static AiEndpoint chatOf(EffectiveVoiceModelSettings settings) {
        return new AiEndpoint(settings.getChatBaseUrl(), settings.getChatAuthScheme(),
                settings.getChatApiKeyHeader(), settings.getChatApiKey(), settings.getChatModel());
    }

    public static AiEndpoint asrOf(EffectiveVoiceModelSettings settings) {
        return new AiEndpoint(settings.getAsrBaseUrl(), settings.getAsrAuthScheme(),
                settings.getAsrApiKeyHeader(), settings.getAsrApiKey(), settings.getAsrModel());
    }

    public boolean isBearer() {
        return "bearer".equalsIgnoreCase(authScheme == null ? "" : authScheme.trim());
    }

    public String apiKeyHeaderOrDefault() {
        return StringUtils.hasText(apiKeyHeader) ? apiKeyHeader.trim() : "api-key";
    }

    /**
     * 是否填了真实的 Key（排除 yml 里 your-xxx / 请替换 之类的占位符）
     */
    public boolean hasUsableApiKey() {
        if (!StringUtils.hasText(apiKey)) {
            return false;
        }
        String normalized = apiKey.trim().toLowerCase(Locale.ROOT);
        return !normalized.startsWith("your-")
                && !normalized.startsWith("replace-with-")
                && !normalized.contains("your_")
                && !normalized.contains("请替换");
    }

    /**
     * 拼出完整地址：去掉 baseUrl 末尾的 /；如果管理员填的已经是完整地址（以 path 结尾），不再重复拼接。
     */
    public String url(String path) {
        String base = baseUrl == null ? "" : baseUrl.trim();
        while (base.endsWith("/")) {
            base = base.substring(0, base.length() - 1);
        }
        return base.endsWith(path) ? base : base + path;
    }

    /**
     * 不要把 Key 打进日志
     */
    @Override
    public String toString() {
        return "AiEndpoint[baseUrl=" + baseUrl + ", authScheme=" + authScheme + ", apiKeyHeader=" + apiKeyHeader
                + ", apiKey=" + (StringUtils.hasText(apiKey) ? "***" : "") + ", model=" + model + "]";
    }
}
