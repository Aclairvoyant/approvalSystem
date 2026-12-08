import { onBeforeUnmount, ref } from 'vue'
import { showFailToast, type UploaderFileListItem } from 'vant'
import { normalizeAudioBlobToWav } from '@/utils/wavRecorder'
import { useBlobUrl } from './useBlobUrl'

/** The selected upload, playable preview and submitted WAV always change together. */
export function useVoiceAttachment() {
  const audio = useBlobUrl()
  const files = ref<UploaderFileListItem[]>([])
  const converting = ref(false)
  let selection = 0

  function clear(): void {
    selection++
    converting.value = false
    audio.clear()
    files.value = []
  }

  function setRecording(blob: Blob): void {
    clear()
    audio.set(blob)
  }

  async function read(input: UploaderFileListItem | UploaderFileListItem[]): Promise<void> {
    const item = Array.isArray(input) ? input[0] : input
    const file = item?.file
    if (!file) return
    // Vant creates an object URL even for result-type="file". Audio previews use our WAV URL.
    if (item.objectUrl) URL.revokeObjectURL(item.objectUrl)
    const current = ++selection
    audio.clear()
    if (!file.type.startsWith('audio/') && !/\.(wav|mp3|m4a|aac|mp4|webm|ogg)$/i.test(file.name)) {
      clear()
      showFailToast('请选择音频文件')
      return
    }
    converting.value = true
    try {
      const wav = await normalizeAudioBlobToWav(file)
      if (current === selection) audio.set(wav)
    } catch (error) {
      if (current !== selection) return
      clear()
      showFailToast(error instanceof Error ? error.message : '音频处理失败，请换一个文件')
    } finally {
      if (current === selection) converting.value = false
    }
  }

  onBeforeUnmount(clear)
  return { audio, files, converting, clear, read, setRecording }
}
