import { createApp } from 'vue';
import './styles.css';

const titles = {
  campaigns: '广告投放', members: '平台会员', related: '主题共览', interests: '兴趣档案', slots: '广告位与结算', report: '结算明细',
};
const roles = { ADMIN: '系统管理员', ADVERTISER: '广告投放商', PUBLISHER: '广告位提供者' };
const statuses = { PENDING: '待审核', REJECTED: '已驳回', APPROVED: '待启用', ACTIVE: '投放中', PAUSED: '已暂停' };
const formats = { IMAGE: '图片', VIDEO: '短视频' };
const money = (cents) => (Number(cents || 0) / 100).toFixed(2);

async function request(path, method = 'GET', body) {
  const options = { method, headers: { Accept: 'application/json' } };
  if (method !== 'GET') {
    const csrfResponse = await fetch('/api/csrf');
    if (!csrfResponse.ok) throw new Error('暂时无法建立会话');
    const { token, headerName } = await csrfResponse.json();
    options.headers[headerName] = token;
    if (body instanceof URLSearchParams) options.body = body;
    else if (body) {
      options.headers['Content-Type'] = 'application/json';
      options.body = JSON.stringify(body);
    }
  }
  const response = await fetch('/api/' + path, options);
  const text = await response.text();
  const data = response.headers.get('content-type')?.includes('application/json') && text ? JSON.parse(text) : null;
  if (!response.ok) {
    const error = new Error(data?.message || (response.status === 401 ? '请检查账号和密码' : '操作未完成，请重试'));
    error.status = response.status;
    throw error;
  }
  return data;
}

createApp({
  data() {
    return {
      session: null, loading: true, busy: false, page: '', records: [], topics: [], topic: 'backpack', error: '', statusMessage: '',
      refreshId: 0, previewId: 0, previewSlots: [], previewSlot: '', preview: null, previewState: '', previewError: '',
      loginForm: { username: '', password: '' }, formType: '', form: {}, titles, roles, statuses, formats, money,
      reportPeriod: { from: '', to: '' }, reportFilter: { campaignId: '', mediaId: '', slotId: '' }, reportCampaignIds: [], reportOptions: [],
    };
  },
  computed: {
    navigation() {
      if (this.session?.role === 'ADMIN') return ['campaigns', 'members', 'related', 'interests'];
      return this.session?.role === 'ADVERTISER' ? ['campaigns', 'report'] : ['slots', 'report'];
    },
    totalSpend() {
      return this.records.reduce((sum, row) => sum + Number(row.spend_cents || row.revenue_cents || 0), 0);
    },
    activeCount() {
      return this.records.filter(row => row.status === 'ACTIVE' || row.enabled).length;
    },
    reportAmount() { return this.records.reduce((total, row) => total + Number(row.amount_cents), 0); },
    mediaComparison() {
      const media = new Map();
      for (const row of this.records) {
        if (!media.has(row.media_id)) {
          media.set(row.media_id, { id: row.media_id, name: row.media_name, impressions: 0, clicks: 0,
            amount: 0, arrivals: null, missingArrivals: false });
        }
        const source = media.get(row.media_id);
        source.impressions += Number(row.impressions);
        source.clicks += Number(row.clicks);
        source.amount += Number(row.amount_cents);
        if (row.arrivals == null) source.missingArrivals = true;
        else source.arrivals = (source.arrivals ?? 0) + Number(row.arrivals);
      }
      return [...media.values()];
    },
  },
  async mounted() {
    try { await this.loadSession(); } catch (error) { if (error.status !== 401) this.error = error.message; }
    finally { this.loading = false; }
  },
  methods: {
    async loadSession() {
      this.session = await request('me');
      if (this.session.role === 'ADMIN') {
        [this.topics, this.previewSlots] = await Promise.all([request('admin/topics'), request('admin/preview-slots')]);
        this.previewSlot = this.previewSlots[0]?.id ?? '';
      }
      await this.open(this.navigation[0]);
    },
    async login() {
      this.error = '';
      this.busy = true;
      try { await request('login', 'POST', new URLSearchParams(this.loginForm)); await this.loadSession(); }
      catch (error) { this.error = error.message; }
      finally { this.busy = false; this.loginForm.password = ''; }
    },
    async logout() {
      try {
        await request('logout', 'POST');
        this.refreshId += 1;
        this.resetPreview();
        this.busy = false;
        this.session = null;
        this.records = [];
        this.error = '';
        this.reportPeriod = { from: '', to: '' };
        this.reportFilter = { campaignId: '', mediaId: '', slotId: '' };
        this.reportCampaignIds = [];
        this.reportOptions = [];
      }
      catch (error) { this.error = error.message; }
    },
    async open(page) {
      this.page = page;
      this.formType = '';
      this.error = '';
      this.statusMessage = '';
      this.records = [];
      this.resetPreview();
      await this.refresh();
    },
    async refresh() {
      if (!this.session) return;
      const refreshId = ++this.refreshId;
      const page = this.page;
      const screen = this.session.role.toLowerCase();
      this.busy = true;
      this.error = '';
      try {
        if (page === 'report') {
          const filters = new URLSearchParams();
          for (const [key, value] of Object.entries({ ...this.reportPeriod, ...this.reportFilter })) {
            if (value) filters.set(key, value);
          }
          if (this.reportCampaignIds.length) filters.set('campaignIds', this.reportCampaignIds.join(','));
          const [report, options] = await Promise.all([request(`${screen}/report?${filters}`), request(`${screen}/report-filters`)]);
          if (this.refreshId === refreshId) {
            this.records = report.rows;
            this.reportPeriod = { from: report.from, to: report.to };
            this.reportOptions = options;
          }
        } else {
          const url = page === 'related' ? `admin/related?topic=${encodeURIComponent(this.topic)}` : `${screen}/${page}`;
          const result = await request(url);
          if (this.refreshId === refreshId) this.records = result;
        }
      }
      catch (error) {
        if (this.refreshId === refreshId) this.error = error.message;
      } finally {
        if (this.refreshId === refreshId) this.busy = false;
      }
    },
    reportChoices(id, name) {
      return [...new Map(this.reportOptions.map(row => [row[id], row[name]]))];
    },
    async showMediaDetails(id) {
      this.reportFilter.mediaId = id;
      await this.refresh();
      this.$refs.reportDetails?.scrollIntoView({ block: 'nearest' });
    },
    resetPreview() {
      this.previewId += 1;
      this.preview = null;
      this.previewState = '';
      this.previewError = '';
    },
    async loadPreview() {
      this.resetPreview();
      const id = this.previewId;
      this.previewState = 'loading';
      try {
        const query = new URLSearchParams({ topic: this.topic, slot: this.previewSlot });
        const preview = await request(`admin/ad-preview?${query}`);
        if (id === this.previewId) {
          this.preview = preview;
          this.previewState = 'done';
        }
      } catch (problem) {
        if (id === this.previewId) {
          this.previewError = problem.message;
          this.previewState = '';
        }
      }
    },
    topicName(id) {
      return this.topics.find(topic => topic.id === id)?.name ?? id;
    },
    edit(type, row = {}) {
      this.formType = type;
      this.form = { ...row, kind: row.kind || 'MEDIA', creativeType: row.creativeType || 'IMAGE' };
    },
    async update(url, body) {
      this.error = '';
      this.statusMessage = '';
      try { await request(url, 'POST', body); this.formType = ''; await this.refresh(); this.statusMessage = '操作已保存'; }
      catch (error) { this.error = error.message; }
    },
    saveForm() {
      const row = this.form;
      const payloads = {
        member: ['admin/members', { id: row.id, name: row.name, kind: row.kind, token: row.token }],
        account: ['admin/accounts', { username: row.username, password: row.password, memberId: row.id }],
        slot: ['publisher/slots', { id: row.id, name: row.name, creativeType: row.creativeType }],
        reject: [`admin/campaigns/${row.id}/review`, { action: 'REJECT', reason: row.reason }],
        interest: ['admin/interests', { memberId: row.member_id, browseKey: row.browse_key, topicId: row.topic_id || null }],
        topic: ['admin/topics', { id: row.id, name: row.name }],
      };
      return this.update(...payloads[this.formType]).then(async () => {
        if (this.page === 'related') this.topics = await request('admin/topics');
      });
    },
  },
  template: `
    <main v-if="loading" class="loading">正在读取平台会话</main>
    <main v-else-if="!session" class="entry">
      <section class="entry-brand"><span class="symbol">衡</span><h1>衡点广告平台</h1><p>审核广告、查看投放和媒体结算。</p></section>
      <form class="login panel" @submit.prevent="login">
        <h2>登录工作台</h2>
        <label>账号<input v-model.trim="loginForm.username" autocomplete="username" required></label>
        <label>密码<input v-model="loginForm.password" type="password" autocomplete="current-password" required></label>
        <p v-if="error" class="error" role="alert">{{error}}</p>
        <button class="primary" :disabled="busy">{{busy ? '正在登录' : '登录'}}</button>
      </form>
    </main>
    <div v-else class="workspace">
      <aside class="sidebar">
        <div class="brand"><span class="symbol">衡</span><strong>衡点广告平台</strong></div>
        <nav aria-label="工作台导航"><button v-for="item in navigation" :key="item" :class="{current: page === item}" @click="open(item)">{{titles[item]}}</button></nav>
        <div class="account"><strong>{{session.username}}</strong><span>{{roles[session.role]}}</span><button @click="logout">退出登录</button></div>
      </aside>
      <main class="content">
        <header class="page-head"><h1>{{titles[page]}}</h1><button class="secondary" :disabled="busy" @click="refresh">刷新</button></header>
        <p v-if="error" class="error" role="alert">{{error}}</p>
        <p v-if="statusMessage" class="notice" role="status">{{statusMessage}}</p>
        <template v-if="page === 'report'">
          <form class="actions" @submit.prevent="refresh">
            <label>开始日期<input type="date" v-model="reportPeriod.from" required></label>
            <label>结束日期<input type="date" v-model="reportPeriod.to" :min="reportPeriod.from" required></label>
            <details v-if="session.role === 'ADVERTISER'" class="campaign-filter">
              <summary>{{reportCampaignIds.length ? '已选 ' + reportCampaignIds.length + ' 条广告' : '全部广告'}}</summary>
              <div class="campaign-choices">
                <p v-if="!reportChoices('campaign_id','title').length">暂无广告记录</p>
                <label v-for="[id, name] in reportChoices('campaign_id','title')" :key="id">
                  <input type="checkbox" v-model="reportCampaignIds" :value="id">{{name}}
                </label>
                <button v-if="reportCampaignIds.length" type="button" class="secondary" @click="reportCampaignIds = []">清空选择</button>
              </div>
            </details>
            <label v-else>广告<select v-model="reportFilter.campaignId"><option value="">全部广告</option><option v-for="[id, name] in reportChoices('campaign_id','title')" :key="id" :value="id">{{name}}</option></select></label>
            <label v-if="session.role === 'ADVERTISER'">媒体<select v-model="reportFilter.mediaId"><option value="">全部媒体</option><option v-for="[id, name] in reportChoices('media_id','media_name')" :key="id" :value="id">{{name}}</option></select></label>
            <label v-else>广告位<select v-model="reportFilter.slotId"><option value="">全部广告位</option><option v-for="[id, name] in reportChoices('slot_id','slot_name')" :key="id" :value="id">{{name}}</option></select></label>
            <button class="primary" :disabled="busy">筛选</button>
          </form>
          <p class="notice">{{session.role === 'ADVERTISER' ? '区间消耗' : '区间收益'}} ¥{{money(reportAmount)}} · 北京时间</p>
          <section v-if="session.role === 'ADVERTISER' && mediaComparison.length" class="panel report-comparison">
            <h2>媒体对比</h2>
            <div class="scroll"><table>
              <thead><tr><th>媒体</th><th>曝光</th><th>点击</th><th>点击率</th><th>花费</th><th>成功打开商品页</th><th></th></tr></thead>
              <tbody><tr v-for="row in mediaComparison" :key="row.id">
                <td>{{row.name}}</td><td>{{row.impressions}}</td><td>{{row.clicks}}</td>
                <td>{{row.impressions ? (100 * row.clicks / row.impressions).toFixed(1) + '%' : '—'}}</td>
                <td>¥{{money(row.amount)}}</td><td>{{row.arrivals ?? '未采集'}}<small v-if="row.arrivals != null && row.missingArrivals">部分记录未采集</small></td>
                <td><button type="button" :disabled="busy" @click="showMediaDetails(row.id)">查看明细</button></td>
              </tr></tbody>
            </table></div>
          </section>
        </template>
        <div v-if="page === 'campaigns' || page === 'slots'" class="metrics">
          <div class="panel"><span>{{page === 'campaigns' ? '广告数' : '广告位数'}}</span><strong>{{records.length}}</strong></div>
          <div class="panel"><span>{{page === 'campaigns' ? '当前投放' : '已启用'}}</span><strong>{{activeCount}}</strong></div>
          <div class="panel"><span>{{page === 'campaigns' ? '累计消耗' : '累计收益'}}</span><strong>¥{{money(totalSpend)}}</strong></div>
        </div>
        <div v-if="page === 'members' || page === 'slots' || page === 'related'" class="actions">
          <button v-if="page === 'members'" class="primary" @click="edit('member')">添加会员</button>
          <button v-if="page === 'slots'" class="primary" @click="edit('slot')">登记广告位</button>
          <template v-if="page === 'related'">
            <label>内容主题<select v-model="topic" @change="resetPreview(); refresh()"><option v-for="t in topics" :value="t.id">{{t.name}}</option></select></label>
            <label>广告位<select v-model="previewSlot" @change="resetPreview"><option v-for="slot in previewSlots" :key="slot.id" :value="slot.id">{{slot.media_name}} · {{slot.name}}</option></select></label>
            <button class="primary" :disabled="!previewSlot || previewState === 'loading'" @click="loadPreview">预览投放</button>
            <button class="secondary" @click="edit('topic')">新增主题</button>
          </template>
        </div>
        <section v-if="page === 'related' && (previewState || previewError)" class="panel preview-panel" aria-live="polite">
          <h2>投放预览</h2>
          <p v-if="previewError" role="alert">{{previewError}}</p>
          <p v-else-if="previewState === 'loading'">正在预览</p>
          <template v-else-if="preview">
            <p><strong>{{preview.title}}</strong> · {{formats[preview.creativeType]}}</p>
            <p v-if="preview.reason === 'RELATED'">最近 7 天有 {{preview.together}} 个浏览会话都看过「{{topicName(topic)}}」和「{{topicName(preview.topicId)}}」。</p>
            <p v-else-if="preview.reason === 'CONTEXT'">广告与当前内容同属「{{topicName(topic)}}」主题。</p>
            <p v-else>该广告位使用默认广告。</p>
          </template>
          <p v-else>当前无可投广告。</p>
        </section>
        <form v-if="formType" class="panel edit" @submit.prevent="saveForm">
          <h2>{{{member:'添加会员',account:'创建会员账号',slot:'登记广告位',reject:'驳回广告',interest:'维护访客兴趣',topic:'新增主题'}[formType]}}</h2>
          <template v-if="['member','slot','topic'].includes(formType)"><label>编号<input v-model.trim="form.id" required></label><label>名称<input v-model.trim="form.name" required></label></template>
          <template v-if="formType === 'member'"><label>类型<select v-model="form.kind"><option value="MEDIA">媒体</option><option value="SHOP">电商</option></select></label><label>接口密钥<input v-model="form.token" type="password" minlength="24" required></label></template>
          <template v-if="formType === 'account'"><label>用户名<input v-model.trim="form.username" required></label><label>初始密码<input v-model="form.password" type="password" minlength="12" required></label></template>
          <label v-if="formType === 'slot'">素材格式<select v-model="form.creativeType"><option value="IMAGE">图片</option><option value="VIDEO">短视频</option></select></label>
          <label v-if="formType === 'reject'">驳回原因<textarea v-model.trim="form.reason" maxlength="500" required></textarea></label>
          <label v-if="formType === 'interest'">投放偏好<select v-model="form.topic_id"><option :value="null">清空个人偏好</option><option v-for="t in topics" :value="t.id">{{t.name}}</option></select></label>
          <div class="tools"><button class="primary">保存</button><button type="button" class="secondary" @click="formType=''">取消</button></div>
        </form>
        <section class="panel listing" ref="reportDetails">
          <p v-if="!records.length" class="empty">{{busy ? '正在读取数据' : '暂无记录'}}</p>
          <div v-else class="scroll">
            <table v-if="page === 'campaigns'"><thead><tr><th>广告</th><th>素材</th><th>状态</th><th>余量</th><th>曝光 / 点击</th><th>操作</th></tr></thead><tbody>
             <tr v-for="row in records" :key="row.id"><td><strong>{{row.title}}</strong><small>{{row.member_name}} · {{row.topic_id}}</small><small v-if="row.rejection_reason">{{row.rejection_reason}}</small></td><td><a :href="row.asset_url" target="_blank" rel="noopener">{{formats[row.creative_type]}}</a></td><td><span class="pill" :data-state="row.status">{{statuses[row.status]}}</span></td><td>¥{{money(row.remaining_cents)}}</td><td>{{row.impressions}} / {{row.clicks}}</td><td class="row-buttons">
              <template v-if="session.role === 'ADMIN' && row.status === 'PENDING'"><button @click="update('admin/campaigns/'+row.id+'/review',{action:'APPROVE'})">通过</button><button @click="edit('reject',row)">驳回</button></template>
              <template v-if="session.role === 'ADVERTISER'"><button v-if="['APPROVED','PAUSED'].includes(row.status)" @click="update('advertiser/campaigns/'+row.id+'/state',{action:'ACTIVATE'})">启用</button><button v-if="row.status === 'ACTIVE'" @click="update('advertiser/campaigns/'+row.id+'/state',{action:'PAUSE'})">暂停</button></template>
             </td></tr></tbody></table>
            <table v-else-if="page === 'members'"><thead><tr><th>会员</th><th>类型</th><th>状态</th><th>操作</th></tr></thead><tbody><tr v-for="row in records" :key="row.id"><td><strong>{{row.name}}</strong><small>{{row.id}}</small></td><td>{{row.kind === 'SHOP' ? '电商' : '媒体'}}</td><td>{{row.enabled ? '启用' : '停用'}}</td><td class="row-buttons"><button @click="update('admin/members/'+row.id+'/enabled',{enabled:!row.enabled})">{{row.enabled ? '停用' : '启用'}}</button><button @click="edit('account',row)">建账号</button></td></tr></tbody></table>
            <table v-else-if="page === 'related'"><thead><tr><th>关联主题</th><th>共同浏览人数</th><th>推荐分数</th></tr></thead><tbody><tr v-for="row in records" :key="row.topic_id"><td>{{row.name}}</td><td>{{row.together}} / {{row.source_users}}</td><td>{{(row.together * 100 / row.source_users).toFixed(1)}}%</td></tr></tbody></table>
            <table v-else-if="page === 'interests'"><thead><tr><th>电商会员</th><th>浏览标识</th><th>运营偏好</th><th>操作</th></tr></thead><tbody><tr v-for="row in records" :key="row.member_id + row.browse_key"><td>{{row.member_id}}</td><td class="wrap">{{row.browse_key}}</td><td>{{row.topic_id || '按浏览记录'}}</td><td><button @click="edit('interest',row)">维护</button></td></tr></tbody></table>
            <table v-else-if="page === 'report'"><thead><tr><th>日期</th><th>广告</th><th>媒体和广告位</th><th>曝光 / 点击</th><th v-if="session.role === 'ADVERTISER'">成功打开商品页</th><th>未计费</th><th>金额</th></tr></thead><tbody><tr v-for="row in records" :key="row.day + row.campaign_id + row.slot_id"><td>{{row.day}}</td><td>{{row.title}}</td><td>{{row.media_name}}<small>{{row.slot_name}}</small></td><td>{{row.impressions}} / {{row.clicks}}</td><td v-if="session.role === 'ADVERTISER'">{{row.arrivals ?? '未采集'}}</td><td>{{row.unbilled}}</td><td>¥{{money(row.amount_cents)}}</td></tr></tbody></table>
            <table v-else><thead><tr><th>广告位</th><th>格式</th><th>曝光 / 点击</th><th>收益</th><th>操作</th></tr></thead><tbody><tr v-for="row in records" :key="row.id"><td><strong>{{row.name}}</strong><small>{{row.id}}</small></td><td>{{formats[row.creative_type]}}</td><td>{{row.impressions}} / {{row.clicks}}</td><td>¥{{money(row.revenue_cents)}}</td><td><button @click="update('publisher/slots/'+row.id+'/enabled',{enabled:!row.enabled})">{{row.enabled ? '停用' : '启用'}}</button></td></tr></tbody></table>
          </div>
        </section>
      </main>
    </div>`,
}).mount('#app');
