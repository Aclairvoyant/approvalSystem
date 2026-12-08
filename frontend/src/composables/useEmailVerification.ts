import { computed, onBeforeUnmount, reactive, watch } from 'vue'
import { showFailToast, showSuccessToast } from 'vant'
import { authAPI } from '@/services/api'
import { useCountdown } from './useCountdown'

export const EMAIL_PATTERN = /^[\w.+-]+@[\w-]+(\.[\w-]+)+$/

export function useEmailVerification(getEmail: () => string) {
  const countdown = useCountdown()
  const deadlines = new Map<string, number>()
  const pending = reactive(new Set<string>())
  const sending = computed(() => pending.has(getEmail()))
  let mounted = true
  onBeforeUnmount(() => { mounted = false })

  function showCooldown(email: string): void {
    const seconds = Math.ceil(((deadlines.get(email) ?? 0) - Date.now()) / 1000)
    if (seconds > 0) countdown.start(seconds)
    else countdown.reset()
  }
  watch(getEmail, showCooldown, { flush: 'sync' })

  async function send(): Promise<void> {
    const email = getEmail()
    if (!EMAIL_PATTERN.test(email)) {
      showFailToast(email ? '邮箱格式不正确' : '请先输入邮箱')
      return
    }
    if (pending.has(email) || (deadlines.get(email) ?? 0) > Date.now()) return
    pending.add(email)
    try {
      await authAPI.sendEmailCode(email)
      deadlines.set(email, Date.now() + 60_000)
      if (mounted && email === getEmail()) {
        showCooldown(email)
        showSuccessToast('验证码已发送')
      }
    } catch (error: any) {
      if (mounted && email === getEmail()) showFailToast(error.message || '发送失败')
    } finally {
      pending.delete(email)
    }
  }

  return { countdown, sending, send }
}
