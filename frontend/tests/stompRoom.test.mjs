import assert from 'node:assert/strict'
import { readFileSync } from 'node:fs'
import { test } from 'node:test'
import { runInNewContext } from 'node:vm'
import ts from 'typescript'

const source = readFileSync(new URL('../src/services/stompRoom.ts', import.meta.url), 'utf8')
const compiled = ts.transpileModule(source, {
  compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2020 },
}).outputText

test('disconnect rejects all waiters; old socket events cannot affect the new account', async () => {
  const clients = []
  let token = 'first'
  class FakeClient {
    constructor(options) { Object.assign(this, options); clients.push(this) }
    activate() { this.transport = this.webSocketFactory() }
    deactivate() { this.connected = false }
    subscribe(_destination, callback) { this.deliver = callback; return { unsubscribe() {} } }
    publish() {}
  }
  class SockJS { constructor(url) { this.url = url } }
  const exports = {}
  runInNewContext(compiled, {
    exports, require: id => id === 'sockjs-client' ? { default: SockJS } : { Client: FakeClient },
    localStorage: { getItem: () => token }, setInterval, clearInterval,
  })
  const socket = new exports.StompRoomClient('mahjong', { userQueue: true })
  const connections = [], errors = [], messages = []
  socket.setCallbacks({
    onConnectionChange: value => connections.push(value), onError: e => errors.push(e),
    onMessage: m => messages.push(m.type),
  })
  const pending = socket.connect()
  assert.equal(socket.connect(), pending)
  socket.disconnect()
  await assert.rejects(pending, /断开/)
  token = 'second'
  const next = socket.connect()
  const [old, current] = clients
  assert.match(old.transport.url, /token=first$/)
  assert.match(current.transport.url, /token=second$/)
  old.onConnect()
  old.onStompError({ headers: { message: 'old error' } })
  old.onWebSocketClose()
  assert.equal(socket.connect(), next)
  assert.deepEqual(connections, [false])
  current.connected = true
  current.onConnect()
  await next
  socket.enterRoom(12)
  const staleDelivery = current.deliver
  socket.enterRoom(13)
  staleDelivery({ body: '{"type":"stale"}' })
  current.deliver({ body: '{"type":"current"}' })
  socket.disconnect()
  current.deliver({ body: '{"type":"stale-account"}' })
  assert.deepEqual(messages, ['current'])
  assert.deepEqual(errors, [])
  assert.deepEqual(connections, [false, true, false])
})
