package com.approval.system.service.impl;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONObject;
import com.approval.system.common.exception.BusinessException;
import com.approval.system.config.MiMoConfig;
import com.approval.system.dto.EffectiveVoiceModelSettings;
import com.approval.system.dto.VoiceParseResult;
import com.approval.system.service.ISystemSettingService;
import com.approval.system.service.IVoiceApplicationService;
import com.approval.system.service.ai.AiEndpoint;
import com.approval.system.service.ai.AiModelClient;
import com.approval.system.service.ai.ChatApiFormat;
import com.approval.system.service.ai.ChatPrompt;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

/**
 * 语音填写申请服务实现，分两段调用后台配置的模型（{@link AiModelClient}）：
 * <ol>
 *     <li>语音识别模型把音频转写为文字（Chat Completions 音频输入，MiMo ASR）</li>
 *     <li>文本模型把转写文字抽取为申请字段 JSON，接入格式由后台配置决定（Chat Completions / Responses API）</li>
 * </ol>
 */
@Slf4j
@Service
public class VoiceApplicationServiceImpl implements IVoiceApplicationService {

    @Autowired
    private MiMoConfig miMoConfig;

    @Autowired(required = false)
    private ISystemSettingService systemSettingService;

    @Autowired
    private AiModelClient aiModelClient;

    /** 抽取字段用的系统提示词 */
    private static final String EXTRACT_SYSTEM_PROMPT =
            "你是一个审批申请信息抽取助手。用户会用口语描述一件想申请的事情及理由，" +
            "你需要从中抽取出结构化的申请信息，并严格以 JSON 返回，不要输出任何额外文字或解释，不要使用 markdown 代码块。" +
            "返回格式：{\"title\":\"事项标题\",\"description\":\"事项描述\",\"remark\":\"备注\"}。" +
            "要求：title 为简短概括（不超过20字）；description 完整描述申请内容及理由；" +
            "remark 为补充说明，没有则留空字符串。所有字段都必须是字符串。";

    @Override
    public VoiceParseResult parseVoice(MultipartFile audio, String language) {
        if (audio == null || audio.isEmpty()) {
            throw BusinessException.badRequest("音频内容为空");
        }

        // 1) 语音转写
        String transcript;
        try {
            transcript = transcribe(audio.getBytes(), audio.getContentType(), audio.getOriginalFilename(), language);
        } catch (IOException e) {
            log.error("读取音频内容失败", e);
            throw BusinessException.badRequest("读取音频内容失败");
        }
        if (!StringUtils.hasText(transcript)) {
            throw BusinessException.badRequest("未能识别出语音内容，请重试或说得更清楚一些");
        }

        // 2) 抽取申请字段
        VoiceParseResult result = extractFields(transcript);
        result.setTranscript(transcript);
        return result;
    }

    /**
     * 调用语音识别模型把音频转写为文字。
     */
    @Override
    public String transcribe(byte[] audioBytes, String contentType, String filename, String language) {
        EffectiveVoiceModelSettings settings = validateAsrConfig();
        if (audioBytes == null || audioBytes.length == 0) {
            throw BusinessException.badRequest("音频内容为空");
        }
        return aiModelClient.transcribe(AiEndpoint.asrOf(settings), audioBytes,
                resolveAudioMime(contentType, filename), language, "语音识别");
    }

    private EffectiveVoiceModelSettings validateAsrConfig() {
        EffectiveVoiceModelSettings settings = resolveVoiceModelSettings();
        if (settings.getEnabled() == null || !settings.getEnabled()) {
            throw new BusinessException(BusinessException.SERVICE_UNAVAILABLE, "语音转文字功能未启用");
        }
        if (!AiEndpoint.asrOf(settings).hasUsableApiKey()) {
            throw new BusinessException(BusinessException.SERVICE_UNAVAILABLE, "语音识别 API Key 未配置，请联系管理员");
        }
        if (!StringUtils.hasText(settings.getAsrBaseUrl())) {
            throw new BusinessException(BusinessException.SERVICE_UNAVAILABLE, "语音识别服务地址未配置");
        }
        return settings;
    }

    private EffectiveVoiceModelSettings validateChatConfig() {
        EffectiveVoiceModelSettings settings = resolveVoiceModelSettings();
        if (settings.getEnabled() == null || !settings.getEnabled()) {
            throw new BusinessException(BusinessException.SERVICE_UNAVAILABLE, "语音转文字功能未启用");
        }
        if (!AiEndpoint.chatOf(settings).hasUsableApiKey()) {
            throw new BusinessException(BusinessException.SERVICE_UNAVAILABLE, "语音大模型 API Key 未配置，请联系管理员");
        }
        if (!StringUtils.hasText(settings.getChatBaseUrl())) {
            throw new BusinessException(BusinessException.SERVICE_UNAVAILABLE, "语音大模型服务地址未配置");
        }
        return settings;
    }

    private EffectiveVoiceModelSettings resolveVoiceModelSettings() {
        if (systemSettingService != null) {
            return systemSettingService.getEffectiveVoiceModelSettings();
        }

        return EffectiveVoiceModelSettings.builder()
                .enabled(miMoConfig.getEnabled())
                .provider("mimo")
                .asrBaseUrl(miMoConfig.getBaseUrl())
                .asrAuthScheme("api_key")
                .asrApiKeyHeader("api-key")
                .asrApiKey(miMoConfig.getApiKey())
                .asrModel(miMoConfig.getAsrModel())
                .chatBaseUrl(miMoConfig.getBaseUrl())
                .chatAuthScheme("api_key")
                .chatApiKeyHeader("api-key")
                .chatApiKey(miMoConfig.getApiKey())
                .chatModel(miMoConfig.getChatModel())
                .baseUrl(miMoConfig.getBaseUrl())
                .authScheme("api_key")
                .apiKeyHeader("api-key")
                .apiKey(miMoConfig.getApiKey())
                .build();
    }

    /**
     * 调用文本模型从转写文字中抽取申请字段；模型没有返回内容时降级为把转写原文放进描述。
     */
    private VoiceParseResult extractFields(String transcript) {
        EffectiveVoiceModelSettings settings = validateChatConfig();
        String content = aiModelClient.chat(
                ChatApiFormat.fromCodeOrDefault(settings.getChatFormat()),
                AiEndpoint.chatOf(settings),
                new ChatPrompt(EXTRACT_SYSTEM_PROMPT, transcript, 0.2),
                "字段抽取");
        return parseExtractedJson(content, transcript);
    }

    /**
     * 解析抽取模型返回的 JSON 字符串为申请字段。
     * 容错处理：模型可能包裹 markdown 代码块或返回非法 JSON。
     */
    private VoiceParseResult parseExtractedJson(String content, String transcript) {
        VoiceParseResult result = VoiceParseResult.builder().build();
        if (!StringUtils.hasText(content)) {
            // 抽取失败则降级：把转写原文塞进描述
            result.setDescription(transcript);
            return result;
        }

        String cleaned = stripCodeFence(content).trim();
        try {
            JSONObject json = JSON.parseObject(cleaned);
            result.setTitle(trimToNull(json.getString("title")));
            result.setDescription(trimToNull(json.getString("description")));
            result.setRemark(emptyToBlank(json.getString("remark")));
        } catch (Exception e) {
            log.warn("抽取结果非合法 JSON，降级使用原文。content={}", content);
            result.setDescription(transcript);
        }

        // 描述兜底，避免空表单
        if (!StringUtils.hasText(result.getDescription())) {
            result.setDescription(transcript);
        }
        return result;
    }

    /**
     * 去掉 markdown 代码块包裹（```json ... ```）。
     */
    private String stripCodeFence(String text) {
        String t = text.trim();
        if (t.startsWith("```")) {
            int firstNewline = t.indexOf('\n');
            if (firstNewline > 0) {
                t = t.substring(firstNewline + 1);
            }
            if (t.endsWith("```")) {
                t = t.substring(0, t.length() - 3);
            }
        }
        return t;
    }

    /**
     * 根据上传文件的 content-type / 文件名推断 MiMo 所需的 MIME 类型。
     * MiMo 仅支持 wav 与 mp3。
     */
    private String resolveAudioMime(String contentType, String filename) {
        String lowerName = filename == null ? "" : filename.toLowerCase();

        if (lowerName.endsWith(".mp3")
                || "audio/mpeg".equals(contentType) || "audio/mp3".equals(contentType)) {
            return "audio/mpeg";
        }
        if (lowerName.endsWith(".wav") || "audio/wav".equals(contentType) || "audio/x-wav".equals(contentType)) {
            return "audio/wav";
        }
        // 默认按 wav 处理（前端固定上传 16k 单声道 wav）
        return "audio/wav";
    }

    private String trimToNull(String s) {
        return StringUtils.hasText(s) ? s.trim() : null;
    }

    private String emptyToBlank(String s) {
        return s == null ? "" : s.trim();
    }
}
