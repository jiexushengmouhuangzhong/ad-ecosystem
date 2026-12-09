# 远山简报

新闻媒体站拥有独立的 Spring Boot 应用和 PostgreSQL 数据库。首页显示报道，详情页按报道主题请求图片广告。编辑登录本站后台发布、编辑或下架报道。广告平台不可用时，文章仍可阅读。

## 构建与启动

Vue 页面与 Spring Boot API 需要分别启动。从项目根目录按 README 启动两部分。要分别构建，可在本站目录运行以下命令。

```powershell
npm --prefix web ci
npm --prefix web run build
mvn clean package
```

常用环境变量如下。

| 变量 | 用途 |
| --- | --- |
| `APP_PORT` | 后端端口，默认 8203 |
| `SPRING_DATASOURCE_URL` | 新闻数据库 JDBC 地址 |
| `SPRING_DATASOURCE_USERNAME` / `SPRING_DATASOURCE_PASSWORD` | 新闻数据库账号 |
| `SPRING_FLYWAY_URL` / `SPRING_FLYWAY_USER` / `SPRING_FLYWAY_PASSWORD` | 可选的独立迁移凭据 |
| `NEWS_ADMIN_USERNAME` / `NEWS_ADMIN_PASSWORD` | 可选编辑账号初始凭据，启动后在本站只存密码哈希 |
| `PARTNER_BASE_URL` | 广告平台后端网址，例如 `http://127.0.0.1:8202` |
| `PARTNER_TOKEN` | 新闻站专用的广告平台凭据 |
| `NEWS_SECURE_COOKIES` | 对外使用 HTTPS 时设为 `true` |

首次部署由 Flyway 写入表结构和示例报道。在缺少 Flyway 依赖的离线联调环境，可用 `mvn -Poffline-local package`，启动时设置 `SPRING_SQL_INIT_MODE=always` 和 `SPRING_SQL_INIT_SCHEMA_LOCATIONS=classpath:db/migration/V1__schema.sql`。线上镜像使用默认 Flyway 构建。

## 验收入口

- 首页 `/`，登山背包报道 `/#/article/backpack-guide`，编辑后台 `/#/editorial`。
- `GET /api/articles/{slug}` 返回报道，`GET /api/articles/{slug}/ad` 独立获取图片广告，平台无可投素材时返回 204。
- 图片载入且至少一半处于可视区后，页面向 `POST /api/ads/{deliveryId}/impression` 登记曝光。
- `GET /api/ads/{deliveryId}/click` 登记点击并跳转至投放时保存的商品页。
- 曝光请求使用本站 CSRF 令牌。令牌从 `GET /api/auth/csrf` 获取，调用方需保留响应会话 Cookie，并回传响应指定的请求头。
- 曝光和点击先写新闻库待回传表，后台任务异步发送。同一投放回执的曝光与点击各只入队一次。广告平台对费用作最终结算。
- 可在 `/#/ad-preferences` 兑换本站一次性授权码或解除关联。授权标识存放于当前本站服务端会话，匿名模式仍按内容主题请求广告。

头图 `web/public/media/ridge.jpg` 使用内置图像生成工具生成。提示词描述一位背着橄榄绿背包的徒步者站在晨雾山脊，采用自然纪实摄影风格。
