<script setup>
import { onMounted, ref } from 'vue'
import { api, mutation } from './api.js'

const articles = ref([])
const session = ref(null)
const account = ref({ username: '', password: '' })
const topics = [
  ['backpack', '登山背包'],
  ['trekking-pole', '登山杖'],
  ['water-bottle', '户外水壶'],
  ['earbuds', '无线耳机'],
  ['earbud-case', '耳机保护套'],
]
const blank = () => ({ slug: '', title: '', summary: '', body: '', category: '户外',
  topicId: topics[0][0], imageUrl: '', published: false })
const draft = ref(blank())
const editing = ref(false)
const alert = ref('')
const notice = ref('')
const busy = ref(false)

async function readSession() {
  session.value = await api('/api/auth/session')
  if (session.value.authenticated) articles.value = await api('/api/admin/articles')
}

async function action(work) {
  alert.value = ''
  notice.value = ''
  busy.value = true
  try {
    await work()
  } catch (error) {
    alert.value = error.message
  } finally {
    busy.value = false
  }
}

function signIn() {
  action(async () => {
    await mutation('/api/auth/login', 'POST', new URLSearchParams(account.value))
    account.value.password = ''
    await readSession()
  })
}

function signOut() {
  action(async () => {
    await mutation('/api/auth/logout', 'POST')
    clearForm()
    await readSession()
  })
}

function open(article) {
  const { slug, title, summary, body, category, topicId, imageUrl, published } = article
  draft.value = { slug, title, summary, body, category, topicId, imageUrl, published }
  editing.value = true
  notice.value = ''
  alert.value = ''
}

function clearForm() {
  draft.value = blank()
  editing.value = false
  alert.value = ''
  notice.value = ''
}

function save() {
  action(async () => {
    const path = editing.value ? '/api/admin/articles/' + encodeURIComponent(draft.value.slug) : '/api/admin/articles'
    const article = await mutation(path, editing.value ? 'PUT' : 'POST', draft.value)
    articles.value = await api('/api/admin/articles')
    open(article)
    notice.value = article.published ? '文章已发布。' : '草稿已保存。'
  })
}

onMounted(() => action(readSession))
</script>

<template>
  <section class="editorial page">
    <h1>编辑后台</h1>
    <p v-if="alert" class="error" role="alert">{{ alert }}</p>
    <p v-if="notice" class="notice" role="status">{{ notice }}</p>
    <form v-if="session && !session.authenticated" class="form-card login" @submit.prevent="signIn">
      <label>编辑账号<input v-model="account.username" autocomplete="username" required /></label>
      <label>密码<input v-model="account.password" autocomplete="current-password" required type="password" /></label>
      <button class="primary" type="submit" :disabled="busy">登录</button>
    </form>
    <template v-else-if="session?.authenticated">
      <div class="editor-toolbar">
        <button class="primary" type="button" @click="clearForm">新建文章</button>
        <button class="secondary" type="button" :disabled="busy" @click="signOut">退出登录</button>
      </div>
      <div class="editor-grid">
        <aside class="form-card editor-list">
          <h2>文章列表</h2>
          <button v-for="item in articles" :key="item.slug" type="button"
                  :aria-pressed="editing && draft.slug === item.slug" @click="open(item)">
            <strong>{{ item.title }}</strong>
            <span>{{ item.published ? '已发布' : '草稿' }}</span>
          </button>
        </aside>
        <form class="form-card edit-form" @submit.prevent="save">
          <h2>{{ editing ? '编辑文章' : '新建文章' }}</h2>
          <label>文章路径<input v-model.trim="draft.slug" pattern="[a-z0-9\-]+" maxlength="80"
                              required :readonly="editing" placeholder="weekend-hike" /></label>
          <label>标题<input v-model.trim="draft.title" maxlength="120" required /></label>
          <label>摘要<input v-model.trim="draft.summary" maxlength="240" required /></label>
          <div class="form-row">
            <label>栏目<select v-model="draft.category"><option>户外</option><option>数码</option></select></label>
            <label>广告主题<select v-model="draft.topicId">
              <option v-for="[id, name] in topics" :key="id" :value="id">{{ name }}</option>
            </select></label>
          </div>
          <label>头图地址<input v-model.trim="draft.imageUrl" maxlength="500" placeholder="/media/ridge.jpg" /></label>
          <label>正文<textarea v-model.trim="draft.body" maxlength="20000" required rows="8" /></label>
          <label class="published"><input v-model="draft.published" type="checkbox" /> 发布到网站</label>
          <button class="primary" type="submit" :disabled="busy">保存</button>
        </form>
      </div>
    </template>
  </section>
</template>
