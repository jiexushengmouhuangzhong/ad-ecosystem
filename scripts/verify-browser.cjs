const assert = require('node:assert/strict');
const { readFile, writeFile } = require('node:fs/promises');
const path = require('node:path');
const { chromium } = require(process.env.PLAYWRIGHT_MODULE || 'playwright');

const runtime = path.join(__dirname, '..', '.runtime');
const shop = 'http://127.0.0.1:8101';
const ads = 'http://127.0.0.1:8102';
const news = 'http://127.0.0.1:8103';
const video = 'http://127.0.0.1:8104';

async function main() {
  const config = JSON.parse((await readFile(path.join(runtime, 'local.json'), 'utf8')).replace(/^\uFEFF/, ''));
  const executablePath = process.env.CHROME_EXECUTABLE;
  const browser = await chromium.launch({ executablePath, headless: true });
  const context = await browser.newContext({ viewport: { width: 1280, height: 880 }, reducedMotion: 'reduce' });
  const page = await context.newPage();
  const errors = [];
  const results = [];
  page.on('pageerror', error => errors.push(error.message));

  try {
    await page.goto(shop + '/products/backpack');
    await page.locator('h1').filter({ hasText: '背包' }).waitFor();
    results.push('商城商品详情在浏览器可打开');
    await page.screenshot({ path: path.join(runtime, 'browser-shop.png') });

    await page.goto(shop + '/merchant');
    await page.getByLabel('用户名').fill('merchant');
    await page.getByLabel('密码').fill(config.uiPassword);
    await page.getByRole('button', { name: '登录', exact: true }).click();
    await page.getByRole('button', { name: '广告送审' }).click();
    const rejected = page.getByRole('row').filter({ hasText: '演示素材需重新核对' }).first();
    await rejected.getByRole('button', { name: '修改后重送' }).click();
    const title = page.getByLabel('广告标题');
    assert.match(await title.inputValue(), /^已编辑/);
    const replacementTitle = `浏览器验收修改稿 ${Date.now()}`;
    await title.fill(replacementTitle);
    await page.getByRole('button', { name: '保存广告草稿' }).click();
    const replacement = page.getByRole('row').filter({ hasText: replacementTitle });
    await replacement.getByRole('button', { name: '提交审核' }).click();
    await replacement.getByRole('cell', { name: '待审核' }).waitFor();
    await rejected.getByRole('cell', { name: '已驳回', exact: false }).waitFor();
    results.push('商家从被驳回广告带入原稿，保存修改并重新送审');

    await page.goto(ads);
    await page.getByLabel('账号').fill('admin');
    await page.getByLabel('密码').fill(config.uiPassword);
    await page.getByRole('button', { name: '登录', exact: true }).click();
    await page.getByRole('heading', { name: '广告投放' }).waitFor();
    await page.getByRole('button', { name: '主题共览' }).click();
    await page.getByRole('cell', { name: '户外水壶' }).waitFor();
    results.push('广告平台真实表单登录与主题统计可用');
    await page.screenshot({ path: path.join(runtime, 'browser-platform.png') });

    await page.getByRole('button', { name: '退出登录' }).click();
    await page.getByLabel('账号').fill('advertiser');
    await page.getByLabel('密码').fill(config.uiPassword);
    await page.getByRole('button', { name: '登录', exact: true }).click();
    await page.getByRole('button', { name: '结算明细' }).click();
    await page.getByRole('columnheader', { name: '未计费' }).waitFor();
    await page.getByRole('combobox', { name: '媒体', exact: true }).selectOption('news');
    const [updateReport] = await Promise.all([
      page.waitForResponse(response => response.url().includes('/api/advertiser/report?') && response.url().includes('mediaId=news')),
      page.getByRole('button', { name: '筛选', exact: true }).click(),
    ]);
    assert.equal(updateReport.status(), 200);
    results.push('广告主可从浏览器打开结算明细并按媒体查询');

    const newsExposure = page.waitForResponse(r => r.url().includes('/api/ads/') && r.url().endsWith('/impression'));
    await page.goto(news + '/#/article/backpack-guide');
    const adImage = page.locator('img[src*="/media/water-bottle.webp"]');
    await adImage.waitFor();
    await adImage.scrollIntoViewIfNeeded();
    assert.equal((await newsExposure).status(),202);
    results.push('新闻广告进入可视区域后由浏览器自动报曝光');
    await page.screenshot({ path: path.join(runtime, 'browser-news.png') });

    await page.goto(video);
    await page.getByRole('heading', { name: '短片发现' }).waitFor();
    await page.waitForFunction(() => Array.from(document.querySelectorAll('video')).some(v => v.currentTime > 0.1));
    const next = page.getByRole('button', { name: '下一条短片' });
    await next.click();
    await page.waitForFunction(() => document.querySelector('.feed-progress strong')?.textContent === '02');
    await next.click();
    await page.waitForFunction(() => document.querySelector('.feed-progress strong')?.textContent === '03');
    await page.locator('.clip.ad').waitFor({ state: 'attached' });
    assert.equal(await page.locator('.clip.ad video').evaluate(player => player.currentTime),0);
    const videoExposure = page.waitForResponse(r => r.url().endsWith('/api/ad-events') && r.request().postDataJSON()?.eventType === 'IMPRESSION');
    await next.click();
    const playing = page.locator('.clip.ad video');
    await page.waitForFunction(() => document.querySelector('.clip.ad video')?.currentTime > .1);
    assert.match(await playing.getAttribute('src'),/ad-bottle\.webm$/);
    assert.equal((await videoExposure).status(),202);
    results.push('第 3 条视频后的视频广告确实播放，进入可视区才报曝光');
    await page.screenshot({ path: path.join(runtime, 'browser-video.png') });

    const click = page.waitForResponse(r => r.url().endsWith('/api/ad-events') && r.request().postDataJSON()?.eventType === 'CLICK');
    const popup = context.waitForEvent('page');
    await page.getByRole('link', { name: '查看商品' }).click();
    const destination = await popup;
    await destination.waitForURL(shop + '/products/water-bottle');
    assert.equal((await click).status(),202);
    results.push('视频广告的商品链接完成点击上报并打开电商落地页');
    assert.deepEqual(errors,[]);
    await writeFile(path.join(runtime, 'browser-verification.json'), JSON.stringify({ results, pageErrors: errors },null,2)+'\n');
    for (const result of results) console.log('PASS ' + result);
  } finally {
    await browser.close();
  }
}

main().catch(error=>{console.error(error);process.exitCode=1;});
