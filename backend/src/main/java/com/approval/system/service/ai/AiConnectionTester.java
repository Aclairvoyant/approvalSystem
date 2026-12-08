package com.approval.system.service.ai;

import com.approval.system.common.exception.BusinessException;
import com.approval.system.dto.EffectiveVoiceModelSettings;
import com.approval.system.dto.VoiceModelSettingsUpdateRequest;
import com.approval.system.dto.VoiceModelTestResult;
import com.approval.system.service.ISystemSettingService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;

/**
 * 后台"测试连接"：用表单里的配置（不保存；Key 留空时用已保存的 Key）发一次很小的请求。
 * 文本模型发一句"请只回复 OK"，语音识别发一段 1 秒静音 WAV。不检查"启用"开关，方便启用前先验证。
 */
@Slf4j
@Component
public class AiConnectionTester {

    public static final String TARGET_CHAT = "chat";
    public static final String TARGET_ASR = "asr";
    static final String ASR_FORMAT_LABEL = "Chat Completions 音频输入";
    private static final String STAGE = "连接测试";
    private static final int MAX_REPLY_LENGTH = 100;
    private static final byte[] SILENT_WAV = silentWav(1000);

    @Autowired
    private ISystemSettingService systemSettingService;

    @Autowired
    private AiModelClient aiModelClient;

    public VoiceModelTestResult test(String target, VoiceModelSettingsUpdateRequest request) {
        boolean chat = TARGET_CHAT.equalsIgnoreCase(target);
        if (!chat && !TARGET_ASR.equalsIgnoreCase(target)) {
            throw BusinessException.badRequest("测试对象只能是 chat 或 asr");
        }

        EffectiveVoiceModelSettings settings = systemSettingService.previewVoiceModelSettings(request);
        AiEndpoint endpoint = chat ? AiEndpoint.chatOf(settings) : AiEndpoint.asrOf(settings);
        ChatApiFormat chatFormat = ChatApiFormat.fromCodeOrDefault(settings.getChatFormat());
        VoiceModelTestResult.VoiceModelTestResultBuilder result = VoiceModelTestResult.builder()
                .target(chat ? TARGET_CHAT : TARGET_ASR)
                .format(chat ? chatFormat.getLabel() : ASR_FORMAT_LABEL)
                .model(endpoint.model());

        String missing = missingField(endpoint);
        if (missing != null) {
            return result.success(false).message(missing).build();
        }

        long started = System.nanoTime();
        try {
            String reply;
            String message;
            if (chat) {
                reply = aiModelClient.chat(chatFormat, endpoint,
                        new ChatPrompt("你是接口连通性测试助手。", "请只回复 OK 两个字母。", null), STAGE);
                message = StringUtils.hasText(reply) ? "连接成功" : "连接成功，但模型没有返回文字";
            } else {
                reply = aiModelClient.transcribe(endpoint, SILENT_WAV, "audio/wav", "zh", STAGE);
                message = "连接成功（测试音频是静音，识别结果为空属正常）";
            }
            return result.success(true)
                    .latencyMs(elapsedMillis(started))
                    .message(message)
                    .reply(truncate(reply))
                    .build();
        } catch (AiCallException e) {
            return result.success(false)
                    .latencyMs(elapsedMillis(started))
                    .message(e.describe())
                    .build();
        }
    }

    private static String missingField(AiEndpoint endpoint) {
        if (!StringUtils.hasText(endpoint.baseUrl())) {
            return "服务地址未填写";
        }
        if (!StringUtils.hasText(endpoint.model())) {
            return "模型名称未填写";
        }
        if (!endpoint.hasUsableApiKey()) {
            return "API Key 未配置";
        }
        return null;
    }

    private static long elapsedMillis(long startedNanos) {
        return (System.nanoTime() - startedNanos) / 1_000_000;
    }

    private static String truncate(String text) {
        if (text == null) {
            return null;
        }
        String trimmed = text.trim();
        return trimmed.length() > MAX_REPLY_LENGTH ? trimmed.substring(0, MAX_REPLY_LENGTH) + "…" : trimmed;
    }

    /**
     * 16kHz、单声道、16 位 PCM 的静音 WAV
     */
    static byte[] silentWav(int millis) {
        int sampleRate = 16000;
        short channels = 1;
        short bitsPerSample = 16;
        int blockAlign = channels * bitsPerSample / 8;
        int dataLength = sampleRate * millis / 1000 * blockAlign;
        ByteBuffer buffer = ByteBuffer.allocate(44 + dataLength).order(ByteOrder.LITTLE_ENDIAN);
        buffer.put("RIFF".getBytes(StandardCharsets.US_ASCII));
        buffer.putInt(36 + dataLength);
        buffer.put("WAVE".getBytes(StandardCharsets.US_ASCII));
        buffer.put("fmt ".getBytes(StandardCharsets.US_ASCII));
        buffer.putInt(16);
        buffer.putShort((short) 1);
        buffer.putShort(channels);
        buffer.putInt(sampleRate);
        buffer.putInt(sampleRate * blockAlign);
        buffer.putShort((short) blockAlign);
        buffer.putShort(bitsPerSample);
        buffer.put("data".getBytes(StandardCharsets.US_ASCII));
        buffer.putInt(dataLength);
        return buffer.array();
    }
}
