package com.approval.system.service.impl;

import com.approval.system.common.exception.BusinessException;
import com.approval.system.dto.EffectiveVoiceModelSettings;
import com.approval.system.dto.VoiceParseResult;
import com.approval.system.service.ISystemSettingService;
import com.approval.system.service.ai.AiEndpoint;
import com.approval.system.service.ai.AiModelClient;
import com.approval.system.service.ai.ChatApiFormat;
import com.approval.system.service.ai.ChatPrompt;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.util.ReflectionTestUtils;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class VoiceApplicationServiceImplTest {

    @Mock
    private ISystemSettingService systemSettingService;

    @Mock
    private AiModelClient aiModelClient;

    private VoiceApplicationServiceImpl service;

    private final MockMultipartFile audio = new MockMultipartFile("file", "voice.wav", "audio/wav", new byte[]{1, 2, 3});

    @BeforeEach
    void setUp() {
        service = new VoiceApplicationServiceImpl();
        ReflectionTestUtils.setField(service, "systemSettingService", systemSettingService);
        ReflectionTestUtils.setField(service, "aiModelClient", aiModelClient);
    }

    @Test
    void parseVoiceUsesAsrSettingsAndTheConfiguredChatFormat() {
        when(systemSettingService.getEffectiveVoiceModelSettings()).thenReturn(settings(true, "openai_responses"));
        when(aiModelClient.transcribe(any(AiEndpoint.class), any(byte[].class), eq("audio/wav"), eq("zh"), anyString()))
                .thenReturn("明天想请假一天");
        when(aiModelClient.chat(eq(ChatApiFormat.OPENAI_RESPONSES), any(AiEndpoint.class), any(ChatPrompt.class), eq("字段抽取")))
                .thenReturn("{\"title\":\"请假\",\"description\":\"明天请假一天\",\"remark\":\"\"}");

        VoiceParseResult result = service.parseVoice(audio, "zh");

        assertThat(result.getTranscript()).isEqualTo("明天想请假一天");
        assertThat(result.getTitle()).isEqualTo("请假");
        assertThat(result.getDescription()).isEqualTo("明天请假一天");

        ArgumentCaptor<AiEndpoint> asrEndpoint = ArgumentCaptor.forClass(AiEndpoint.class);
        verify(aiModelClient).transcribe(asrEndpoint.capture(), any(byte[].class), eq("audio/wav"), eq("zh"), anyString());
        assertThat(asrEndpoint.getValue().model()).isEqualTo("mimo-v2.5-asr");

        ArgumentCaptor<AiEndpoint> chatEndpoint = ArgumentCaptor.forClass(AiEndpoint.class);
        ArgumentCaptor<ChatPrompt> prompt = ArgumentCaptor.forClass(ChatPrompt.class);
        verify(aiModelClient).chat(eq(ChatApiFormat.OPENAI_RESPONSES), chatEndpoint.capture(), prompt.capture(), eq("字段抽取"));
        assertThat(chatEndpoint.getValue().baseUrl()).isEqualTo("https://api.openai.com/v1");
        assertThat(chatEndpoint.getValue().model()).isEqualTo("gpt-test");
        assertThat(prompt.getValue().userPrompt()).isEqualTo("明天想请假一天");
    }

    @Test
    void emptyModelReplyFallsBackToTheTranscript() {
        when(systemSettingService.getEffectiveVoiceModelSettings()).thenReturn(settings(true, "openai_chat"));
        when(aiModelClient.transcribe(any(), any(), anyString(), any(), anyString())).thenReturn("明天想请假一天");
        when(aiModelClient.chat(eq(ChatApiFormat.OPENAI_CHAT), any(), any(), anyString())).thenReturn("");

        VoiceParseResult result = service.parseVoice(audio, null);

        assertThat(result.getDescription()).isEqualTo("明天想请假一天");
        assertThat(result.getTitle()).isNull();
    }

    @Test
    void disabledFeatureIsRejectedBeforeAnyModelCall() {
        when(systemSettingService.getEffectiveVoiceModelSettings()).thenReturn(settings(false, "openai_chat"));

        assertThatThrownBy(() -> service.parseVoice(audio, "zh"))
                .isInstanceOf(BusinessException.class)
                .hasMessage("语音转文字功能未启用");
        verifyNoInteractions(aiModelClient);
    }

    private static EffectiveVoiceModelSettings settings(boolean enabled, String chatFormat) {
        return EffectiveVoiceModelSettings.builder()
                .enabled(enabled)
                .asrBaseUrl("https://mimo.example/v1")
                .asrAuthScheme("api_key")
                .asrApiKeyHeader("api-key")
                .asrApiKey("asr-key")
                .asrModel("mimo-v2.5-asr")
                .chatBaseUrl("https://api.openai.com/v1")
                .chatAuthScheme("bearer")
                .chatApiKeyHeader("Authorization")
                .chatApiKey("sk-test")
                .chatModel("gpt-test")
                .chatFormat(chatFormat)
                .build();
    }
}
