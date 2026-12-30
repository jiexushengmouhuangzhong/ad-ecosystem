<script setup>
import { computed, nextTick, onMounted, ref } from 'vue';
import { change, price, request } from './api.js';
import Merchant from './Merchant.vue';

const merchant = window.location.pathname === '/merchant';
const pathProduct = window.location.pathname.match(/^\/products\/([^/]+)$/)?.[1];
const productId = pathProduct || new URLSearchParams(window.location.search).get('product');
const pageUrl = new URL(window.location.href);
const arrivalToken = pageUrl.searchParams.get('adArrival') ?? window.history.state?.adArrival;
if (pageUrl.searchParams.has('adArrival')) {
  pageUrl.searchParams.delete('adArrival');
  window.history.replaceState({ ...window.history.state, adArrival: arrivalToken }, '', pageUrl);
}
const collection = ref('全部商品');
const products = ref([]);
const product = ref(null);
const error = ref('');
const loading = ref(!merchant);
const linkedMedia = ref('news');
const code = ref('');
const linkNotice = ref('');
const linkError = ref('');
const linkBusy = ref(false);
const categories = computed(() => ['全部商品', ...new Set(products.value.map(item => item.category))]);
const shown = computed(() => products.value.filter(item => collection.value === '全部商品' || item.category === collection.value));

onMounted(async () => {
  if (merchant) return;
  try {
    if (productId) product.value = await request(`/api/products/${encodeURIComponent(productId)}`);
    else products.value = await request('/api/products');
  } catch (problem) {
    error.value = problem.message;
  } finally {
    loading.value = false;
  }
  if (product.value && pathProduct && arrivalToken) {
    await nextTick();
    void confirmArrival();
  }
});

async function confirmArrival() {
  for (const delay of [0, 750, 2500]) {
    if (delay) await new Promise(resolve => setTimeout(resolve, delay));
    try {
      await change(`/api/products/${encodeURIComponent(product.value.productId)}/ad-arrival`, {
        data: { token: arrivalToken },
      });
    } catch (problem) {
      if (!problem.status || problem.status >= 500) continue;
    }
    const state = { ...window.history.state };
    delete state.adArrival;
    window.history.replaceState(state, '');
    return;
  }
}

async function changeLink(revoke) {
  linkBusy.value = true;
  linkError.value = '';
  linkNotice.value = '';
  code.value = '';
  try {
    if (revoke) {
      await change('/api/ad-personalization/revoke');
      linkNotice.value = '本站的个人兴趣授权已撤销。';
    } else {
      const result = await change('/api/ad-personalization/code', { data: { mediaMemberId: linkedMedia.value } });
      code.value = result.code;
      linkNotice.value = `请在${linkedMedia.value === 'news' ? '新闻站' : '短视频站'}输入此一次性码。`;
    }
  } catch (problem) {
    linkError.value = problem.message;
  } finally {
    linkBusy.value = false;
  }
}
</script>

<template>
  <header class="top">
    <div class="site-width topline">
      <a class="brand" href="/" aria-label="山径装备商店首页"><span class="brandmark" aria-hidden="true"></span>山径<span class="brand-detail">装备商店</span></a>
      <nav aria-label="主导航">
        <a href="/" :aria-current="!merchant && !productId ? 'page' : undefined">商品</a>
        <a href="/merchant" :aria-current="merchant ? 'page' : undefined">商家后台</a>
      </nav>
    </div>
  </header>
  <Merchant v-if="merchant" />
  <main v-else class="site-width store">
    <template v-if="!productId">
      <section class="lead" aria-labelledby="outdoor-heading">
        <div class="lead-copy">
          <h1 id="outdoor-heading">徒步装备</h1>
          <p>从山野轻量背包到登山杖和水壶，准备好下一次出发。</p>
          <a class="button primary" href="#catalog">浏览商品</a>
        </div>
        <img :src="'/media/trail.webp'" alt="穿过山林的徒步小径" fetchpriority="high">
      </section>
      <section id="catalog" class="catalog" aria-labelledby="catalog-heading">
        <div class="section-row">
          <h2 id="catalog-heading">商品目录</h2>
          <div class="filters" aria-label="商品分类">
            <button v-for="category in categories" :key="category" type="button" :aria-pressed="category === collection" @click="collection = category">{{ category }}</button>
          </div>
        </div>
        <p v-if="loading" class="status" role="status">正在加载商品…</p>
        <p v-else-if="error" class="status alert" role="alert">{{ error }}</p>
        <p v-else-if="!shown.length" class="status">这个分类暂无商品。</p>
        <div v-else class="product-grid">
          <a v-for="item in shown" :key="item.productId" class="product-card" :href="`/products/${item.productId}`">
            <div class="product-picture">
              <img v-if="item.imageUrl" :src="item.imageUrl" :alt="item.name" loading="lazy" decoding="async">
              <span v-else>暂无商品图</span>
            </div>
            <div class="card-text">
              <span class="item-category">{{ item.category }}</span>
              <h3>{{ item.name }}</h3>
              <span class="price">{{ price(item.priceCents) }}</span>
            </div>
          </a>
        </div>
      </section>
    </template>
    <template v-else>
      <a href="/" class="back-link">返回商品目录</a>
      <p v-if="loading" class="status" role="status">正在加载商品…</p>
      <p v-else-if="error" class="status alert" role="alert">{{ error }}</p>
      <article v-else-if="product" class="detail">
        <div class="product-picture">
          <img v-if="product.imageUrl" :src="product.imageUrl" :alt="product.name">
          <span v-else>暂无商品图</span>
        </div>
        <div class="detail-copy">
          <div class="item-category">{{ product.category }}</div>
          <h1>{{ product.name }}</h1>
          <div class="price">{{ price(product.priceCents) }}</div>
          <p>{{ product.description }}</p>
        </div>
      </article>
    </template>
  </main>
  <footer class="site-width foot">
    <span>山径装备商店</span>
    <details v-if="!merchant" class="personalization">
      <summary>广告个性化设置</summary>
      <div class="link-panel">
        <p>可用一次性码授权媒体按你在本站浏览的商品选择广告。</p>
        <label>目标媒体 <select v-model="linkedMedia" @change="code = ''; linkNotice = ''"><option value="news">新闻站</option><option value="video">短视频站</option></select></label>
        <div class="link-actions"><button class="button green" type="button" :disabled="linkBusy" @click="changeLink(false)">生成授权码</button><button class="button secondary" type="button" :disabled="linkBusy" @click="changeLink(true)">撤销授权</button></div>
        <div v-if="linkNotice" role="status">{{ linkNotice }} <code v-if="code">{{ code }}</code></div>
        <div v-if="linkError" class="alert" role="alert">{{ linkError }}</div>
      </div>
    </details>
  </footer>
</template>
