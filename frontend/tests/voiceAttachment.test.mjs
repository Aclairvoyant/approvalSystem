import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import test from 'node:test'
import vm from 'node:vm'
import ts from 'typescript'
import { createSSRApp, ref } from 'vue'
import { renderToString } from 'vue/server-renderer'

const source = readFileSync(new URL('../src/composables/useVoiceAttachment.ts', import.meta.url), 'utf8')
const { outputText } = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
})

async function fixture() {
  const pending = []
  const errors = []
  const blob = ref(null)
  const modules = {
    vue: await import('vue'),
    vant: { showFailToast: message => errors.push(message) },
    './useBlobUrl': { useBlobUrl: () => ({
      blob, clear: () => { blob.value = null }, set: value => { blob.value = value },
    }) },
    '@/utils/wavRecorder': {
      normalizeAudioBlobToWav: () => new Promise((resolve, reject) => pending.push({ resolve, reject })),
    },
  }
  const exports = {}
  vm.runInNewContext(outputText, { exports, require: name => modules[name] })
  let state
  await renderToString(createSSRApp({
    setup() { state = exports.useVoiceAttachment(); return () => null },
  }))
  function select(name) {
    const item = { file: { name, type: 'audio/wav' } }
    state.files.value = [item]
    return state.read(item)
  }
  return { state, select, pending, errors }
}

test('clearing or replacing a selection ignores its late WAV without unlocking the new selection', async () => {
  const { state, select, pending } = await fixture()
  const first = select('old.wav')
  state.clear()
  const second = select('new.wav')
  pending[0].resolve('old audio')
  await first
  assert.equal(state.audio.blob.value, null)
  assert.equal(state.converting.value, true)
  pending[1].resolve('new audio')
  await second
  assert.equal(state.audio.blob.value, 'new audio')
  assert.equal(state.converting.value, false)
})

test('a failed replacement clears the previous recording and frees the upload slot', async () => {
  const { state, select, pending, errors } = await fixture()
  state.setRecording('recording')
  const failed = select('broken.wav')
  assert.equal(state.audio.blob.value, null)
  pending[0].reject(new Error('decode failed'))
  await failed
  assert.equal(state.files.value.length, 0)
  assert.equal(state.converting.value, false)
  assert.equal(errors.length, 1)
  const retry = select('again.wav')
  pending[1].resolve('recovered audio')
  await retry
  assert.equal(state.audio.blob.value, 'recovered audio')
})
