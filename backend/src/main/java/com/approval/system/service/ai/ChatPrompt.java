package com.approval.system.service.ai;

/**
 * 一次单轮对话：系统提示词 + 用户输入。
 *
 * @param temperature 为 null 时不传，由模型使用默认值
 */
public record ChatPrompt(String systemPrompt, String userPrompt, Double temperature) {
}
