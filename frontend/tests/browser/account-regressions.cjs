// Run against the local Vite dev server. All application requests are intercepted.
const { chromium } = require('playwright')
const assert = require('node:assert/strict')
const { test } = require('node:test')
const origin = process.env.FRONTEND_ORIGIN || 'http://127.0.0.1:5173'

async function inBrowser(run) {
  const browser = await chromium.launch({ executablePath: process.env.CHROME_BIN })
  try {
    const context = await browser.newContext({ viewport: { width: 390, height: 844 }, serviceWorkers: 'block' })
    await context.addInitScript(() => {
      if (localStorage.getItem('test-initialized')) return
      localStorage.setItem('test-initialized', '1')
      localStorage.setItem('token', 'test-A')
    })
    const page = await context.newPage()
    const calls = []
    const pending = []
    const pageErrors = []
    page.on('pageerror', e => pageErrors.push(e.message))
    page.setDefaultTimeout(5000)
    await context.route('**/*', async route => {
      const url = new URL(route.request().url())
      if (url.origin !== new URL(origin).origin) return route.abort()
      if (!url.pathname.startsWith('/api/')) return route.continue()
      const respond = (data, status = 200) => route.fulfill({ status, json: { code: status, data } })
      const path = url.pathname
      calls.push(path)
      if (path.endsWith('user-info')) return respond({ id: 41, role: 0, username: 'test-a' })
      if (path.endsWith('pending-requests')) return respond({ records: [{ id: 37, requesterId: 3 }], total: 1 })
      if (path.endsWith('my-relations')) return respond({ records: [], total: 0 })
      if (path.endsWith('/search-user') || path.endsWith('/send-email-code')) {
        pending.push({ url, respond, request: route.request() })
        return
      }
      if (path.endsWith('my-approvals')) {
        const current = Number(url.searchParams.get('pageNum'))
        if (current === 2 && calls.filter(p => p === path).length === 2) return respond(null, 500)
        const records = Array.from({ length: current === 1 ? 50 : 1 }, (_, i) => {
          const id = (current - 1) * 50 + i + 1
          return { id, status: 2, title: '历史审批 ' + id, applicantId: 42, approverId: 41 }
        })
        return respond({ records, total: 51 })
      }
      return respond({})
    })
    async function take() {
      await page.waitForRequest(r => /\/(search-user|send-email-code)$/.test(new URL(r.url()).pathname))
      // Playwright emits the request event just before handing it to route().
      while (!pending.length) await new Promise(resolve => setImmediate(resolve))
      return pending.shift()
    }
    await run({ page, take, calls })
    assert.deepEqual(pageErrors, [])
  } finally {
    await browser.close()
  }
}

test('pending badge and latest-only relation search', () => inBrowser(async ({ page, take }) => {
  await page.goto(origin + '/mobile/relations')
  await page.locator('.van-tabs__nav .van-badge').getByText('1', { exact: true }).or(
    page.locator('.van-tabs__nav .van-badge').filter({ hasText: /^1$/ })
  ).first().waitFor()
  await page.getByLabel('添加对象').click()
  const search = page.getByPlaceholder('对方的用户名或手机号')
  const send = page.getByRole('button', { name: '发送请求' })
  async function searchFor(keyword) {
    await search.fill(keyword)
    const held = take()
    await search.press('Enter')
    return held
  }
  await (await searchFor('alpha')).respond({ id: 101, username: 'alpha' })
  await send.waitFor()
  await search.fill('slow')
  assert.equal(await send.count(), 0)
  const slow = await searchFor('slow')
  await (await searchFor('beta')).respond({ id: 202, username: 'beta' })
  await page.getByText('@beta', { exact: true }).waitFor()
  await slow.respond({ id: 101, username: 'slow' })
  const sent = page.waitForRequest(r => r.url().includes('/relations/request/'))
  await send.click()
  assert.equal(new URL((await sent).url()).pathname, '/api/relations/request/202')
}))

test('history page retries without losing the first 50 records', () => inBrowser(async ({ page }) => {
  await page.goto(origin + '/mobile/profile')
  await page.getByText('我的审批记录', { exact: true }).click()
  await page.getByRole('button', { name: '加载更多' }).click()
  await page.getByRole('button', { name: '加载失败，点击重试' }).click()
  await page.getByText('历史审批 51', { exact: true }).waitFor()
  assert.equal(await page.locator('.history-card').count(), 51)
  assert.equal(await page.getByRole('button', { name: '加载更多' }).count(), 0)
}))

test('registration and profile keep cooldowns with the receiving mailbox', () => inBrowser(async ({ page, take }) => {
  async function verifyEmail() {
    const input = page.locator('input[type=email]')
    const send = page.getByRole('button', { name: '发送验证码' })
    await input.fill('a@example.test')
    const request = take()
    await send.click()
    const first = await request
    assert.equal(first.request.postDataJSON().email, 'a@example.test')
    await input.fill('b@example.test')
    const response = page.waitForResponse(r => r.url().endsWith('send-email-code'))
    await first.respond(null)
    await response
    assert.equal(await send.isEnabled(), true)
    await input.fill('a@example.test')
    await page.getByRole('button', { name: /秒/ }).waitFor()
  }
  await page.goto(origin + '/mobile/profile')
  await page.getByText('邮箱', { exact: true }).click()
  await verifyEmail()
  await page.evaluate(() => localStorage.removeItem('token'))
  await page.goto(origin + '/register')
  await verifyEmail()
}))

test('a late 401 only expires the account which made the request', () => inBrowser(async ({ page, take }) => {
  await page.goto(origin + '/mobile/profile')
  await page.getByText('我的审批记录', { exact: true }).waitFor()
  async function holdLookup() {
    const held = take()
    await page.evaluate(async () => {
      const { relationAPI } = await import('/src/services/api.ts')
      window.lookupDone = relationAPI.searchUser('test-user').catch(() => {})
    })
    return held
  }
  const fromA = await holdLookup()
  await page.evaluate(async () => {
    const { endSession } = await import('/src/services/session.ts')
    const { useUserStore } = await import('/src/store/modules/user.ts')
    endSession()
    useUserStore().setUserInfo({ token: 'test-B', username: 'test-b', userId: 42, role: 0 })
  })
  await fromA.respond(null, 401)
  await page.evaluate(() => window.lookupDone)
  assert.equal(await page.evaluate(() => localStorage.getItem('token')), 'test-B')
  assert.equal(new URL(page.url()).pathname, '/mobile/profile')
  await (await holdLookup()).respond(null, 401)
  await page.waitForURL('**/login?**')
  assert.equal(await page.evaluate(() => localStorage.getItem('token')), null)
}))
