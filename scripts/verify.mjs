import assert from 'node:assert/strict';
import { readFile, writeFile } from 'node:fs/promises';
import { randomUUID } from 'node:crypto';

const config = JSON.parse((await readFile(new URL('../.runtime/local.json', import.meta.url), 'utf8')).replace(/^\uFEFF/, ''));
const urls = { shop: 'http://127.0.0.1:8101', ads: 'http://127.0.0.1:8102', news: 'http://127.0.0.1:8103', video: 'http://127.0.0.1:8104' };
const partnerOrigin = 'http://127.0.0.1:8202';
const report = [];
const wait = (ms) => new Promise(resolve => setTimeout(resolve, ms));

async function check(label, task) {
  const detail = await task();
  report.push({ name: label, detail: detail ?? null });
  console.log(`PASS ${label}`);
}

function browser(origin, csrfPath = '/api/csrf') {
  const cookies = new Map();
  async function request(path, options = {}) {
    const headers = new Headers(options.headers);
    if (cookies.size) headers.set('cookie', [...cookies].map(([k, v]) => `${k}=${v}`).join('; '));
    const response = await fetch(origin + path, { ...options, headers, redirect: 'manual', signal: AbortSignal.timeout(7500) });
    for (const cookie of response.headers.getSetCookie()) {
      const [entry] = cookie.split(';');
      const index = entry.indexOf('=');
      cookies.set(entry.slice(0,index), entry.slice(index+1));
    }
    return response;
  }
  async function change(path, value, form = false, method = 'POST') {
    const {token, headerName} = await json(await request(csrfPath));
    return request(path, { method, headers: { [headerName]: token, 'content-type': form ? 'application/x-www-form-urlencoded' : 'application/json' },
      body: form ? new URLSearchParams(value) : JSON.stringify(value) });
  }
  return { request, change };
}

async function expected(response, status) {
  assert.equal(response.status, status, `${response.url}: ${response.status === status ? '' : await response.text()}`);
  return response;
}

async function json(response, status = 200) { return (await expected(response, status)).json(); }

async function until(read, done) {
  for (let i=0;i<35;i++) { const value=await read(); if (done(value)) return value; await wait(400); }
  assert.fail('Expected result not reached before timeout');
}

const admin=browser(urls.ads);
const advertiser=browser(urls.ads);
const merchant=browser(urls.shop);
const publisher=browser(urls.ads);
const news=browser(urls.news,'/api/auth/csrf');
const video=browser(urls.video);
const token = { shop: config.shopToken, news: config.newsToken, video: config.videoToken };
const callPartner = (role, path, data) => fetch(`${partnerOrigin}/partner/v1${path}`, {
  method: 'POST', headers:{authorization:`Bearer ${token[role]}`,'content-type':'application/json'}, body:JSON.stringify(data),
});

async function login(client, path, username) {
  await expected(await client.change(path,{username,password:config.uiPassword},true),204);
}

const titleSuffix = '验收 ' + randomUUID().slice(0,8);
const fixtureCampaigns = new Set();
const productNames = { 'trekking-pole': '轻量登山杖', 'water-bottle': '户外保温水壶', earbuds: '无线耳机' };
async function create(product, type, amount, { activate = true } = {}) {
  const assetUrl = type === 'IMAGE'
    ? `${urls.shop}/media/${product === 'water-bottle' ? 'water-bottle' : 'trekking-pole'}.webp`
    : `${urls.video}/media/${product === 'trekking-pole' ? 'ad-pole' : 'ad-bottle'}.webm`;
  const draftResponse=await merchant.change('/api/merchant/campaigns', {
    productId:product, title:`${productNames[product]} · ${titleSuffix}`, creativeType:type, assetUrl,
    landingUrl:`${urls.shop}/products/${product}`, budgetCents:amount,
    startsAt:new Date(Date.now()-60_000).toISOString(), endsAt:new Date(Date.now()+86_400_000).toISOString(),
  });
  assert.ok(draftResponse.ok, await draftResponse.clone().text());
  const draft=await draftResponse.json();
  const request=`/api/merchant/campaigns/${draft.submissionId}`;
  const submissionResponse=await merchant.change(`${request}/submit`,{});
  assert.ok(submissionResponse.ok,await submissionResponse.clone().text());
  const submission=await submissionResponse.json();
  assert.equal(submission.status,'PENDING');
  fixtureCampaigns.add(submission.campaignId);
  await expected(await admin.change(`/api/admin/campaigns/${submission.campaignId}/review`,{action:'APPROVE'}),200);
  if(activate) await expected(await advertiser.change(`/api/advertiser/campaigns/${submission.campaignId}/state`,{action:'ACTIVATE'}),200);
  return submission.campaignId;
}

const state = (id) => until(async () => (await json(await advertiser.request('/api/advertiser/campaigns'))).find(x=>x.id===id), Boolean);
const related = () => jsonFrom(admin,'/api/admin/related?topic=backpack');
async function jsonFrom(client, path) { return json(await client.request(path)); }
async function viewProducts(products) {
  const visitor=browser(urls.shop);
  for(const product of products) await jsonFrom(visitor,`/api/products/${product}`);
  return visitor;
}

await check('四站和四个数据库均返回就绪',async()=>{
  for(const [index,[name,url]] of Object.entries(urls).entries()) {
    assert.equal((await json(await fetch(url+'/api/health'))).status,'UP',name);
    const page = await expected(await fetch(url),200);
    assert.equal(page.headers.get('X-Adlab-Frontend'),'vite-preview');
    assert.match(await page.text(),/<html/i);
    const backend = `http://127.0.0.1:${8201 + index}`;
    assert.equal((await json(await fetch(backend+'/api/health'))).status,'UP',name);
    assert.ok([401,403,404].includes((await fetch(backend+'/')).status),name);
    assert.ok([401,403,404].includes((await fetch(backend+'/index.html')).status),name);
  }
  await expected(await fetch(`${urls.ads}/partner/v1/ad-requests`,{method:'POST'}),404);
  return urls;
});

await check('商家、管理员、广告主、媒体分别登录，角色越权被拒',async()=>{
  await login(merchant,'/api/merchant/login','merchant');
  await login(browser(urls.shop),'/api/merchant/login','merchant');
  await login(admin,'/api/login','admin');
  await login(advertiser,'/api/login','advertiser');
  await login(publisher,'/api/login','news-publisher');
  await expected(await advertiser.request('/api/admin/members'),403);
  await expected(await publisher.request('/api/advertiser/campaigns'),403);
  await expected(await fetch(`${partnerOrigin}/partner/v1/ad-requests`,{method:'POST',headers:{'content-type':'application/json'},body:'{"slotId":"news-detail"}'}),401);
  await expected(await callPartner('video','/ad-requests',{slotId:'news-detail',topicId:'backpack'}),404);
});

const pausedDemo = [];
try {
  for (const demo of await jsonFrom(advertiser,'/api/advertiser/campaigns')) {
    if (demo.id.startsWith('13000000-0010-') && demo.status === 'ACTIVE') {
      await setCampaignState(demo.id,'PAUSE');
      pausedDemo.push(demo.id);
    }
  }
  const created=new Map();
  await check('草稿可编辑，驳回后修改重送并保留原审核记录',async()=>{
    const payload = {
      productId:'trekking-pole', title:`审核初稿 ${titleSuffix}`, creativeType:'IMAGE',
      assetUrl:`${urls.shop}/media/trekking-pole.webp`, landingUrl:`${urls.shop}/products/trekking-pole`,
      budgetCents:100, startsAt:new Date(Date.now()-60_000).toISOString(), endsAt:new Date(Date.now()+86_400_000).toISOString(),
    };
    const draft = await json(await merchant.change('/api/merchant/campaigns',payload),201);
    const route = `/api/merchant/campaigns/${draft.submissionId}`;
    const editing = await json(await merchant.change(route,{...payload,title:`已编辑 ${titleSuffix}`},false,'PUT'));
    assert.equal(editing.submissionId,draft.submissionId);
    assert.notEqual(editing.title,draft.title);
    const submitted = await json(await merchant.change(`${route}/submit`,{}));
    await expected(await merchant.change(route,payload,false,'PUT'),409);
    await expected(await merchant.change(`${route}/revision`,payload),409);
    await expected(await admin.change(`/api/admin/campaigns/${submitted.campaignId}/review`,{action:'REJECT',reason:'演示素材需重新核对'}),200);
    const replacement = await json(await merchant.change(`${route}/revision`,{...payload,title:`修订稿 ${titleSuffix}`}),201);
    const retryRoute = `/api/merchant/campaigns/${replacement.submissionId}/submit`;
    const reissued = await json(await merchant.change(retryRoute,{}));
    const retried = await json(await merchant.change(retryRoute,{}));
    assert.notEqual(reissued.campaignId,submitted.campaignId);
    assert.equal(retried.campaignId,reissued.campaignId);
    const old = await json(await merchant.change(`${route}/refresh`,{}));
    assert.equal(old.status,'REJECTED');
    assert.equal(old.rejectionReason,'演示素材需重新核对');
  });

  await check('电商送审、管理员审批、广告主启用',async()=>{
    const mine=await jsonFrom(advertiser,'/api/advertiser/campaigns');
    for(const row of mine) {
      if(row.title.includes('验收 ')&&row.status==='ACTIVE') await setCampaignState(row.id,'PAUSE');
    }
    for(const product of ['trekking-pole','water-bottle']) for (const type of ['IMAGE','VIDEO']) {
      created.set(`${product}:${type}`,await create(product,type,1000));
    }
    assert.equal((await state(created.get('trekking-pole:IMAGE'))).status,'ACTIVE');
  });

  await check('匿名访客按电商共览获得新闻图片和短视频广告',async()=>{
    const old=await related();
    const source=Number(old[0]?.source_users||0);
    const rounds=Math.max(1,Number(old.find(x=>x.topic_id==='water-bottle')?.together||0)-Number(old.find(x=>x.topic_id==='trekking-pole')?.together||0)+1);
    for(let i=0;i<rounds;i++) {
      await Promise.all([
        viewProducts(['backpack','trekking-pole','water-bottle']), viewProducts(['backpack','trekking-pole']),
        viewProducts(['backpack','trekking-pole','water-bottle']), viewProducts(['backpack']),
      ]);
    }
    const counts=await until(related,r=>r[0]?.topic_id==='trekking-pole'&&Number(r[0].source_users)>=source+rounds*4);
    await jsonFrom(news,'/api/articles/backpack-guide');
    const feed=await jsonFrom(video,'/api/videos');
    assert.equal(feed[2].id,'backpack-trail');
    const newspaper=await jsonFrom(news,'/api/articles/backpack-guide/ad');
    const clip=await jsonFrom(video,'/api/videos/backpack-trail/ad');
    assert.equal(newspaper.campaignId,created.get('trekking-pole:IMAGE'));
    assert.equal(clip.campaignId,created.get('trekking-pole:VIDEO'));
    assert.match((await expected(await fetch(newspaper.assetUrl),200)).headers.get('content-type'),/^image\//);
    assert.match((await expected(await fetch(clip.assetUrl,{headers:{Range:'bytes=0-63'}}),206)).headers.get('content-type'),/^video\//);
    return counts;
  });

  await check('新增真实商品浏览后，同一新闻和视频流改推水壶',async()=>{
    const old=await related();
    const source=Number(old[0].source_users);
    const count=Number(old[0].together)-Number(old.find(x=>x.topic_id==='water-bottle').together)+2;
    for(let i=0;i<count;i++) await viewProducts(['backpack','water-bottle']);
    const counts=await until(related,r=>r[0]?.topic_id==='water-bottle'&&Number(r[0].source_users)>=source+count);
    assert.equal((await jsonFrom(browser(urls.news),'/api/articles/backpack-guide/ad')).campaignId,created.get('water-bottle:IMAGE'));
    assert.equal((await jsonFrom(browser(urls.video),'/api/videos/backpack-trail/ad')).campaignId,created.get('water-bottle:VIDEO'));
    return counts;
  });

  await check('投放预览与实际匿名推荐一致，预览不计费',async()=>{
    const slots = await jsonFrom(admin,'/api/admin/preview-slots');
    assert.ok(slots.some(slot=>slot.id==='news-detail'));
    const path = '/api/admin/ad-preview?topic=backpack&slot=news-detail';
    const current = await state(created.get('water-bottle:IMAGE'));
    await expected(await advertiser.request(path),403);
    const preview = await jsonFrom(admin,path);
    const actual = await jsonFrom(browser(urls.news),'/api/articles/backpack-guide/ad');
    assert.equal(preview.id,actual.campaignId);
    assert.equal(preview.reason,'RELATED');
    assert.ok(preview.together>=2);
    assert.equal((await state(preview.id)).spend_cents,current.spend_cents);
    return preview;
  });

  await check('新闻曝光点击各入账一次，重复回传不重复扣费',async()=>{
    const delivery=await jsonFrom(news,'/api/articles/backpack-guide/ad');
    const base=await state(delivery.campaignId);
    const visitor = browser(urls.news,'/api/auth/csrf');
    await expected(await visitor.change(delivery.impressionUrl,{}),404);
    await expected(await visitor.request(delivery.clickUrl),404);
    await expected(await news.change(delivery.impressionUrl,{}),202);
    await expected(await news.change(delivery.impressionUrl,{}),202);
    const click=await expected(await news.request(delivery.clickUrl),303);
    const landing = new URL(click.headers.get('location'));
    const token = landing.searchParams.get('adArrival');
    assert.ok(token);
    landing.searchParams.delete('adArrival');
    assert.equal(landing.href,delivery.landingUrl);
    const repeatedClick = await expected(await news.request(delivery.clickUrl),303);
    assert.equal(repeatedClick.headers.get('location'),click.headers.get('location'));
    await expected(await callPartner('video',`/ad-clicks/${delivery.deliveryId}`),404);
    const shopVisitor = browser(urls.shop);
    await jsonFrom(shopVisitor,'/api/products/water-bottle');
    const reportPath = `/api/advertiser/report?campaignId=${delivery.campaignId}`;
    const arrivals = async () => (await jsonFrom(advertiser,reportPath)).rows.reduce((sum,row)=>sum+Number(row.arrivals),0);
    assert.equal(await arrivals(),0);
    await expected(await shopVisitor.change('/api/products/trekking-pole/ad-arrival',{token}),204);
    await expected(await shopVisitor.change('/api/products/water-bottle/ad-arrival',{token:randomUUID()}),204);
    assert.equal(await arrivals(),0);
    for (let n=0;n<2;n++) await expected(await shopVisitor.change('/api/products/water-bottle/ad-arrival',{token}),204);
    assert.equal(await arrivals(),1);
    const settled=await until(()=>state(delivery.campaignId), r=>Number(r.spend_cents)===Number(base.spend_cents)+32);
    assert.equal(Number(settled.impressions),Number(base.impressions)+1);
    assert.equal(Number(settled.clicks),Number(base.clicks)+1);
    const dup=await json(await callPartner('news','/ad-events',{deliveryId:delivery.deliveryId,eventType:'CLICK',occurredAt:new Date().toISOString()}));
    assert.equal(dup.status,'DUPLICATE');
    const revenue=(await jsonFrom(publisher,'/api/publisher/slots')).find(r=>r.id==='news-detail');
    assert.ok(Number(revenue.revenue_cents)>=32);
    return { chargedCents:32, duplicate:dup.status, arrivals:1 };
  });

  await check('视频站通过自己的接口上报曝光和点击，再由平台结算',async()=>{
    const delivery=await jsonFrom(video,'/api/videos/backpack-trail/ad');
    const base=await state(delivery.campaignId);
    await expected(await browser(urls.video).change('/api/ad-events',{deliveryId:delivery.deliveryId,eventType:'IMPRESSION'}),404);
    await expected(await browser(urls.video).request(delivery.clickUrl),404);
    await expected(await video.change('/api/ad-events',{deliveryId:delivery.deliveryId,eventType:'IMPRESSION'}),202);
    const click=await expected(await video.request(delivery.clickUrl),303);
    const token=new URL(click.headers.get('location')).searchParams.get('adArrival');
    assert.ok(token);
    await expected(await video.change('/api/ad-events',{deliveryId:delivery.deliveryId,eventType:'CLICK'}),202);
    await expected(await browser(urls.shop).change('/api/products/water-bottle/ad-arrival',{token}),204);
    await until(()=>state(delivery.campaignId), r=>Number(r.spend_cents)===Number(base.spend_cents)+32);
    const overview = await jsonFrom(advertiser,`/api/advertiser/report?campaignIds=${created.get('water-bottle:IMAGE')},${delivery.campaignId}`);
    assert.deepEqual(new Set(overview.rows.map(row=>row.media_id)),new Set(['news','video']));
    assert.equal(overview.rows.reduce((total,row)=>total+Number(row.arrivals),0),2);
  });

  await check('广告主和媒体用同一账本对账，并按日期与广告位筛选',async()=>{
    const campaign = created.get('water-bottle:IMAGE');
    const filter = `campaignId=${campaign}&mediaId=news&slotId=news-detail`;
    const ownerReport = await jsonFrom(advertiser,`/api/advertiser/report?${filter}`);
    const mediaReport = await jsonFrom(publisher,`/api/publisher/report?${filter}`);
    assert.deepEqual(ownerReport.rows,mediaReport.rows);
    assert.equal(ownerReport.rows.reduce((total,row)=>total+Number(row.amount_cents),0),32);
    assert.ok(ownerReport.rows.every(row=>row.media_id==='news'&&row.slot_id==='news-detail'));
    const day = ownerReport.rows[0].day;
    assert.match(day,/^\d{4}-\d{2}-\d{2}$/);
    const sameDay = await jsonFrom(advertiser,`/api/advertiser/report?${filter}&from=${day}&to=${day}`);
    assert.deepEqual(sameDay.rows, ownerReport.rows.filter(row=>row.day===day));
    const options = await jsonFrom(publisher,'/api/publisher/report-filters');
    assert.ok(options.some(row=>row.campaign_id===campaign));
    assert.ok(options.every(row=>row.media_id==='news'));
    const mediaLeak = await jsonFrom(publisher,`/api/publisher/report?campaignId=${created.get('water-bottle:VIDEO')}&mediaId=video`);
    assert.deepEqual(mediaLeak.rows,[]);
    const outsideDate = await jsonFrom(advertiser,`/api/advertiser/report?${filter}&from=2000-01-01&to=2000-01-02`);
    assert.deepEqual(outsideDate.rows,[]);
    await expected(await advertiser.request('/api/advertiser/report?from=2000-01-01&to=2001-01-01'),400);
    return { advertiserCents:32, publisherCents:32 };
  });

  await check('并发点击预算不会透支，耗尽后停止返回该广告',async()=>{
    const id=await create('earbuds','IMAGE',30);
    const candidates=await Promise.all(Array.from({length:4},()=>jsonCall('news','/ad-requests',{slotId:'news-detail',topicId:'earbuds'})));
    assert.ok(candidates.every(ad=>ad.campaignId===id));
    const outcomes=await Promise.all(candidates.map(ad=>jsonCall('news','/ad-events',{deliveryId:ad.deliveryId,eventType:'CLICK',occurredAt:new Date().toISOString()})));
    assert.equal(outcomes.filter(result=>result.status==='CHARGED').length,1);
    assert.equal(outcomes.filter(result=>result.status==='UNBILLED').length,3);
    const campaign=await state(id);
    assert.equal(campaign.remaining_cents,0);
    assert.equal(Number(campaign.spend_cents),30);
    const ledger = await jsonFrom(advertiser,`/api/advertiser/report?campaignId=${id}&mediaId=news`);
    assert.equal(ledger.rows.reduce((total,row)=>total+Number(row.unbilled),0),3);
    assert.equal(ledger.rows.reduce((total,row)=>total+Number(row.amount_cents),0),30);
    await expected(await callPartner('news','/ad-requests',{slotId:'news-detail',topicId:'earbuds'}),204);
    return outcomes;
  });

  async function jsonCall(role,path,body) { return json(await callPartner(role,path,body)); }

  await check('可选的一次性授权可兑换、不可重用、可撤销',async()=>{
    const viewer=await viewProducts(['backpack','trekking-pole']);
    const { code }=await json(await viewer.change('/api/ad-personalization/code',{mediaMemberId:'news'}));
    const { visitorAlias }=await jsonCall('news','/visitor-links/redeem',{code});
    await expected(await callPartner('news','/visitor-links/redeem',{code}),400);
    const chosen=await until(
      ()=>jsonCall('news','/ad-requests',{slotId:'news-detail',topicId:'backpack',visitorAlias}),
      ad=>ad.campaignId===created.get('trekking-pole:IMAGE'),
    );
    assert.equal(chosen.campaignId,created.get('trekking-pole:IMAGE'));
    await jsonCall('news','/visitor-links/revoke?kind=MEDIA',{visitorAlias});
    const contextual=await jsonCall('news','/ad-requests',{slotId:'news-detail',topicId:'backpack',visitorAlias});
    assert.equal(contextual.campaignId,created.get('water-bottle:IMAGE'));
  });

} finally {
  for (const id of pausedDemo) await setCampaignState(id,'ACTIVATE');
  for (const id of fixtureCampaigns) {
    if ((await state(id)).status === 'ACTIVE') await setCampaignState(id,'PAUSE');
  }
}

async function setCampaignState(id, action) {
  await expected(await advertiser.change(`/api/advertiser/campaigns/${id}/state`,{action}),200);
}

await writeFile(new URL('../.runtime/verification.json',import.meta.url),JSON.stringify({ environment:'Windows loopback / four PostgreSQL 17.11 instances', report },null,2)+'\n');
