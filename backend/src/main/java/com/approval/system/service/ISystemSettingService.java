package com.approval.system.service;

import com.approval.system.dto.EffectiveEmailSettings;
import com.approval.system.dto.EffectiveVoiceModelSettings;
import com.approval.system.dto.EmailSettingsResponse;
import com.approval.system.dto.EmailSettingsUpdateRequest;
import com.approval.system.dto.VoiceModelSettingsResponse;
import com.approval.system.dto.VoiceModelSettingsUpdateRequest;

public interface ISystemSettingService {

    EmailSettingsResponse getEmailSettings();

    EmailSettingsResponse updateEmailSettings(EmailSettingsUpdateRequest request, Long updatedBy);

    EffectiveEmailSettings getEffectiveEmailSettings();

    VoiceModelSettingsResponse getVoiceModelSettings();

    VoiceModelSettingsResponse updateVoiceModelSettings(VoiceModelSettingsUpdateRequest request, Long updatedBy);

    EffectiveVoiceModelSettings getEffectiveVoiceModelSettings();

    /**
     * 把未保存的表单合并到当前配置上，返回保存后会生效的配置，不写库（用于后台"测试连接"）。
     * Key 留空时沿用已保存的 Key。
     */
    EffectiveVoiceModelSettings previewVoiceModelSettings(VoiceModelSettingsUpdateRequest request);
}
