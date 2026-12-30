<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, reactive, ref } from 'vue'
import { get, write } from './http.js'

const topicNames = { backpack: '户外背包', 'trekking-pole': '徒步装备', 'water-bottle': '户外饮水', earbuds: '音频与生活', 'earbud-case': '耳机配件' }
const clips = ref([])
const ads = reactive({})
const active = ref(null)
const muted = ref(true)
const paused = ref(false)
const load = ref('loading')
const viewport = ref(null)
const panels = new Map()
const videos = new Map()
const ready = new Map()
const pendingImpressions = new Set()
const sentImpressions = new Set()
let raf

const entries = computed(() => clips.value.flatMap((clip, index) => {
  const item = { key: clip.id, ...clip, topicName: topicNames[clip.topicId] || '短片', position: index + 1 }
  const ad = ads[clip.id]
  return ad ? [item, { key: ad.deliveryId, ...ad, isAd: true, topicName: item.topicName }] : [item]
}))
const current = computed(() => entries.value.find(item => item.key === active.value))
const atStart = computed(() => entries.value[0]?.key === active.value)
const atEnd = computed(() => entries.value.at(-1)?.key === active.value)

async function loadFeed() {
  load.value = 'loading'
  try {
    clips.value = await get('/api/videos') || []
    load.value = 'done'
    await nextTick()
    syncVisible()
  } catch {
    load.value = 'error'
  }
}

function preloadAd(item) {
  if (!item || item.isAd || item.position % 3 !== 0) return Promise.resolve()
  if (!ready.has(item.key)) {
    ready.set(item.key, get(`/api/videos/${encodeURIComponent(item.key)}/ad`)
      .then(ad => { if (ad) ads[item.key] = ad })
      .catch(() => {}))
  }
  return ready.get(item.key)
}

function bindPanel(key, panel) {
  if (panel) panels.set(key, panel)
  else panels.delete(key)
}

function bindVideo(key, video) {
  if (video) videos.set(key, video)
  else videos.delete(key)
}

function visibleFraction(key) {
  const panel = panels.get(key)
  if (!panel || !viewport.value) return 0
  const bounds = panel.getBoundingClientRect()
  const windowBounds = viewport.value.getBoundingClientRect()
  return Math.max(0, Math.min(bounds.bottom, windowBounds.bottom) - Math.max(bounds.top, windowBounds.top)) / (bounds.height || 1)
}

function scrollChanged() {
  if (raf) return
  raf = requestAnimationFrame(() => { raf = null; syncVisible() })
}

function syncVisible() {
  const top = entries.value.find(item => visibleFraction(item.key) >= .66)
  if (top?.key === active.value) return
  active.value = top?.key ?? null
  paused.value = false
  for (const [key, player] of videos) {
    if (key !== active.value) player.pause()
  }
  if (!top) return
  playCurrent()
  preloadAd(top)
}

function playCurrent() {
  const player = videos.get(active.value)
  if (!player || document.hidden || paused.value) return
  player.muted = muted.value
  player.play().catch(() => { if (videos.get(active.value) === player) paused.value = true })
}

function visibilityChanged() {
  if (document.hidden) videos.get(active.value)?.pause()
  else playCurrent()
}

function toggleSound() {
  muted.value = !muted.value
  for (const player of videos.values()) player.muted = muted.value
}

function togglePlay() {
  const player = videos.get(active.value)
  if (!player) return
  paused.value = !player.paused
  if (paused.value) player.pause()
  else playCurrent()
}

async function move(direction) {
  if (direction > 0) await preloadAd(current.value)
  await nextTick()
  const index = entries.value.findIndex(entry => entry.key === active.value)
  const target = entries.value[index + direction]
  const panel = target && panels.get(target.key)
  if (panel && viewport.value) {
    viewport.value.scrollTo({ top: panel.offsetTop, behavior: window.matchMedia('(prefers-reduced-motion: reduce)').matches ? 'instant' : 'smooth' })
  }
}

function checkImpression(item, player) {
  if (!item.isAd || active.value !== item.key || document.hidden || visibleFraction(item.key) < .66
      || player.readyState < 2 || player.paused || player.currentTime < .08
      || sentImpressions.has(item.key) || pendingImpressions.has(item.key)) return
  pendingImpressions.add(item.key)
  write('/api/ad-events', 'POST', { deliveryId: item.deliveryId, eventType: 'IMPRESSION' })
    .then(() => sentImpressions.add(item.key)).catch(() => {})
    .finally(() => pendingImpressions.delete(item.key))
}

function clickAd(item) {
  if (item.clickUrl) return
  void write('/api/ad-events', 'POST', { deliveryId: item.deliveryId, eventType: 'CLICK' }).catch(() => {})
}

function onKey(event) {
  if (event.altKey || event.ctrlKey || event.metaKey || ['INPUT', 'TEXTAREA', 'SELECT'].includes(event.target.tagName)) return
  if (event.key === 'ArrowDown' || event.key === 'ArrowUp') {
    event.preventDefault()
    void move(event.key === 'ArrowDown' ? 1 : -1)
  }
}

onMounted(() => {
  window.addEventListener('resize', scrollChanged)
  window.addEventListener('keydown', onKey)
  document.addEventListener('visibilitychange', visibilityChanged)
  void loadFeed()
})
onBeforeUnmount(() => {
  window.removeEventListener('resize', scrollChanged)
  window.removeEventListener('keydown', onKey)
  document.removeEventListener('visibilitychange', visibilityChanged)
  if (raf) cancelAnimationFrame(raf)
})
</script>

<template>
  <main class="discover">
    <aside class="feed-label">
      <h1>短片发现</h1>
      <p>上下滑动，观看下一条。</p>
      <div v-if="current && !current.isAd" class="feed-progress">
        <strong>{{ String(current.position).padStart(2, '0') }}</strong>
        <span>/ {{ String(clips.length).padStart(2, '0') }}</span>
      </div>
    </aside>

    <div class="screen">
      <div v-if="load === 'error'" class="message" role="alert">
        <p>暂时没能加载短片。</p><button class="subtle-button" type="button" @click="loadFeed">重新加载</button>
      </div>
      <p v-else-if="load === 'loading'" class="message" role="status">正在加载短片…</p>
      <p v-else-if="!clips.length" class="message">暂时没有已发布的短片。</p>
      <div v-else ref="viewport" class="viewport" aria-label="竖屏短片" tabindex="0" @scroll.passive="scrollChanged">
        <section v-for="item in entries" :key="item.key" :ref="el => bindPanel(item.key, el)" class="clip" :class="{ ad: item.isAd }" :data-video-id="item.key" :aria-label="item.title">
          <video :ref="el => bindVideo(item.key, el)" :src="item.assetUrl" :poster="item.posterUrl" :muted="muted" loop playsinline :preload="item.isAd ? 'metadata' : 'none'" :data-ad-delivery="item.isAd ? item.deliveryId : undefined" @timeupdate="checkImpression(item, $event.target)"></video>
          <div class="clip-shade"></div>
          <button v-if="item.key === active" class="media-toggle" type="button" :aria-label="paused ? '播放' : '暂停'" title="播放或暂停" @click="togglePlay">
            <span aria-hidden="true">{{ paused ? '▶' : 'Ⅱ' }}</span>
          </button>
          <div class="clip-copy">
            <span :class="item.isAd ? 'ad-tag' : 'topic-tag'">{{ item.isAd ? '广告' : item.topicName }}</span>
            <h2>{{ item.title }}</h2>
            <template v-if="!item.isAd">
              <p>{{ item.description }}</p>
              <div class="creator"><span aria-hidden="true">{{ item.creator?.charAt(0) }}</span>{{ item.creator }}</div>
            </template>
            <a v-else class="product" :href="item.clickUrl || item.landingUrl" target="_blank" rel="noopener noreferrer" @click="clickAd(item)">查看商品</a>
          </div>
        </section>
      </div>
    </div>

    <aside class="feed-controls" aria-label="播放控制">
      <button class="icon-button" type="button" :disabled="atStart || !current" aria-label="上一条短片" @click="move(-1)">上一条</button>
      <button class="icon-button" type="button" :disabled="atEnd || !current" aria-label="下一条短片" @click="move(1)">下一条</button>
      <button class="subtle-button sound" type="button" :aria-pressed="!muted" @click="toggleSound">{{ muted ? '开启声音' : '关闭声音' }}</button>
    </aside>
  </main>
</template>
