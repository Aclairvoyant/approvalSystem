package com.approval.system.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * 后台"测试连接"的结果。连接失败也按成功响应返回（success=false），message 里是具体原因。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class VoiceModelTestResult {

    private Boolean success;

    /** chat 或 asr */
    private String target;

    /** 接入格式名称，例如 Chat Completions / Responses API */
    private String format;

    private String model;

    /** 请求耗时（毫秒），未发出请求时为空 */
    private Long latencyMs;

    /** 成功说明，或失败原因（含 HTTP 状态码和服务商返回的错误信息） */
    private String message;

    /** 模型回复（截断） */
    private String reply;
}
