# 青岚短片

独立竖屏短视频网站。Vue 前端提供播放页面和随站视频素材，Spring Boot 后端提供 API 并连接本站的 PostgreSQL。发现页每播放到第 3 条内容短片便向平台请求一个视频广告，广告用前一条内容短片的主题匹配。平台不可用时页面可以继续播放内容。创作后台可新增、调整排序、发布或删除短片。

## 运行配置

| 环境变量 | 用途 |
| --- | --- |
| `APP_PORT` | 后端端口，默认 `8204` |
| `SPRING_DATASOURCE_URL` | 本站 PostgreSQL JDBC URL |
| `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` | 本站运行账号 |
| `FLYWAY_USER` / `FLYWAY_PASSWORD` | 可选的本站迁移账号，缺省用运行账号 |
| `PARTNER_BASE_URL` | 广告平台内部基址，服务器示例 `http://ad-partner:8102` |
| `PARTNER_TOKEN` | 平台分配给短视频站的调用令牌 |
| `VIDEO_PUBLISHER_USERNAME` / `VIDEO_PUBLISHER_PASSWORD` | 首次启动时创建本地发布者，密码至少 12 字符且最多 72 UTF-8 字节 |
| `VIDEO_SECURE_COOKIES` | HTTPS 环境设为 `true` |

在 `web` 运行 `npm ci` 和 `npm run build` 构建前端。在本站目录运行 `mvn clean package` 或使用 `Dockerfile.backend` 独立构建后端。默认包使用 Flyway。离线联调可用 `mvn -Poffline-local clean package` 打包并添加运行参数 `--spring.profiles.active=offline-local`。本机启动和服务器发布见项目根目录的 README。

## 接口与样例

| 站内接口 | 用途 |
| --- | --- |
| `GET /health` | 检查本站数据库可用性 |
| `GET /api/videos` | 返回已发布短片，默认第 3 条的 ID 为 `backpack-trail` |
| `GET /api/videos/{id}/ad` | 为该短片的主题获取竖屏广告，`204` 表示继续播放内容 |
| `GET /api/csrf` | 返回本站写请求使用的标头名和 CSRF 令牌 |
| `POST /api/ad-events` | 身份来自同一浏览会话，请求体为 `deliveryId` 和 `eventType`，返回 `202` 表示已写入队列 |
| `GET` / `POST` / `DELETE /api/visitor-link` | 可选的广告偏好，查看状态、兑换电商一次性关联码或撤销本次会话的关联 |
| `GET /#studio` | 本地发布者登录及短片管理 |

广告视频可使用本站随包发布的 `/media/ad-pole.webm` 和 `/media/ad-bottle.webm`。示例片段是本站绘制和录制的原创插画动画。只有可见区域内正在播放的广告才由页面记录曝光。点击广告的商品入口时记录点击。曝光和点击先写入本站数据库，再带同一个投放回执发给平台。平台处理扣费，本站保存处理状态和失败后重试时间。
