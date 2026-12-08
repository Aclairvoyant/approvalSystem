package com.approval.system.service.ai;

import com.approval.system.common.exception.BusinessException;
import com.approval.system.dto.EffectiveVoiceModelSettings;
import com.approval.system.dto.VoiceModelSettingsUpdateRequest;
import com.approval.system.dto.VoiceModelTestResult;
import com.approval.system.service.ISystemSettingService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AiConnectionTesterTest {

    @Mock
    private ISystemSettingService systemSettingService;

    @Mock
    private AiModelClient aiModelClient;

    private AiConnectionTester tester;

    @BeforeEach
    void setUp() {
        tester = new AiConnectionTester();
        ReflectionTestUtils.setField(tester, "systemSettingService", systemSettingService);
        ReflectionTestUtils.setField(tester, "aiModelClient", aiModelClient);
    }

    @Test
    void chatTestUsesTheUnsavedFormAndReportsSuccess() {
        VoiceModelSettingsUpdateRequest form = new VoiceModelSettingsUpdateRequest();
        form.setChatFormat("openai_responses");
        when(systemSettingService.previewVoiceModelSettings(form)).thenReturn(settings("openai_responses", "sk-test"));
        when(aiModelClient.chat(eq(ChatApiFormat.OPENAI_RESPONSES), any(AiEndpoint.class), any(ChatPrompt.class), anyString()))
                .thenReturn("OK");

        VoiceModelTestResult result = tester.test("chat", form);

        assertThat(result.getSuccess()).isTrue();
        assertThat(result.getFormat()).isEqualTo("Responses API");
        assertThat(result.getModel()).isEqualTo("gpt-test");
        assertThat(result.getReply()).isEqualTo("OK");
        assertThat(result.getLatencyMs()).isNotNull();
        ArgumentCaptor<AiEndpoint> endpoint = ArgumentCaptor.forClass(AiEndpoint.class);
        verify(aiModelClient).chat(eq(ChatApiFormat.OPENAI_RESPONSES), endpoint.capture(), any(ChatPrompt.class), anyString());
        assertThat(endpoint.getValue().baseUrl()).isEqualTo("https://api.openai.com/v1");
        // 测试不保存配置
        verify(systemSettingService, never()).updateVoiceModelSettings(any(), any());
    }

    @Test
    void failureShowsHttpStatusAndProviderMessage() {
        when(systemSettingService.previewVoiceModelSettings(null)).thenReturn(settings("openai_chat", "sk-test"));
        when(aiModelClient.chat(any(), any(), any(), anyString()))
                .thenThrow(new AiCallException("连接测试", 401, "Incorrect API key provided"));

        VoiceModelTestResult result = tester.test("chat", null);

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getFormat()).isEqualTo("Chat Completions");
        assertThat(result.getMessage()).isEqualTo("HTTP 401：Incorrect API key provided");
    }

    @Test
    void missingKeyIsReportedWithoutCallingTheModel() {
        when(systemSettingService.previewVoiceModelSettings(null)).thenReturn(settings("openai_chat", "your-api-key"));

        VoiceModelTestResult result = tester.test("chat", null);

        assertThat(result.getSuccess()).isFalse();
        assertThat(result.getMessage()).isEqualTo("API Key 未配置");
        verifyNoInteractions(aiModelClient);
    }

    @Test
    void asrTestSendsOneSecondOfSilentWav() {
        when(systemSettingService.previewVoiceModelSettings(null)).thenReturn(settings("openai_chat", "sk-test"));
        when(aiModelClient.transcribe(any(AiEndpoint.class), any(byte[].class), eq("audio/wav"), eq("zh"), anyString()))
                .thenReturn("");

        VoiceModelTestResult result = tester.test("asr", null);

        assertThat(result.getSuccess()).isTrue();
        assertThat(result.getFormat()).isEqualTo(AiConnectionTester.ASR_FORMAT_LABEL);
        assertThat(result.getModel()).isEqualTo("mimo-v2.5-asr");
        ArgumentCaptor<byte[]> audio = ArgumentCaptor.forClass(byte[].class);
        verify(aiModelClient).transcribe(any(AiEndpoint.class), audio.capture(), eq("audio/wav"), eq("zh"), anyString());
        assertThat(new String(Arrays.copyOfRange(audio.getValue(), 0, 4), StandardCharsets.US_ASCII)).isEqualTo("RIFF");
        assertThat(audio.getValue()).hasSize(44 + 32000);
    }

    @Test
    void unknownTargetIsRejected() {
        assertThatThrownBy(() -> tester.test("tts", null))
                .isInstanceOf(BusinessException.class)
                .hasMessage("测试对象只能是 chat 或 asr");
        verifyNoInteractions(systemSettingService, aiModelClient);
    }

    private static EffectiveVoiceModelSettings settings(String chatFormat, String chatKey) {
        return EffectiveVoiceModelSettings.builder()
                .enabled(false)
                .asrBaseUrl("https://mimo.example/v1")
                .asrAuthScheme("api_key")
                .asrApiKeyHeader("api-key")
                .asrApiKey("asr-key")
                .asrModel("mimo-v2.5-asr")
                .chatBaseUrl("https://api.openai.com/v1")
                .chatAuthScheme("bearer")
                .chatApiKeyHeader("Authorization")
                .chatApiKey(chatKey)
                .chatModel("gpt-test")
                .chatFormat(chatFormat)
                .build();
    }
}
