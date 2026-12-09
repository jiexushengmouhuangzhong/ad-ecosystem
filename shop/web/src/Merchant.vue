<script setup>
import { computed, onMounted, reactive, ref } from 'vue';
import { change, price, request } from './api.js';

const merchant = ref(null);
const checking = ref(true);
const busy = ref(false);
const tab = ref('products');
const message = ref('');
const error = ref('');
const products = ref([]);
const drafts = ref([]);
const editing = ref(false);
const campaignDraft = ref(null);
const credentials = reactive({ username: '', password: '' });
const product = reactive(blankProduct());
const campaign = reactive(blankCampaign());
const statuses = { DRAFT: '草稿', SUBMITTING: '等待平台确认', PENDING: '待审核', APPROVED: '已通过', REJECTED: '已驳回', ACTIVE: '投放中', PAUSED: '已暂停' };
const availableProducts = computed(() => products.value.filter(item => item.enabled));

onMounted(async () => {
  try {
    merchant.value = await request('/api/merchant/session');
    await reload();
  } catch (problem) {
    if (problem.status !== 401) error.value = problem.message;
  } finally {
    checking.value = false;
  }
});

function blankProduct() {
  return { productId: '', topicId: '', name: '', category: '', description: '', priceCents: 0, imageUrl: '', enabled: true };
}

function localDate(date) {
  return new Date(date.getTime() - date.getTimezoneOffset() * 60_000).toISOString().slice(0, 16);
}

function blankCampaign() {
  return {
    productId: '', title: '', creativeType: 'IMAGE', assetUrl: '', landingUrl: '', budgetCents: 1000,
    startsAt: localDate(new Date()), endsAt: localDate(new Date(Date.now() + 7 * 24 * 60 * 60 * 1000)),
  };
}

async function run(action, successText) {
  busy.value = true;
  message.value = '';
  error.value = '';
  try {
    await action();
    message.value = successText;
  } catch (problem) {
    error.value = problem.message;
  } finally {
    busy.value = false;
  }
}

async function reload() {
  [products.value, drafts.value] = await Promise.all([request('/api/merchant/products'), request('/api/merchant/campaigns')]);
}

function signIn() {
  return run(async () => {
    await change('/api/merchant/login', { data: credentials, form: true });
    credentials.password = '';
    merchant.value = await request('/api/merchant/session');
    await reload();
  }, '登录成功。');
}

function logout() {
  return run(async () => {
    await change('/api/merchant/logout');
    merchant.value = null;
    products.value = [];
    drafts.value = [];
    resetProduct();
    resetCampaign();
  }, '已退出。');
}

function resetProduct() {
  editing.value = false;
  Object.assign(product, blankProduct());
}

function editProduct(item) {
  editing.value = true;
  Object.assign(product, item);
  document.getElementById('product-form')?.scrollIntoView({ block: 'start', behavior: 'smooth' });
  document.getElementById('product-name')?.focus({ preventScroll: true });
}

function saveProduct() {
  return run(async () => {
    const url = editing.value ? `/api/merchant/products/${encodeURIComponent(product.productId)}` : '/api/merchant/products';
    await change(url, { method: editing.value ? 'PUT' : 'POST', data: product });
    resetProduct();
    await reload();
  }, '商品已保存。');
}

function archiveProduct(item) {
  return run(async () => {
    await change(`/api/merchant/products/${encodeURIComponent(item.productId)}`, { method: 'DELETE' });
    if (product.productId === item.productId) resetProduct();
    await reload();
  }, '商品已下架。');
}

function setCampaignProduct() {
  const item = availableProducts.value.find(entry => entry.productId === campaign.productId);
  if (!item) return;
  campaign.landingUrl = `${window.location.origin}/products/${item.productId}`;
  if (campaign.creativeType === 'IMAGE' && item.imageUrl) {
    campaign.assetUrl = new URL(item.imageUrl, window.location.origin).href;
  }
}

function resetCampaign() {
  campaignDraft.value = null;
  Object.assign(campaign, blankCampaign());
}

function editCampaign(item) {
  campaignDraft.value = item;
  const { productId, title, creativeType, assetUrl, landingUrl, budgetCents, startsAt, endsAt } = item;
  const end = new Date(endsAt);
  Object.assign(campaign, { productId, title, creativeType, assetUrl, landingUrl, budgetCents,
    startsAt: localDate(new Date(startsAt)), endsAt: end > new Date() ? localDate(end) : blankCampaign().endsAt });
  document.getElementById('campaign-form')?.scrollIntoView({ block: 'start' });
}

function saveCampaign() {
  return run(async () => {
    const draft = campaignDraft.value;
    const editingDraft = draft?.status === 'DRAFT';
    const url = draft ? `/api/merchant/campaigns/${draft.submissionId}${editingDraft ? '' : '/revision'}` : '/api/merchant/campaigns';
    await change(url, { method: editingDraft ? 'PUT' : 'POST', data: {
      ...campaign, startsAt: new Date(campaign.startsAt).toISOString(), endsAt: new Date(campaign.endsAt).toISOString(),
    } });
    resetCampaign();
    await reload();
  }, '广告草稿已保存。');
}

function campaignAction(item, action) {
  return run(async () => {
    try { await change(`/api/merchant/campaigns/${item.submissionId}/${action}`); }
    finally { await reload(); }
  }, action === 'submit' ? '广告已提交审核。' : '已取得最新审核状态。');
}
</script>

<template>
  <main class="site-width merchant">
    <div class="section-row merchant-title">
      <h1>商家后台</h1>
      <div v-if="merchant" class="merchant-user"><span>{{ merchant.username }}</span><button class="button secondary" type="button" :disabled="busy" @click="logout">退出登录</button></div>
    </div>
    <p v-if="message" class="notice" role="status">{{ message }}</p>
    <p v-if="error" class="notice alert" role="alert">{{ error }}</p>
    <p v-if="checking" class="status" role="status">正在检查登录状态…</p>
    <form v-else-if="!merchant" class="panel login-panel" @submit.prevent="signIn">
      <h2>商家登录</h2>
      <label>用户名 <input v-model="credentials.username" autocomplete="username" required></label>
      <label>密码 <input v-model="credentials.password" type="password" autocomplete="current-password" required></label>
      <button class="button green" type="submit" :disabled="busy">{{ busy ? '登录中…' : '登录' }}</button>
    </form>
    <template v-else>
      <div class="filters tabs" aria-label="后台功能">
        <button type="button" :aria-pressed="tab === 'products'" @click="tab = 'products'">商品管理</button>
        <button type="button" :aria-pressed="tab === 'campaigns'" @click="tab = 'campaigns'">广告送审</button>
      </div>
      <section v-if="tab === 'products'" class="admin-stack">
        <div class="panel">
          <h2>我的商品</h2>
          <div class="table-area">
            <table>
              <thead><tr><th>名称</th><th>主题编号</th><th>售价</th><th>状态</th><th>操作</th></tr></thead>
              <tbody><tr v-for="item in products" :key="item.productId">
                <td>{{ item.name }}</td><td>{{ item.topicId }}</td><td>{{ price(item.priceCents) }}</td><td>{{ item.enabled ? '已上架' : '已下架' }}</td>
                <td class="row-actions"><button class="text-button" type="button" :disabled="busy" @click="editProduct(item)">编辑</button><button v-if="item.enabled" class="text-button" type="button" :disabled="busy" @click="archiveProduct(item)">下架</button></td>
              </tr></tbody>
            </table>
          </div>
        </div>
        <form id="product-form" class="panel edit-form" @submit.prevent="saveProduct">
          <div class="section-row"><h2>{{ editing ? '编辑商品' : '新增商品' }}</h2><button v-if="editing" class="text-button" type="button" @click="resetProduct">取消编辑</button></div>
          <div class="form-grid">
            <label>商品名称 <input id="product-name" v-model="product.name" maxlength="120" required></label>
            <label>商品编号 <input v-model="product.productId" pattern="[a-z0-9]+(-[a-z0-9]+)*" maxlength="70" :readonly="editing" placeholder="如 hiking-boots" required></label>
            <label>主题编号 <input v-model="product.topicId" pattern="[a-z0-9]+(-[a-z0-9]+)*" maxlength="70" placeholder="如 backpack" required></label>
            <label>目录分类 <input v-model="product.category" maxlength="40" placeholder="如 户外装备" required></label>
            <label>售价（分） <input v-model.number="product.priceCents" type="number" min="0" max="100000000" step="1" required></label>
            <label>图片地址 <input v-model="product.imageUrl" maxlength="600" placeholder="/media/… 或 https://…"></label>
            <label class="full-field">商品介绍 <textarea v-model="product.description" maxlength="600" rows="3" required></textarea></label>
            <label class="check"><input v-model="product.enabled" type="checkbox">保存后上架</label>
          </div>
          <button class="button green" type="submit" :disabled="busy">保存商品</button>
        </form>
      </section>
      <section v-else class="admin-stack">
        <form id="campaign-form" class="panel edit-form" @submit.prevent="saveCampaign">
          <div class="section-row"><h2>{{ campaignDraft?.status === 'REJECTED' ? '修改被驳回的广告' : campaignDraft ? '编辑广告草稿' : '创建广告草稿' }}</h2><button v-if="campaignDraft" class="text-button" type="button" @click="resetCampaign">取消</button></div>
          <p v-if="campaignDraft?.status === 'REJECTED'" class="muted">保存为新草稿后，再点「提交审核」。原驳回原因会保留。</p>
          <div class="form-grid">
            <label>推广商品 <select v-model="campaign.productId" required @change="setCampaignProduct"><option value="" disabled>请选择已上架商品</option><option v-for="item in availableProducts" :key="item.productId" :value="item.productId">{{ item.name }}</option></select></label>
            <label>广告标题 <input v-model="campaign.title" maxlength="120" required></label>
            <label>素材类型 <select v-model="campaign.creativeType" @change="campaign.assetUrl = ''; setCampaignProduct()"><option value="IMAGE">图片广告</option><option value="VIDEO">短视频广告</option></select></label>
            <label>预算（分） <input v-model.number="campaign.budgetCents" type="number" min="2" max="100000000" step="1" required></label>
            <label>素材地址 <input v-model="campaign.assetUrl" type="url" maxlength="600" required></label>
            <label>落地页地址 <input v-model="campaign.landingUrl" type="url" maxlength="600" required></label>
            <label>开始时间 <input v-model="campaign.startsAt" type="datetime-local" required></label>
            <label>结束时间 <input v-model="campaign.endsAt" type="datetime-local" required></label>
          </div>
          <button class="button green" type="submit" :disabled="busy">保存广告草稿</button>
        </form>
        <div class="panel">
          <h2>我的广告</h2>
          <p v-if="!drafts.length" class="muted">目前还没有广告草稿。</p>
          <div v-else class="table-area"><table>
            <thead><tr><th>标题</th><th>格式</th><th>预算</th><th>审核状态</th><th>操作</th></tr></thead>
            <tbody><tr v-for="draft in drafts" :key="draft.submissionId">
              <td>{{ draft.title }}</td><td>{{ draft.creativeType === 'IMAGE' ? '图片' : '短视频' }}</td><td>{{ price(draft.budgetCents) }}</td>
              <td>{{ statuses[draft.status] || draft.status }}<span v-if="draft.rejectionReason" class="reason">{{ draft.rejectionReason }}</span></td>
              <td class="row-actions">
                <button v-if="!draft.campaignId" class="text-button" type="button" :disabled="busy" @click="campaignAction(draft, 'submit')">{{ draft.status === 'SUBMITTING' ? '重试提交' : '提交审核' }}</button>
                <button v-else class="text-button" type="button" :disabled="busy" @click="campaignAction(draft, 'refresh')">刷新状态</button>
                <button v-if="draft.status === 'DRAFT' || draft.status === 'REJECTED'" class="text-button" type="button" :disabled="busy" @click="editCampaign(draft)">{{ draft.status === 'REJECTED' ? '修改后重送' : '编辑' }}</button>
              </td>
            </tr></tbody>
          </table></div>
        </div>
      </section>
    </template>
  </main>
</template>
