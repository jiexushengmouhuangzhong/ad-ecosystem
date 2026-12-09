<script setup>
import { ref, onMounted, onBeforeUnmount } from 'vue'
import Feed from './Feed.vue'
import Studio from './Studio.vue'
import { get, write } from './http.js'

const studio = ref(window.location.hash === '#studio')
const preferences = ref(null)
const linked = ref(false)
const message = ref('')
const code = ref('')
const busy = ref(false)
const feedKey = ref(0)

function checkRoute() { studio.value = window.location.hash === '#studio' }

async function showPreferences() {
  busy.value = true
  message.value = ''
  code.value = ''
  preferences.value.showModal()
  try { linked.value = (await get('/api/visitor-link')).linked }
  catch { message.value = '广告偏好暂时无法加载。' }
  finally { busy.value = false }
}

async function changeLink() {
  busy.value = true
  message.value = ''
  try {
    if (linked.value) await write('/api/visitor-link', 'DELETE')
    else await write('/api/visitor-link', 'POST', { code: code.value })
    linked.value = !linked.value
    message.value = linked.value ? '本次会话已关联。' : '已撤销关联。'
    code.value = ''
    feedKey.value++
  } catch (error) {
    message.value = error.message === '400' ? '关联码无效或已过期。' : '暂时无法修改广告偏好。'
  } finally {
    busy.value = false
  }
}

onMounted(() => window.addEventListener('hashchange', checkRoute))
onBeforeUnmount(() => window.removeEventListener('hashchange', checkRoute))
</script>

<template>
  <div class="shell" :class="{ 'studio-shell': studio }">
    <header class="masthead">
      <a href="#feed" class="wordmark" aria-label="青岚短片首页">
        <span class="logo-mark" aria-hidden="true"></span>
        <span>青岚<strong>短片</strong></span>
      </a>
      <nav aria-label="主导航">
        <a href="#feed" :aria-current="!studio ? 'page' : undefined">发现</a>
        <a href="#studio" :aria-current="studio ? 'page' : undefined">创作后台</a>
        <button v-if="!studio" class="nav-button" type="button" @click="showPreferences">广告偏好</button>
      </nav>
    </header>
    <Studio v-if="studio" />
    <Feed v-else :key="feedKey" />
    <dialog ref="preferences" class="preferences" aria-labelledby="preferences-title">
      <h2 id="preferences-title">广告偏好</h2>
      <form class="studio-form" @submit.prevent="changeLink">
        <p v-if="linked">本次会话已关联电商访客，可撤销关联。</p>
        <label v-else>电商一次性关联码 <input v-model.trim="code" maxlength="200" required autocomplete="off" /></label>
        <div class="toolbar">
          <button class="primary-button" type="submit" :disabled="busy">{{ linked ? '撤销关联' : '关联' }}</button>
          <button class="subtle-button" type="button" @click="preferences.close()">关闭</button>
        </div>
        <p v-if="message" class="status-message" role="status">{{ message }}</p>
      </form>
    </dialog>
  </div>
</template>
