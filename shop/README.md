# 山径装备商店

电商站独立运行，维护商品、广告草稿和浏览待发送记录。浏览商品无需登录。商家登录后可维护商品、创建并提交广告，以及刷新审核状态。

## 本站配置

| 环境变量 | 用途 |
| --- | --- |
| `APP_PORT` | 后端端口，默认 `8201` |
| `SPRING_DATASOURCE_URL` | 本站 PostgreSQL JDBC 地址 |
| `SPRING_DATASOURCE_USERNAME` 和 `SPRING_DATASOURCE_PASSWORD` | 本站应用账号 |
| `SPRING_FLYWAY_USER` 和 `SPRING_FLYWAY_PASSWORD` | 上线迁移账号，按部署配置提供 |
| `PARTNER_BASE_URL` | 广告平台内网地址，默认 `http://127.0.0.1:8202` |
| `PARTNER_TOKEN` | 平台签发的电商会员凭证 |
| `SHOP_MERCHANT_USERNAME` 和 `SHOP_MERCHANT_PASSWORD` | 商家账号和首次运行密码，用户名默认 `merchant` |
| `SHOP_SECURE_COOKIES` | HTTPS 部署建议设为 `true` |

`web` 用 `npm ci` 和 `npm run build` 构建页面及商品素材。Java 后端用 `mvn clean package` 独立打包，也可使用 `Dockerfile.backend`。服务器发布与本机启动步骤见项目根目录的 README。上线时 Flyway 执行本站数据库迁移并初始化演示商品。离线联调可使用 Maven `offline-local`，设置 `SPRING_SQL_INIT_MODE=always` 和 `SPRING_SQL_INIT_SCHEMA_LOCATIONS=classpath:db/migration/V1__schema.sql`。

## 演示入口

- `/` 浏览商品，`/products/backpack` 打开背包详情。
- `/merchant` 登录本站商家后台。空密码配置时登录关闭。
- `/api/health` 查看本站数据库就绪状态。
- `/media/trekking-pole.webp` 和 `/media/water-bottle.webp` 是演示广告素材。

每次打开上架商品详情时，商店将事件保存在本库。后台调用广告平台上报，按原事件编号重试。未上架商品会从商品目录隐藏并保留历史记录。网站通过 `PlatformClient` 访问合作接口，所有 SQL 和数据库结果转换都由本站的 DAO 类负责。

打开任意商品详情后，可在页脚的“广告个性化设置”申请目标媒体专用的一次性码或撤销授权。媒体依然可以按页面主题请求广告。
