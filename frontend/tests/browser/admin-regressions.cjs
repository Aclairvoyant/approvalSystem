// 在本地 Vite 启动后运行：NODE_PATH=<含 playwright 的 node_modules> node --test tests/browser/admin-regressions.cjs
// 默认使用 Playwright Chromium；可用 CHROME_BIN 指定已有的 Chrome。
const { chromium } = require('playwright');
const assert = require('node:assert/strict');
const test = require('node:test');
const baseURL = process.env.FRONTEND_ORIGIN || 'http://127.0.0.1:5173';
test('后台申请、通知和模型配置在请求交错时使用正确的记录', async () => {
  const browser = await chromium.launch({executablePath:process.env.CHROME_BIN,headless:true});
  try {
    const ctx = await browser.newContext({viewport:{width:1440,height:1000},serviceWorkers:'block'});
    await ctx.addInitScript(() => {localStorage.setItem('token','synthetic-admin');localStorage.setItem('role','1')});
    const page = await ctx.newPage();
    page.setDefaultTimeout(6000);
    const pageErrors=[]; page.on('pageerror',e => pageErrors.push(String(e)));
    const held = {}, posts = [], writes = [], unexpected = [];
    const ok=(r,data) => r.fulfill({json:{code:200,data}});
    const app=(id,status)=>({id,status,title:'Case '+id,approverId:1,applicantId:2});
    const voice={enabled:true,provider:'mimo',asrModel:'asr-alpha',asrApiKeyConfigured:true,asrApiKeyMasked:'***ASR',asrBaseUrl:'https://test.invalid/v1',chatBaseUrl:'https://test.invalid/v1',chatApiKeyConfigured:true,chatApiKeyMasked:'***CHAT',chatModel:'chat-alpha',chatFormat:'openai_chat'};
    await ctx.route('**/*',async r=>{
      const u=new URL(r.request().url()), p=u.pathname, q=u.searchParams;
      if(u.origin!==new URL(baseURL).origin)return r.abort();
      if(!p.startsWith('/api/'))return r.continue();
      if(p==='/api/auth/user-info')return ok(r,{id:1,role:1,username:'test'});
      if(p==='/api/admin/applications'){
        if(q.get('status')==='1') {held.app=r;return;}
        const arr=q.get('status')==='2'?[app(102,2)]:[app(101,1),app(102,2)];
        return ok(r,{records:arr,total:arr.length})
      }
      if(p==='/api/operation-logs/timeline/101'){held.detail=r;return;}
      if(p==='/api/operation-logs/timeline/102')return ok(r,[{id:2,operatorName:'Current timeline'}]);
      if(p==='/api/admin/notifications'){
        if(q.get('notifyType')==='1' && !q.has('sendStatus')){held.notify=r;return;}
        return ok(r,{records:[{id:7,notifyTitle:q.has('sendStatus')?'Latest notification':'Initial notification',notifyType:1,sendStatus:2}],total:1})
      }
      if(p==='/api/admin/settings/email')return ok(r,{host:'smtp.test.invalid',passwordConfigured:true});
      if(p==='/api/admin/settings/voice' && r.request().method()==='GET')return ok(r,voice);
      if(p==='/api/admin/settings/voice' && r.request().method()==='PUT'){const data=r.request().postDataJSON();writes.push(data);return ok(r,{...voice,...data})}
      if(p==='/api/admin/settings/voice/test'){
        const t=q.get('target'), data=r.request().postDataJSON();posts.push({t,data});
        if(data.chatModel==='delay'){held.test=r;return}
        return ok(r,{success:true,target:t,model:data[t+'Model'],message:t+' current'})
      }
      unexpected.push(p);return r.abort();
    });
    async function resume(key, data) {assert.ok(held[key],key);const u=held[key].request().url(), finished=page.waitForResponse(r=>r.url()===u);await ok(held[key],data);await finished;await page.evaluate(()=>new Promise(r=>requestAnimationFrame(()=>requestAnimationFrame(r))));}
    async function option(root, label){await root.click();await page.locator('.arco-select-option:visible').filter({hasText:new RegExp('^'+label+'$')}).click()}
    const sel=page.locator('.admin-page-header .arco-select-view');
    const tr=page.locator('.arco-table-tr:visible');
    await page.goto(baseURL+'/admin/applications');
    await tr.filter({hasText:'Case 101'}).getByRole('button',{name:'详情'}).click();
    await page.locator('.arco-modal-close-btn:visible').click();
    await tr.filter({hasText:'Case 102'}).getByRole('button',{name:'详情'}).click();
    await page.getByText('Current timeline',{exact:true}).waitFor();
    await resume('detail',[{id:1,operatorName:'Old timeline'}]);
    assert.match(await page.locator('.arco-modal:visible').innerText(),/Current timeline/);
    assert.doesNotMatch(await page.locator('.arco-modal:visible').innerText(),/Old timeline/);
    await page.locator('.arco-modal-close-btn:visible').click();
    await option(sel,'待审批'); await option(sel,'已通过');
    await tr.filter({hasText:'Case 102'}).waitFor();
    await resume('app',{records:[app(101,1)],total:1});
    assert.equal(await tr.filter({hasText:'Case 101'}).count(),0);
    assert.equal(await tr.getByRole('button',{name:'批准'}).count(),0);
    await page.goto(baseURL+'/admin/notifications');
    await tr.filter({hasText:'Initial notification'}).waitFor();
    await option(sel.nth(0),'短信'); await option(sel.nth(1),'已发送');
    await tr.filter({hasText:'Latest notification'}).waitFor();
    await resume('notify',{records:[{id:8,notifyTitle:'Old notification'}],total:1});
    assert.equal(await tr.filter({hasText:'Latest notification'}).count(),1);
    await page.goto(baseURL+'/admin/system');
    await page.locator('.arco-tabs-tab').filter({hasText:'AI 模型'}).click();
    const field=s=>page.locator('#'+({'ASR API Key':'asrApiKey','Chat API Key':'chatApiKey','Chat 模型':'chatModel','ASR 模型':'asrModel','服务商':'provider'})[s]);
    const input=s=>field(s).locator('input');
    const btn=s=>page.getByRole('button',{name:s,exact:true});
    await input('ASR API Key').fill('synthetic-asr');
    await option(field('服务商').locator('.arco-select-view'),'OpenAI');
    assert.equal(await input('ASR API Key').inputValue(),'synthetic-asr');
    assert.match(await input('Chat API Key').getAttribute('placeholder'),/请填写新服务商/);
    assert.equal(await input('Chat 模型').inputValue(),'');
    await btn('测试语音识别').click();
    await page.getByText('asr current',{exact:true}).waitFor();
    assert.deepEqual(Object.keys(posts[0].data).filter(k=>k.startsWith('chat')),[]);
    await input('Chat 模型').fill('draft');
    await btn('保存 AI 模型').click();
    await page.getByText('更换服务商时，请填写新服务商的 Chat API Key').waitFor();
    assert.equal(writes.length,0);
    await input('Chat API Key').fill('synthetic-chat');
    await input('ASR 模型').fill('');
    await btn('测试 Chat 模型').click();
    await page.getByText('chat current',{exact:true}).waitFor();
    assert.deepEqual(Object.keys(posts[1].data).filter(k=>k.startsWith('asr')),[]);
    await input('Chat 模型').fill('delay');
    assert.equal(await page.getByText('chat current',{exact:true}).count(),0);
    await btn('测试 Chat 模型').click();
    await input('Chat 模型').fill('final');
    await btn('测试 Chat 模型').click();
    await page.getByText('chat current',{exact:true}).waitFor();
    await resume('test',{success:true,target:'chat',model:'delay',message:'stale result'});
    assert.equal(await page.getByText('stale result',{exact:true}).count(),0);
    assert.match(await page.locator('.test-results').innerText(),/final/);
    await btn('保存 AI 模型').click();
    await page.getByText('请填写 ASR 模型',{exact:true}).waitFor();
    assert.equal(writes.length,0);
    await input('ASR 模型').fill('valid-asr');
    await btn('保存 AI 模型').click();
    await page.getByText('AI 模型配置已保存').waitFor();
    assert.equal(writes.length,1);
    assert.equal(writes[0].provider,'openai');
    assert.equal(writes[0].chatApiKey,'synthetic-chat');
    assert.deepEqual(unexpected,[]);assert.deepEqual(pageErrors,[]);
  }finally{await browser.close()}
});
