package com.approval.system.service.ai;

import com.approval.system.common.exception.BusinessException;
import lombok.Getter;

/**
 * 调用模型接口失败。message 是给最终用户看的通用提示；
 * httpStatus / detail 是服务商返回的状态码和错误信息，只写日志或展示给管理员（测试连接），不返回给普通用户。
 */
@Getter
public class AiCallException extends BusinessException {

    private final String stage;
    private final Integer httpStatus;
    private final String detail;

    public AiCallException(String stage, Integer httpStatus, String detail) {
        this(stage, httpStatus, detail, null);
    }

    public AiCallException(String stage, Integer httpStatus, String detail, Throwable cause) {
        super(SERVICE_UNAVAILABLE, stage + "服务调用失败，请稍后重试", cause);
        this.stage = stage;
        this.httpStatus = httpStatus;
        this.detail = detail;
    }

    /**
     * 管理员可读的失败原因，例如 "HTTP 401：Incorrect API key provided"
     */
    public String describe() {
        String reason = detail == null || detail.isBlank() ? "未知错误" : detail;
        return httpStatus == null ? reason : "HTTP " + httpStatus + "：" + reason;
    }
}
