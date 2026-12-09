<script setup>
import { onMounted, ref } from 'vue'
import { get, write } from './http.js'

const topics = { backpack: '户外背包', 'trekking-pole': '徒步装备', 'water-bottle': '户外饮水', earbuds: '音频与生活', 'earbud-case': '耳机配件' }
const state = ref('loading')
const username = ref('')
const password = ref('')
const videos = ref([])
const editing = ref(null)
const form = ref(null)
const message = ref('')
const busy = ref(false)

function createForm() {
  editing.value = null
  form.value = { title: '', description: '', creator: '', topicId: 'backpack', assetUrl: '', posterUrl: '',
    position: (videos.value.at(-1)?.position || 0) + 10, published: false }
  message.value = ''
}

function edit(video) {
  editing.value = video.id
  form.value = { ...video, posterUrl: video.posterUrl || '' }
  message.value = ''
}

async function refresh() {
  videos.value = await get('/api/admin/videos') || []
  state.value = 'studio'
}

async function login() {
  busy.value = true
  message.value = ''
  try {
    await write('/api/admin/login', 'POST', new URLSearchParams({ username: username.value, password: password.value }))
    password.value = ''
    await refresh()
  } catch (error) {
    message.value = error.message === '401' ? '账号或密码有误。' : '暂时无法登录，请稍后再试。'
  } finally {
    busy.value = false
  }
}

async function logout() {
  try {
    await write('/api/admin/logout', 'POST')
    form.value = null
    videos.value = []
    message.value = ''
    state.value = 'login'
  } catch {
    message.value = '退出失败，请再试一次。'
  }
}

async function save() {
  busy.value = true
  message.value = ''
  try {
    if (editing.value) await write(`/api/admin/videos/${encodeURIComponent(editing.value)}`, 'PUT', form.value)
    else await write('/api/admin/videos', 'POST', form.value)
    await refresh()
    form.value = null
    message.value = '短片已保存。'
  } catch (error) {
    message.value = error.message === '400' ? '请检查主题、素材地址和文字长度。' : '保存失败，请再试一次。'
  } finally {
    busy.value = false
  }
}

async function remove(video) {
  if (!window.confirm(`删除短片「${video.title}」？`)) return
  try {
    await write(`/api/admin/videos/${encodeURIComponent(video.id)}`, 'DELETE')
    await refresh()
    if (editing.value === video.id) form.value = null
    message.value = '短片已删除。'
  } catch {
    message.value = '删除失败，请再试一次。'
  }
}

onMounted(async () => {
  try { await refresh() } catch (error) {
    state.value = 'login'
    if (error.message !== '401') message.value = '后台暂时不可用。'
  }
})
</script>

<template>
  <main class="studio">
    <p v-if="state === 'loading'" role="status">正在加载…</p>
    <section v-else-if="state === 'login'" class="studio-login">
      <h1>创作后台</h1>
      <form class="studio-form" @submit.prevent="login">
        <label>发布者账号 <input v-model="username" autocomplete="username" required /></label>
        <label>密码 <input v-model="password" type="password" autocomplete="current-password" required /></label>
        <button class="primary-button" type="submit" :disabled="busy">{{ busy ? '登录中…' : '登录' }}</button>
      </form>
    </section>
    <template v-else>
      <div class="studio-heading">
        <h1>短片管理</h1>
        <div class="toolbar"><button type="button" class="primary-button" @click="createForm">添加短片</button><button type="button" class="subtle-button" @click="logout">退出</button></div>
      </div>
      <form v-if="form" class="studio-form editor" @submit.prevent="save">
        <h2>{{ editing ? '编辑短片' : '添加短片' }}</h2>
        <label>标题 <input v-model="form.title" required maxlength="100" /></label>
        <label>作者 <input v-model="form.creator" required maxlength="80" /></label>
        <label class="wide">简介 <textarea v-model="form.description" required maxlength="350" rows="3"></textarea></label>
        <label class="wide">视频地址 <input v-model="form.assetUrl" required maxlength="600" placeholder="/media/clip.webm 或 https://…" /></label>
        <label class="wide">封面地址 <input v-model="form.posterUrl" maxlength="600" /></label>
        <label>主题 <select v-model="form.topicId"><option v-for="(name, id) in topics" :key="id" :value="id">{{ name }}</option></select></label>
        <label>排序 <input v-model.number="form.position" type="number" required min="0" max="100000" /></label>
        <label class="check"><input v-model="form.published" type="checkbox" /> 发布到发现页</label>
        <div class="toolbar"><button class="primary-button" type="submit" :disabled="busy">保存</button><button class="subtle-button" type="button" @click="form = null">取消</button></div>
      </form>
      <ul v-if="videos.length" class="video-list">
        <li v-for="video in videos" :key="video.id">
          <div><strong>{{ video.title }}</strong><p>{{ topics[video.topicId] }} · {{ video.published ? '已发布' : '未发布' }}</p></div>
          <div class="toolbar"><button class="subtle-button" type="button" @click="edit(video)">编辑</button><button class="subtle-button danger" type="button" @click="remove(video)">删除</button></div>
        </li>
      </ul>
      <p v-else>还没有短片。添加后可发布到发现页。</p>
    </template>
    <p v-if="message" class="status-message" role="status">{{ message }}</p>
  </main>
</template>
