<script setup>
import { onMounted, ref } from 'vue'
import { api, mutation } from './api.js'

const path = '/api/preferences/ad-link'
const linked = ref(null)
const code = ref('')
const error = ref('')
const busy = ref(false)

async function update(request) {
  busy.value = true
  error.value = ''
  try {
    linked.value = (await request()).linked
    code.value = ''
  } catch (problem) {
    error.value = problem.message
  } finally {
    busy.value = false
  }
}

onMounted(() => update(() => api(path)))
</script>

<template>
  <section class="page editorial">
    <h1>广告偏好</h1>
    <p>你可以使用电商站为本站生成的一次性授权码，按电商浏览兴趣选择本站广告。关联只适用于当前浏览器会话。</p>
    <p v-if="error" class="error" role="alert">{{ error }}</p>
    <div v-if="linked" class="form-card login">
      <p role="status">已关联本站。</p>
      <button type="button" class="secondary" :disabled="busy"
              @click="update(() => mutation(path, 'DELETE'))">解除关联</button>
    </div>
    <form v-else-if="linked === false" class="form-card login"
          @submit.prevent="update(() => mutation(path, 'POST', { code }))">
      <label>一次性授权码
        <input v-model.trim="code" maxlength="200" autocomplete="off" required />
      </label>
      <button type="submit" class="primary" :disabled="busy">授权关联</button>
    </form>
  </section>
</template>
