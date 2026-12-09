<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { mutation } from './api.js'

const props = defineProps({ ad: { type: Object, required: true } })
const image = ref(null)
const failed = ref(false)
let visible = false
let loaded = false
let sending = false
let recorded = false
let observer

async function report() {
  if (!visible || !loaded || sending || recorded) return
  sending = true
  try {
    await mutation(props.ad.impressionUrl, 'POST')
    recorded = true
    observer?.disconnect()
  } catch {
    // Keep monitoring the image so a later viewport entry can retry.
  } finally {
    sending = false
  }
}

function imageLoaded() {
  loaded = image.value?.naturalWidth > 0
  report()
}

onMounted(() => {
  if (!image.value) return
  observer = new IntersectionObserver(([entry]) => {
    visible = entry.isIntersecting && entry.intersectionRatio >= 0.5
    report()
  }, { threshold: [0, 0.5] })
  observer.observe(image.value)
  if (image.value.complete) imageLoaded()
})

onBeforeUnmount(() => observer?.disconnect())
</script>

<template>
  <section v-if="!failed" class="advert" aria-label="赞助内容">
    <span class="ad-label">广告</span>
    <a :href="ad.clickUrl" target="_blank" rel="sponsored noopener">
      <img ref="image" :src="ad.assetUrl" :alt="ad.title || '广告素材'" width="420" height="236"
           @load="imageLoaded" @error="failed = true" />
      <strong>{{ ad.title }}</strong>
      <span>查看商品</span>
    </a>
  </section>
</template>
