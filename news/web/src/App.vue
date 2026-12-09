<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import AdTile from './AdTile.vue'
import AdPreferences from './AdPreferences.vue'
import Editorial from './Editorial.vue'
import { api } from './api.js'

const route = ref(location.hash.slice(1) || '/')
const section = ref('全部')
const articles = ref([])
const article = ref(null)
const ad = ref(null)
const busy = ref(false)
const failure = ref('')
let request

const categories = ['全部', '户外', '数码']
const dateFormat = new Intl.DateTimeFormat('zh-CN', { dateStyle: 'long', timeZone: 'Asia/Shanghai' })
const readDate = (value) => dateFormat.format(new Date(value))
const articleLink = (item) => '#/article/' + encodeURIComponent(item.slug)
const detailSlug = computed(() => {
  const slug = route.value.match(/^\/article\/([a-z0-9-]+)$/)?.[1]
  return slug || ''
})
const editorial = computed(() => route.value === '/editorial')
const preferences = computed(() => route.value === '/ad-preferences')
const visible = computed(() => articles.value.filter((item) => section.value === '全部' || item.category === section.value))
const featured = computed(() => visible.value.find((item) => item.imageUrl) || visible.value[0])
const recent = computed(() => visible.value.filter((item) => item !== featured.value))

async function load() {
  request?.abort()
  const controller = new AbortController()
  request = controller
  const options = { signal: controller.signal }
  article.value = null
  ad.value = null
  failure.value = ''
  busy.value = !(editorial.value || preferences.value)
  if (editorial.value || preferences.value) return
  try {
    if (detailSlug.value) {
      const path = '/api/articles/' + detailSlug.value
      article.value = await api(path, options)
      if (controller.signal.aborted) return
      busy.value = false
      api(path + '/ad', options).then((result) => {
        if (!controller.signal.aborted) ad.value = result
      }).catch(() => {})
    } else {
      articles.value = await api('/api/articles', options)
    }
  } catch (error) {
    if (!controller.signal.aborted) failure.value = error.message
  } finally {
    if (!controller.signal.aborted) busy.value = false
  }
}

function addressChanged() {
  route.value = location.hash.slice(1) || '/'
  window.scrollTo({ top: 0, behavior: 'instant' })
  load()
}

function filterBy(category) {
  section.value = category
  if (route.value !== '/') location.hash = '/'
}

onMounted(() => {
  window.addEventListener('hashchange', addressChanged)
  load()
})

onBeforeUnmount(() => {
  window.removeEventListener('hashchange', addressChanged)
  request?.abort()
})
</script>

<template>
  <header class="masthead">
    <div class="page mast-inner">
      <a class="brand" href="#/" @click="filterBy('全部')">
        <span class="brand-mark" aria-hidden="true"></span>
        <strong>远山简报</strong>
      </a>
      <nav class="main-nav" aria-label="栏目">
        <button v-for="category in categories" :key="category" type="button"
                :aria-pressed="route === '/' && section === category" @click="filterBy(category)">
          {{ category === '全部' ? '首页' : category }}
        </button>
      </nav>
      <a class="editor-link" href="#/editorial">编辑后台</a>
    </div>
  </header>

  <main id="content">
    <Editorial v-if="editorial" />
    <AdPreferences v-else-if="preferences" />
    <div v-else-if="busy" class="page status" role="status">正在加载内容…</div>
    <div v-else-if="failure" class="page status" role="alert">
      <p>{{ failure }}</p>
      <button class="primary" type="button" @click="load">重试</button>
    </div>
    <article v-else-if="article" class="page detail">
      <a class="back" href="#/">返回首页</a>
      <div class="detail-head">
        <div class="meta"><span>{{ article.category }}</span><time :datetime="article.createdAt">{{ readDate(article.createdAt) }}</time></div>
        <h1>{{ article.title }}</h1>
        <p>{{ article.summary }}</p>
      </div>
      <div class="detail-columns">
        <div class="prose">
          <img v-if="article.imageUrl" class="article-photo" :src="article.imageUrl" alt="" width="900" height="534" />
          <p v-for="(paragraph, index) in article.body.split(/\n{2,}/)" :key="index">{{ paragraph }}</p>
        </div>
        <aside class="detail-aside">
          <AdTile v-if="ad" :key="ad.deliveryId" :ad="ad" />
        </aside>
      </div>
    </article>
    <section v-else-if="featured" class="page home">
      <a class="hero" :href="articleLink(featured)">
        <div v-if="featured.imageUrl" class="hero-art">
          <img :src="featured.imageUrl" alt="" width="1120" height="700" />
        </div>
        <div class="hero-copy">
          <div class="meta">
            <span>{{ featured.category }}</span><time :datetime="featured.createdAt">{{ readDate(featured.createdAt) }}</time>
          </div>
          <h1>{{ featured.title }}</h1>
          <p>{{ featured.summary }}</p>
          <span class="read">阅读报道</span>
        </div>
      </a>
      <section v-if="recent.length" class="recent">
        <h2>{{ section === '全部' ? '近期报道' : section + '报道' }}</h2>
        <div class="news-grid">
          <a v-for="item in recent" :key="item.slug" class="story" :href="articleLink(item)">
            <div class="meta"><span>{{ item.category }}</span><time :datetime="item.createdAt">{{ readDate(item.createdAt) }}</time></div>
            <h3>{{ item.title }}</h3>
            <p>{{ item.summary }}</p>
          </a>
        </div>
      </section>
    </section>
    <p v-else class="page status">这个栏目还没有报道。</p>
  </main>

  <footer class="page foot">
    <span>远山简报</span>
    <a href="#/ad-preferences">广告偏好</a>
  </footer>
</template>
