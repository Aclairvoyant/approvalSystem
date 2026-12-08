<template>
  <div class="admin-page system-page">
    <div class="admin-page-header">
      <div class="admin-page-heading">
        <h1 class="admin-page-title">系统配置</h1>
        <p class="admin-page-subtitle">发件邮箱和 AI 模型的运行配置；密码和密钥只显示脱敏后的结果</p>
      </div>
      <div class="admin-page-actions">
        <a-button :loading="loading" @click="fetchConfig">
          <template #icon><icon-refresh /></template>
          刷新
        </a-button>
      </div>
    </div>

    <!-- Arco Alert 没有 message 属性，文字要放在 title 或默认插槽里 -->
    <a-alert v-if="error" class="system-alert" type="error" :title="error" show-icon>
      <template #action>
        <a-button size="mini" @click="fetchConfig">重试</a-button>
      </template>
    </a-alert>

    <a-spin class="system-spin" :loading="loading">
      <template v-if="emailSettings && voiceSettings && !error">
        <section class="admin-panel system-summary">
          <div class="summary-row">
            <span class="summary-name">发件邮箱</span>
            <span :class="emailReady ? 'state-ok' : 'state-todo'">{{ emailReady ? '可以发送' : '待完善：需要 SMTP 主机和授权码' }}</span>
          </div>
          <div class="summary-row">
            <span class="summary-name">AI 模型</span>
            <span :class="voiceReady ? 'state-ok' : 'state-todo'">{{ voiceStateText }}</span>
          </div>
        </section>

        <a-tabs v-model:active-key="activeTab" class="settings-tabs">
          <a-tab-pane key="email" title="发件邮箱">
            <section class="admin-panel admin-panel-padded settings-panel">
              <div class="settings-panel-header">
                <div>
                  <div class="settings-title">SMTP 发件账号</div>
                  <div class="settings-subtitle">用于注册验证码和审批邮件通知</div>
                </div>
                <span class="key-state tabular">授权码 {{ emailSettings.passwordMasked || '未配置' }}</span>
              </div>

              <a-form :model="emailForm" layout="vertical">
                <div class="settings-form-grid">
                  <a-form-item field="host" label="SMTP 主机">
                    <a-input v-model="emailForm.host" placeholder="smtp.example.com" allow-clear />
                  </a-form-item>
                  <a-form-item field="port" label="端口">
                    <a-input-number
                      v-model="emailForm.port"
                      :min="1"
                      :max="65535"
                      :precision="0"
                      hide-button
                    />
                  </a-form-item>
                  <a-form-item field="username" label="登录邮箱">
                    <a-input v-model="emailForm.username" placeholder="sender@example.com" allow-clear />
                  </a-form-item>
                  <a-form-item field="fromEmail" label="发件邮箱">
                    <a-input v-model="emailForm.fromEmail" placeholder="notice@example.com" allow-clear />
                  </a-form-item>
                  <a-form-item field="password" label="授权码/密码">
                    <a-input-password
                      v-model="emailForm.password"
                      :placeholder="emailPasswordPlaceholder"
                      allow-clear
                    />
                  </a-form-item>
                  <a-form-item field="sslEnabled" label="SSL">
                    <a-switch v-model="emailForm.sslEnabled" />
                  </a-form-item>
                </div>
              </a-form>

              <div class="settings-actions">
                <a-button type="primary" :loading="savingEmail" @click="saveEmailSettings">
                  保存发件邮箱
                </a-button>
              </div>
            </section>
          </a-tab-pane>

          <a-tab-pane key="voice" title="AI 模型">
            <section class="admin-panel admin-panel-padded settings-panel">
              <div class="settings-panel-header">
                <div>
                  <div class="settings-title">模型服务</div>
                  <div class="settings-subtitle">ASR 用于语音转文字；Chat 用于整理申请内容和五子棋 AI 复盘</div>
                </div>
                <div class="key-state tabular">
                  <div>ASR {{ voiceSettings.asrApiKeyMasked || '未配置' }}</div>
                  <div>已保存的 Chat Key：{{ voiceSettings.chatApiKeyMasked || '未配置' }}</div>
                </div>
              </div>

              <a-form :model="voiceForm" layout="vertical">
                <div class="settings-form-grid">
                  <a-form-item field="enabled" label="启用">
                    <a-switch v-model="voiceForm.enabled" />
                  </a-form-item>
                  <a-form-item field="provider" label="服务商">
                    <a-select v-model="voiceForm.provider" @change="handleProviderChange">
                      <a-option value="mimo">MiMo</a-option>
                      <a-option value="deepseek">DeepSeek</a-option>
                      <a-option value="openai">OpenAI</a-option>
                      <a-option value="openai_compatible">OpenAI 兼容</a-option>
                    </a-select>
                  </a-form-item>
                  <a-form-item field="asrBaseUrl" label="ASR Base URL" :extra="asrEndpointPreview">
                    <a-input v-model="voiceForm.asrBaseUrl" placeholder="https://api.example.com/v1" allow-clear />
                  </a-form-item>
                  <a-form-item field="asrAuthScheme" label="ASR 鉴权">
                    <a-select v-model="voiceForm.asrAuthScheme" @change="syncAuthHeader('asr')">
                      <a-option value="api_key">api-key Header</a-option>
                      <a-option value="bearer">Bearer Token</a-option>
                    </a-select>
                  </a-form-item>
                  <a-form-item field="asrApiKeyHeader" label="ASR Key Header">
                    <a-input
                      v-model="voiceForm.asrApiKeyHeader"
                      placeholder="api-key"
                      :disabled="voiceForm.asrAuthScheme === 'bearer'"
                      allow-clear
                    />
                  </a-form-item>
                  <a-form-item field="asrApiKey" label="ASR API Key">
                    <a-input-password
                      v-model="voiceForm.asrApiKey"
                      :placeholder="asrApiKeyPlaceholder"
                      allow-clear
                    />
                  </a-form-item>
                  <a-form-item field="asrModel" label="ASR 模型">
                    <a-input v-model="voiceForm.asrModel" placeholder="mimo-v2.5-asr" allow-clear />
                  </a-form-item>
                  <a-form-item field="chatFormat" label="Chat 接入格式">
                    <a-select v-model="voiceForm.chatFormat">
                      <a-option v-for="option in chatFormatOptions" :key="option.value" :value="option.value">
                        {{ option.label }}
                      </a-option>
                    </a-select>
                  </a-form-item>
                  <a-form-item field="chatBaseUrl" label="Chat Base URL" :extra="chatEndpointPreview">
                    <a-input v-model="voiceForm.chatBaseUrl" placeholder="https://api.deepseek.com/v1" allow-clear />
                  </a-form-item>
                  <a-form-item field="chatAuthScheme" label="Chat 鉴权">
                    <a-select v-model="voiceForm.chatAuthScheme" @change="syncAuthHeader('chat')">
                      <a-option value="api_key">api-key Header</a-option>
                      <a-option value="bearer">Bearer Token</a-option>
                    </a-select>
                  </a-form-item>
                  <a-form-item field="chatApiKeyHeader" label="Chat Key Header">
                    <a-input
                      v-model="voiceForm.chatApiKeyHeader"
                      placeholder="Authorization"
                      :disabled="voiceForm.chatAuthScheme === 'bearer'"
                      allow-clear
                    />
                  </a-form-item>
                  <a-form-item field="chatApiKey" label="Chat API Key">
                    <a-input-password
                      v-model="voiceForm.chatApiKey"
                      :placeholder="chatApiKeyPlaceholder"
                      allow-clear
                    />
                  </a-form-item>
                  <a-form-item field="chatModel" label="Chat 模型">
                    <a-input v-model="voiceForm.chatModel" :placeholder="chatModelPlaceholder" allow-clear />
                  </a-form-item>
                </div>
              </a-form>

              <p class="security-note">
                {{ providerChanged ? '更换服务商不会沿用上一家的 Chat 密钥。' : '不更换服务商时，密钥留空会保留已保存的值。' }}语音识别使用 Chat Completions 音频输入格式（MiMo ASR）。
                「测试」用的是表单里尚未保存的配置。
              </p>

              <div v-if="voiceTestResults.length" class="test-results">
                <a-alert
                  v-for="result in voiceTestResults"
                  :key="result.target"
                  :type="result.success ? 'success' : 'error'"
                  :title="testResultTitle(result)"
                  show-icon
                >
                  {{ result.message }}<template v-if="result.reply">；回复：{{ result.reply }}</template>
                </a-alert>
              </div>

              <div class="settings-actions">
                <a-button :loading="testing.asr" @click="testVoiceSettings('asr')">测试语音识别</a-button>
                <a-button :loading="testing.chat" @click="testVoiceSettings('chat')">测试 Chat 模型</a-button>
                <a-button type="primary" :loading="savingVoice" @click="saveVoiceSettings">
                  保存 AI 模型
                </a-button>
              </div>
            </section>
          </a-tab-pane>
        </a-tabs>
      </template>

      <div v-else-if="!loading && !error" class="admin-empty-state">
        暂无系统配置数据
      </div>
    </a-spin>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, reactive, ref, watch } from 'vue'
import { Message } from '@arco-design/web-vue'
import {
  adminAPI,
  type EmailSettingsResponse,
  type EmailSettingsUpdateRequest,
  type VoiceModelSettingsResponse,
  type VoiceModelSettingsUpdateRequest,
  type VoiceModelTestResult
} from '@/services/api'
import { IconRefresh } from '@arco-design/web-vue/es/icon'

const activeTab = ref('email')
const loading = ref(false)
const savingEmail = ref(false)
const savingVoice = ref(false)
const error = ref('')

const emailSettings = ref<EmailSettingsResponse | null>(null)
const voiceSettings = ref<VoiceModelSettingsResponse | null>(null)

const emailForm = reactive<EmailSettingsUpdateRequest>({
  host: '',
  port: 465,
  username: '',
  fromEmail: '',
  password: '',
  sslEnabled: true
})

const voiceForm = reactive<VoiceModelSettingsUpdateRequest>({
  enabled: true,
  provider: 'mimo',
  asrBaseUrl: '',
  asrAuthScheme: 'api_key',
  asrApiKeyHeader: 'api-key',
  asrApiKey: '',
  asrModel: '',
  chatBaseUrl: '',
  chatAuthScheme: 'api_key',
  chatApiKeyHeader: 'api-key',
  chatApiKey: '',
  chatModel: '',
  chatFormat: 'openai_chat'
})

type TestTarget = 'asr' | 'chat'

const chatFormatOptions = [
  { value: 'openai_chat', label: 'Chat Completions（/chat/completions）', path: '/chat/completions' },
  { value: 'openai_responses', label: 'Responses API（/responses）', path: '/responses' }
]

const testing = reactive<Record<TestTarget, boolean>>({ asr: false, chat: false })
const testResults = reactive<Partial<Record<TestTarget, VoiceModelTestResult>>>({})

const providerDefaults: Record<string, Partial<VoiceModelSettingsUpdateRequest>> = {
  mimo: {
    asrBaseUrl: 'https://token-plan-cn.xiaomimimo.com/v1',
    asrAuthScheme: 'api_key',
    asrApiKeyHeader: 'api-key',
    asrModel: 'mimo-v2.5-asr',
    chatBaseUrl: 'https://token-plan-cn.xiaomimimo.com/v1',
    chatAuthScheme: 'api_key',
    chatApiKeyHeader: 'api-key',
    chatModel: 'mimo-v2.5',
    chatFormat: 'openai_chat'
  },
  deepseek: {
    chatBaseUrl: 'https://api.deepseek.com/v1',
    chatAuthScheme: 'bearer',
    chatApiKeyHeader: 'Authorization',
    chatModel: 'deepseek-chat',
    chatFormat: 'openai_chat'
  },
  openai: {
    chatBaseUrl: 'https://api.openai.com/v1',
    chatAuthScheme: 'bearer',
    chatApiKeyHeader: 'Authorization',
    // 不预设模型名，避免填入过时的型号
    chatModel: '',
    chatFormat: 'openai_responses'
  },
  openai_compatible: {
    chatAuthScheme: 'bearer',
    chatApiKeyHeader: 'Authorization',
    chatFormat: 'openai_chat'
  }
}

// 与后端 AiEndpoint.url 一致：去掉末尾的 /，已经是完整地址时不再重复拼接
const endpointPreview = (baseUrl: string | undefined, path: string): string => {
  const base = (baseUrl || '').trim().replace(/\/+$/, '')
  if (!base) return ''
  return `请求地址：${base.endsWith(path) ? base : base + path}`
}

const asrEndpointPreview = computed(() => endpointPreview(voiceForm.asrBaseUrl, '/chat/completions'))

const chatEndpointPreview = computed(() => {
  const option = chatFormatOptions.find((item) => item.value === voiceForm.chatFormat) || chatFormatOptions[0]
  return endpointPreview(voiceForm.chatBaseUrl, option.path)
})

const chatModelPlaceholder = computed(() => {
  if (voiceForm.provider === 'mimo') return 'mimo-v2.5'
  if (voiceForm.provider === 'deepseek') return 'deepseek-chat'
  return '填写模型名称'
})

const voiceTestResults = computed(() =>
  (['asr', 'chat'] as TestTarget[])
    .map((target) => testResults[target])
    .filter((result): result is VoiceModelTestResult => Boolean(result))
)

const testResultTitle = (result: VoiceModelTestResult): string => {
  const parts = [
    result.target === 'asr' ? '语音识别' : 'Chat 模型',
    result.format,
    result.model,
    result.latencyMs != null ? `${result.latencyMs} ms` : ''
  ]
  return parts.filter(Boolean).join(' · ')
}

const emailReady = computed(() => Boolean(emailSettings.value?.passwordConfigured && emailSettings.value?.host))
const voiceReady = computed(() => Boolean(
  voiceSettings.value?.enabled &&
  voiceSettings.value?.asrApiKeyConfigured &&
  voiceSettings.value?.chatApiKeyConfigured &&
  voiceSettings.value?.asrBaseUrl &&
  voiceSettings.value?.chatBaseUrl
))

const voiceStateText = computed(() => {
  if (voiceReady.value) return '可以使用'
  if (!voiceSettings.value?.enabled) return '已停用'
  return '待完善：需要 ASR 和 Chat 的地址与密钥'
})

const normalizeEmail = (value?: string): string => (value || '').trim().toLowerCase()

const emailUsernameChanged = computed(() => {
  if (!emailSettings.value) return false
  return normalizeEmail(emailForm.username) !== normalizeEmail(emailSettings.value.username)
})

const emailPasswordPlaceholder = computed(() => {
  if (emailUsernameChanged.value) {
    return '更换邮箱时必须输入新的 SMTP 授权码'
  }
  return emailSettings.value?.passwordConfigured
    ? `保留当前 ${emailSettings.value.passwordMasked || '已配置密码'}`
    : '输入 SMTP 授权码/应用专用密码'
})

const asrApiKeyPlaceholder = computed(() => {
  return voiceSettings.value?.asrApiKeyConfigured
    ? `保留当前 ${voiceSettings.value.asrApiKeyMasked || '已配置 ASR Key'}`
    : '输入 ASR API Key'
})

const providerChanged = computed(() => Boolean(voiceSettings.value && voiceForm.provider !== (voiceSettings.value.provider || 'mimo')))
const chatApiKeyPlaceholder = computed(() => {
  if (providerChanged.value) {
    return voiceForm.provider === 'mimo' ? '输入 MiMo Key，或使用 MiMo 默认密钥（如已配置）' : '请填写新服务商的 Chat API Key'
  }
  return voiceSettings.value?.chatApiKeyConfigured
    ? `保留当前 ${voiceSettings.value.chatApiKeyMasked || '已配置 Chat Key'}`
    : '输入 Chat API Key'
})

const applyEmailSettings = (settings: EmailSettingsResponse): void => {
  emailSettings.value = settings
  emailForm.host = settings.host || ''
  emailForm.port = settings.port || 465
  emailForm.username = settings.username || ''
  emailForm.fromEmail = settings.fromEmail || settings.username || ''
  emailForm.password = ''
  emailForm.sslEnabled = settings.sslEnabled ?? true
}

const applyVoiceSettings = (settings: VoiceModelSettingsResponse): void => {
  invalidateTest('asr')
  invalidateTest('chat')
  voiceSettings.value = settings
  voiceForm.enabled = settings.enabled ?? true
  voiceForm.provider = settings.provider || 'mimo'
  voiceForm.asrBaseUrl = settings.asrBaseUrl || settings.baseUrl || ''
  voiceForm.asrAuthScheme = settings.asrAuthScheme || settings.authScheme || 'api_key'
  voiceForm.asrApiKeyHeader = settings.asrApiKeyHeader || settings.apiKeyHeader || (voiceForm.asrAuthScheme === 'bearer' ? 'Authorization' : 'api-key')
  voiceForm.asrApiKey = ''
  voiceForm.asrModel = settings.asrModel || ''
  voiceForm.chatBaseUrl = settings.chatBaseUrl || settings.baseUrl || ''
  voiceForm.chatAuthScheme = settings.chatAuthScheme || settings.authScheme || 'api_key'
  voiceForm.chatApiKeyHeader = settings.chatApiKeyHeader || settings.apiKeyHeader || (voiceForm.chatAuthScheme === 'bearer' ? 'Authorization' : 'api-key')
  voiceForm.chatApiKey = ''
  voiceForm.chatModel = settings.chatModel || ''
  voiceForm.chatFormat = settings.chatFormat || 'openai_chat'
}

const fetchConfig = async (): Promise<void> => {
  loading.value = true
  error.value = ''

  try {
    const [email, voice] = await Promise.all([
      adminAPI.getEmailSettings(),
      adminAPI.getVoiceSettings()
    ])
    applyEmailSettings(email)
    applyVoiceSettings(voice)
  } catch (err: any) {
    error.value = err.message || '获取系统配置失败'
    Message.error(error.value)
  } finally {
    loading.value = false
  }
}

const saveEmailSettings = async (): Promise<void> => {
  savingEmail.value = true

  try {
    const password = emailForm.password?.trim()
    if (emailUsernameChanged.value && !password) {
      Message.warning('更换登录邮箱时必须填写新的 SMTP 授权码/应用专用密码')
      return
    }
    const payload: EmailSettingsUpdateRequest = {
      ...emailForm,
      password: password || undefined
    }
    const response = await adminAPI.updateEmailSettings(payload)
    applyEmailSettings(response)
    Message.success('发件邮箱已保存')
  } catch (err: any) {
    Message.error(err.message || '保存发件邮箱失败')
  } finally {
    savingEmail.value = false
  }
}

const buildVoicePayload = (): VoiceModelSettingsUpdateRequest => ({
  ...voiceForm,
  asrApiKey: voiceForm.asrApiKey?.trim() || undefined,
  chatApiKey: voiceForm.chatApiKey?.trim() || undefined
})

const checkTarget = (target: TestTarget): boolean => {
  if (!voiceForm[`${target}Model`]?.trim()) {
    Message.warning(target === 'asr' ? '请填写 ASR 模型' : '请填写 Chat 模型')
    return false
  }
  if (target === 'chat' && providerChanged.value && voiceForm.provider !== 'mimo' && !voiceForm.chatApiKey?.trim()) {
    Message.warning('更换服务商时，请填写新服务商的 Chat API Key')
    return false
  }
  return true
}

const saveVoiceSettings = async (): Promise<void> => {
  if (!checkTarget('asr') || !checkTarget('chat')) return
  savingVoice.value = true

  try {
    const response = await adminAPI.updateVoiceSettings(buildVoicePayload())
    applyVoiceSettings(response)
    Message.success('AI 模型配置已保存')
  } catch (err: any) {
    Message.error(err.message || '保存 AI 模型配置失败')
  } finally {
    savingVoice.value = false
  }
}

// 只发送本次测试用到的字段；另一项未填完的配置不参与预览校验。
const testPayloads = {
  asr: computed<VoiceModelSettingsUpdateRequest>(() => ({
    asrBaseUrl: voiceForm.asrBaseUrl,
    asrAuthScheme: voiceForm.asrAuthScheme,
    asrApiKeyHeader: voiceForm.asrApiKeyHeader,
    asrApiKey: voiceForm.asrApiKey?.trim() || undefined,
    asrModel: voiceForm.asrModel
  })),
  chat: computed<VoiceModelSettingsUpdateRequest>(() => ({
    provider: voiceForm.provider,
    chatFormat: voiceForm.chatFormat,
    chatBaseUrl: voiceForm.chatBaseUrl,
    chatAuthScheme: voiceForm.chatAuthScheme,
    chatApiKeyHeader: voiceForm.chatApiKeyHeader,
    chatApiKey: voiceForm.chatApiKey?.trim() || undefined,
    chatModel: voiceForm.chatModel
  }))
}
const testVersion: Record<TestTarget, number> = { asr: 0, chat: 0 }
const invalidateTest = (target: TestTarget): void => {
  ++testVersion[target]
  testing[target] = false
  delete testResults[target]
}
watch(testPayloads.asr, () => invalidateTest('asr'), { flush: 'sync' })
watch(testPayloads.chat, () => invalidateTest('chat'), { flush: 'sync' })

const testVoiceSettings = async (target: TestTarget): Promise<void> => {
  if (!checkTarget(target)) return
  const version = ++testVersion[target]
  testing[target] = true
  delete testResults[target]

  try {
    const result = await adminAPI.testVoiceSettings(target, testPayloads[target].value)
    if (version === testVersion[target]) testResults[target] = result
  } catch (err: any) {
    if (version === testVersion[target]) testResults[target] = { success: false, target, message: err.message || '测试失败' }
  } finally {
    if (version === testVersion[target]) testing[target] = false
  }
}

const handleProviderChange = (value: unknown): void => {
  const provider = String(value)
  const defaults = providerDefaults[provider]
  if (!defaults) return

  Object.assign(voiceForm, {
    ...defaults,
    provider,
    ...(defaults.asrBaseUrl && defaults.asrBaseUrl !== voiceForm.asrBaseUrl ? { asrApiKey: '' } : {}),
    chatApiKey: ''
  })
}

const syncAuthHeader = (target: 'asr' | 'chat'): void => {
  if (target === 'asr') {
    voiceForm.asrApiKeyHeader = voiceForm.asrAuthScheme === 'bearer' ? 'Authorization' : 'api-key'
    return
  }

  voiceForm.chatApiKeyHeader = voiceForm.chatAuthScheme === 'bearer' ? 'Authorization' : 'api-key'
}

onMounted(() => {
  fetchConfig()
})
</script>

<style scoped>
.system-alert {
  margin-bottom: 16px;
}

.system-spin {
  display: block;
  min-height: 220px;
}

.system-summary {
  margin-bottom: 16px;
}

.summary-row {
  display: flex;
  align-items: baseline;
  gap: 16px;
  padding: 12px 20px;
  font-size: 14px;
}

.summary-row + .summary-row {
  border-top: 1px solid var(--admin-border);
}

.summary-name {
  flex: 0 0 96px;
  color: var(--admin-text-muted);
}

.state-ok {
  color: var(--ok-ink);
  font-weight: 500;
}

.state-todo {
  color: var(--admin-text);
  font-weight: 500;
}

.settings-tabs :deep(.arco-tabs-content) {
  padding-top: 8px;
}

.settings-panel {
  margin-bottom: 16px;
}

.settings-panel-header {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
  margin-bottom: 18px;
}

.settings-title {
  color: var(--admin-text);
  font-size: 15px;
  font-weight: 600;
}

.settings-subtitle {
  margin-top: 4px;
  color: var(--admin-text-muted);
  font-size: 13px;
}

.key-state {
  color: var(--admin-text-muted);
  font-family: var(--font-mono);
  font-size: 12px;
  line-height: 1.6;
  text-align: right;
}

.settings-form-grid {
  display: grid;
  grid-template-columns: repeat(2, minmax(0, 1fr));
  gap: 4px 16px;
}

.security-note {
  color: var(--admin-text-muted);
  font-size: 13px;
  line-height: 1.5;
}

.settings-actions {
  display: flex;
  flex-wrap: wrap;
  justify-content: flex-end;
  gap: 8px;
  margin-top: 18px;
}

.test-results {
  display: grid;
  gap: 8px;
  margin-top: 12px;
}

@media (max-width: 768px) {
  .summary-row {
    flex-direction: column;
    gap: 2px;
    padding: 12px 16px;
  }

  .summary-name {
    flex-basis: auto;
  }

  .settings-panel-header {
    flex-direction: column;
  }

  .key-state {
    text-align: left;
  }

  .settings-form-grid {
    grid-template-columns: 1fr;
  }

  .settings-actions {
    flex-direction: column;
  }

  .settings-actions .arco-btn {
    width: 100%;
  }
}
</style>
