package com.approval.system.service.ai;

import com.approval.system.common.exception.BusinessException;
import lombok.Getter;
import org.springframework.util.StringUtils;

import java.util.Locale;

/**
 * 文本大模型的接入格式（请求/响应协议）。新增格式时：在这里加一个枚举值，
 * 再实现一个对应的 {@link ChatProtocol} Bean。
 */
@Getter
public enum ChatApiFormat {

    /** OpenAI Chat Completions：POST {baseUrl}/chat/completions。MiMo、DeepSeek、通义千问兼容模式等都用这个 */
    OPENAI_CHAT("openai_chat", "Chat Completions"),

    /** OpenAI Responses API：POST {baseUrl}/responses */
    OPENAI_RESPONSES("openai_responses", "Responses API");

    public static final ChatApiFormat DEFAULT = OPENAI_CHAT;

    private final String code;
    private final String label;

    ChatApiFormat(String code, String label) {
        this.code = code;
        this.label = label;
    }

    /**
     * 解析管理员提交的格式；为空时返回默认格式，无法识别时抛出 400。
     */
    public static ChatApiFormat fromCode(String code) {
        if (!StringUtils.hasText(code)) {
            return DEFAULT;
        }
        String normalized = code.trim().toLowerCase(Locale.ROOT).replace('-', '_');
        for (ChatApiFormat format : values()) {
            if (format.code.equals(normalized)) {
                return format;
            }
        }
        throw BusinessException.badRequest("不支持的接入格式: " + code.trim());
    }

    /**
     * 读取已保存的配置时使用：数据库里的值无法识别时退回默认格式，而不是让功能整体不可用。
     */
    public static ChatApiFormat fromCodeOrDefault(String code) {
        try {
            return fromCode(code);
        } catch (BusinessException e) {
            return DEFAULT;
        }
    }
}
