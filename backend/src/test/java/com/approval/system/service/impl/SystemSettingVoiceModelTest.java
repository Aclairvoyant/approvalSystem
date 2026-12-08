package com.approval.system.service.impl;

import com.approval.system.common.exception.BusinessException;
import com.approval.system.config.MiMoConfig;
import com.approval.system.dto.EffectiveVoiceModelSettings;
import com.approval.system.dto.VoiceModelSettingsUpdateRequest;
import com.approval.system.entity.SystemSetting;
import com.approval.system.mapper.SystemSettingMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 语音/文本模型配置：接入格式的默认值、保存、校验，以及测试连接用的预览合并。
 */
@ExtendWith(MockitoExtension.class)
class SystemSettingVoiceModelTest {

    @Mock
    private SystemSettingMapper systemSettingMapper;

    private SystemSettingServiceImpl service;

    @BeforeEach
    void setUp() {
        MiMoConfig miMoConfig = new MiMoConfig();
        miMoConfig.setBaseUrl("https://mimo.example/v1");
        miMoConfig.setApiKey("yml-key");
        miMoConfig.setAsrModel("mimo-v2.5-asr");
        miMoConfig.setChatModel("mimo-v2.5");
        miMoConfig.setEnabled(true);

        service = new SystemSettingServiceImpl();
        ReflectionTestUtils.setField(service, "systemSettingMapper", systemSettingMapper);
        ReflectionTestUtils.setField(service, "miMoConfig", miMoConfig);
    }

    @Test
    void withoutSavedSettingsItFallsBackToYamlMiMoAndChatCompletions() {
        givenStored();

        EffectiveVoiceModelSettings settings = service.getEffectiveVoiceModelSettings();

        assertThat(settings.getProvider()).isEqualTo("mimo");
        assertThat(settings.getChatBaseUrl()).isEqualTo("https://mimo.example/v1");
        assertThat(settings.getChatApiKey()).isEqualTo("yml-key");
        assertThat(settings.getChatAuthScheme()).isEqualTo("api_key");
        assertThat(settings.getChatApiKeyHeader()).isEqualTo("api-key");
        assertThat(settings.getChatModel()).isEqualTo("mimo-v2.5");
        assertThat(settings.getChatFormat()).isEqualTo("openai_chat");
    }

    @Test
    void storedUnknownFormatFallsBackToChatCompletions() {
        givenStored("voice.chat.format", "gemini");

        assertThat(service.getEffectiveVoiceModelSettings().getChatFormat()).isEqualTo("openai_chat");
    }

    @Test
    void savingPersistsTheChosenFormat() {
        givenStored();
        VoiceModelSettingsUpdateRequest request = new VoiceModelSettingsUpdateRequest();
        request.setChatFormat("openai_responses");

        service.updateVoiceModelSettings(request, 1L);

        ArgumentCaptor<SystemSetting> saved = ArgumentCaptor.forClass(SystemSetting.class);
        verify(systemSettingMapper, atLeastOnce()).upsert(saved.capture());
        Map<String, String> values = saved.getAllValues().stream()
                .collect(Collectors.toMap(SystemSetting::getSettingKey, SystemSetting::getSettingValue, (a, b) -> b));
        assertThat(values).containsEntry("voice.chat.format", "openai_responses");
        // 没填 Key：不覆盖已保存的 Key
        assertThat(values).doesNotContainKeys("voice.chat.apiKey", "voice.asr.apiKey", "voice.apiKey");
    }

    @Test
    void unknownFormatIsRejectedBeforeAnythingIsSaved() {
        givenStored();
        VoiceModelSettingsUpdateRequest request = new VoiceModelSettingsUpdateRequest();
        request.setChatFormat("anthropic");

        assertThatThrownBy(() -> service.updateVoiceModelSettings(request, 1L))
                .isInstanceOf(BusinessException.class)
                .hasMessage("不支持的接入格式: anthropic");
        verify(systemSettingMapper, never()).upsert(any());
    }

    @Test
    void previewMergesTheFormWithoutSavingAndKeepsTheSavedKey() {
        givenStored("voice.chat.apiKey", "saved-chat-key", "voice.chat.format", "openai_chat");
        VoiceModelSettingsUpdateRequest request = new VoiceModelSettingsUpdateRequest();
        request.setChatFormat("openai_responses");
        request.setChatBaseUrl("https://api.openai.com/v1");
        request.setChatAuthScheme("bearer");
        request.setChatModel("gpt-test");

        EffectiveVoiceModelSettings preview = service.previewVoiceModelSettings(request);

        assertThat(preview.getChatFormat()).isEqualTo("openai_responses");
        assertThat(preview.getChatBaseUrl()).isEqualTo("https://api.openai.com/v1");
        assertThat(preview.getChatAuthScheme()).isEqualTo("bearer");
        assertThat(preview.getChatModel()).isEqualTo("gpt-test");
        assertThat(preview.getChatApiKey()).isEqualTo("saved-chat-key");
        verify(systemSettingMapper, never()).upsert(any());
    }

    @Test
    void switchingProviderResetsChatDefaultsAndRequiresANewKey() {
        givenStored("voice.provider", "openai", "voice.chat.format", "openai_responses", "voice.chat.apiKey", "openai-key");
        VoiceModelSettingsUpdateRequest request = new VoiceModelSettingsUpdateRequest();
        request.setProvider("deepseek");

        EffectiveVoiceModelSettings preview = service.previewVoiceModelSettings(request);

        assertThat(preview.getProvider()).isEqualTo("deepseek");
        assertThat(preview.getChatFormat()).isEqualTo("openai_chat");
        assertThat(preview.getChatBaseUrl()).isEqualTo("https://api.deepseek.com/v1");
        assertThat(preview.getChatModel()).isEqualTo("deepseek-chat");
        assertThat(preview.getChatAuthScheme()).isEqualTo("bearer");
        assertThat(preview.getChatApiKey()).isEmpty();
    }

    private void givenStored(String... keyValues) {
        List<SystemSetting> rows = Arrays.asList(new SystemSetting[keyValues.length / 2]);
        for (int i = 0; i < keyValues.length; i += 2) {
            rows.set(i / 2, SystemSetting.builder().settingKey(keyValues[i]).settingValue(keyValues[i + 1]).build());
        }
        when(systemSettingMapper.selectList(any())).thenReturn(rows);
    }
}
