const fs = require('node:fs/promises')
const path = require('node:path')
const { chromium } = require('playwright')

const scenes = [
  { id: 'river', sky: '#536c68', horizon: '#f3c38c', layers: ['#9e8d72', '#68766a', '#314b4c'], object: 'river' },
  { id: 'ridge', sky: '#2d4d5e', horizon: '#dfad77', layers: ['#889591', '#5e706b', '#30473e'], object: 'ridge' },
  { id: 'backpack', sky: '#4d685d', horizon: '#eabf89', layers: ['#9d9b81', '#626d52', '#354f3e'], object: 'backpack' },
  { id: 'city', sky: '#473f54', horizon: '#f0a674', layers: ['#9b6967', '#66505b', '#2b3143'], object: 'city' },
  { id: 'ad-pole', sky: '#21443c', horizon: '#657c52', layers: ['#728765', '#485658', '#24383d'], object: 'pole' },
  { id: 'ad-bottle', sky: '#30485e', horizon: '#88a3a2', layers: ['#72949c', '#405a70', '#242f47'], object: 'bottle' },
]

async function main() {
  const output = path.resolve(__dirname, '../web/public/media')
  await fs.mkdir(output, { recursive: true })
  const browser = await chromium.launch({ executablePath: process.env.VIDEO_CHROMIUM || undefined, headless: true,
    args: ['--disable-background-timer-throttling', '--disable-renderer-backgrounding'] })
  try {
    const page = await browser.newPage()
    for (const scene of scenes) {
      const { movie, poster } = await page.evaluate(recordScene, scene)
      await fs.writeFile(path.join(output, `${scene.id}.webm`), Buffer.from(movie, 'base64'))
      await fs.writeFile(path.join(output, `${scene.id}.jpg`), Buffer.from(poster, 'base64'))
    }
  } finally {
    await browser.close()
  }
}

async function recordScene(scene) {
  const canvas = document.createElement('canvas')
  const width = 405
  const height = 720
  canvas.width = width
  canvas.height = height
  document.body.replaceChildren(canvas)
  const ctx = canvas.getContext('2d')

  function polygon(points, fill) {
    ctx.fillStyle = fill
    ctx.beginPath()
    points.forEach(([x, y], i) => i === 0 ? ctx.moveTo(x, y) : ctx.lineTo(x, y))
    ctx.closePath()
    ctx.fill()
  }

  function shape(x, y, w, h, radius, color) {
    ctx.fillStyle = color
    ctx.beginPath()
    ctx.roundRect(x, y, w, h, radius)
    ctx.fill()
  }

  function stroke(points, color, weight) {
    ctx.strokeStyle = color
    ctx.lineWidth = weight
    ctx.lineCap = 'round'
    ctx.beginPath()
    points.forEach(([x, y], i) => i === 0 ? ctx.moveTo(x, y) : ctx.lineTo(x, y))
    ctx.stroke()
  }

  function draw(phase) {
    const drift = Math.sin(phase * 2 * Math.PI)
    const sky = ctx.createLinearGradient(0, 20, width * .2, height * .64)
    sky.addColorStop(0, scene.sky)
    sky.addColorStop(1, scene.horizon)
    ctx.fillStyle = sky
    ctx.fillRect(0, 0, width, height)
    const sunX = 290 + 8 * drift
    const glow = ctx.createRadialGradient(sunX, 204, 13, sunX, 204, 128)
    glow.addColorStop(0, '#ffe9a7bc')
    glow.addColorStop(1, '#ffd49f00')
    ctx.fillStyle = glow
    ctx.fillRect(0, 55, width, 330)
    ctx.fillStyle = '#ffe8ae'
    ctx.beginPath()
    ctx.arc(sunX, 204, 29, 0, Math.PI * 2)
    ctx.fill()
    for (let band = 0; band < 6; band++) {
      const y = 94 + band * 40
      shape(8 + band * 37 + 17 * drift, y, 118 - band * 9, 2, 1, '#f9dab636')
    }

    scene.layers.forEach((color, i) => {
      const y = 319 + i * 59
      const offset = (i + 1) * 5 * drift
      polygon([[-40,y], [46+offset,y-43], [108+offset,y-112], [170+offset,y-74], [277+offset,y-123],
        [342+offset,y-48], [height,y-9], [height,height], [-40,height]], color)
      polygon([[108+offset,y-112],[170+offset,y-74],[277+offset,y-123],[277+offset,y-63],[185+offset,y-18]], '#f2cb9731')
    })

    if (scene.object === 'city') {
      for (let i = 0; i < 12; i++) {
        const x = -18 + i * 37
        const y = 390 + (i * 73 % 113)
        shape(x, y, 30, 260, 0, '#172434')
        for (let floor = 0; floor < 7; floor++) {
          for (let window = 0; window < 2; window++) {
            if ((i * 11 + floor * 3 + window + Math.floor(phase * 3)) % 5 !== 0) {
              shape(x + 5 + window * 13, y + 8 + floor * 13, 3, 5, 1, '#ffc78093')
            }
          }
        }
      }
    } else if (scene.object === 'river') {
      polygon([[195,435],[212,435],[278,479],[230,532],[329,720],[83,720],[166,538],[236,481]], '#7d9d98')
      for (let ripple = 0; ripple < 18; ripple++) {
        const y = 503 + ripple * 12
        const x = 198 + Math.sin(ripple) * 33 + drift * 8
        shape(x, y, 12+ripple*3, 2, 1, '#e9c79578')
      }
    } else {
      polygon([[212,461],[217,461],[190,519],[235,568],[207,720],[100,720],[186,561],[178,519]], '#b68e5d94')
      for (let tree = 0; tree < 31; tree++) {
        const x = (19 + tree * 73) % 420
        if (x < 135 || x > 240) {
          const y = 468 + (tree * 23 % 91)
          const size = 15 + (tree * 29 % 29)
          polygon([[x,y],[x-size*.38,y+size],[x+size*.38,y+size]], tree % 2 ? '#1b342b' : '#274235')
        }
      }
      if (scene.object === 'backpack') {
        shape(148, 389 + drift * 5, 89, 127, 20, '#233f37')
        shape(154, 396 + drift * 5, 77, 112, 18, '#e7ad63')
        shape(159, 440 + drift * 5, 67, 58, 10, '#ae6442')
        shape(168, 452 + drift * 5, 45, 3, 1, '#f3c68c')
        stroke([[180,394+drift*5],[180,381+drift*5],[201,381+drift*5],[204,394+drift*5]], '#e7ad63', 5)
      }
    }

    if (scene.object === 'pole' || scene.object === 'bottle') {
      ctx.save()
      ctx.translate(202, 391 + 9 * drift)
      ctx.rotate(-.2 + drift * .042)
      if (scene.object === 'pole') {
        shape(-10,-174,20,295,10,'#d8e3b0')
        shape(-15,-171,30,73,11,'#161e1a')
        shape(-12,-126,24,15,5,'#c4d46b')
        shape(-5,110,10,55,5,'#a8ac9b')
        stroke([[-12,-145],[-35,-135],[-40,-103],[-23,-94],[-13,-116]], '#c6d191', 4)
      } else {
        shape(-56,-96,112,240,26,'#e4c38a')
        shape(-47,-80,13,195,6,'#f7ddad')
        shape(-49,-122,98,37,12,'#252b39')
        shape(-42,-29,86,67,7,'#657b79')
        shape(-22,1,44,3,1,'#d5e2d0')
      }
      ctx.restore()
    }

    for (let dot = 0; dot < 625; dot++) {
      const x = (dot * 3989) % width
      const y = (dot * 3179) % height
      ctx.fillStyle = dot % 2 === 0 ? '#ffd4ab1d' : '#0f161a1b'
      ctx.fillRect(x, y, 1, 1)
    }
  }

  draw(0)
  const poster = canvas.toDataURL('image/jpeg', .91).split(',')[1]
  const stream = canvas.captureStream(0)
  const track = stream.getVideoTracks()[0]
  const recorder = new MediaRecorder(stream, { mimeType: 'video/webm;codecs=vp8', videoBitsPerSecond: 330000 })
  const movie = await new Promise((resolve, reject) => {
    const chunks = []
    recorder.ondataavailable = event => chunks.push(event.data)
    recorder.onerror = reject
    recorder.onstop = () => {
      const reader = new FileReader()
      reader.onload = () => resolve(reader.result.split(',')[1])
      reader.onerror = reject
      reader.readAsDataURL(new Blob(chunks, { type: 'video/webm' }))
    }
    recorder.onstart = () => {
      let frame = 0
      const playing = setInterval(() => { track.requestFrame(); draw(++frame / 64) }, 50)
      setTimeout(() => { clearInterval(playing); recorder.stop(); track.stop() }, 3200)
    }
    recorder.start()
  })
  return { movie, poster }
}

main().catch(error => { console.error(error); process.exitCode = 1 })
