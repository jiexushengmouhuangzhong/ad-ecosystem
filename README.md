# 多站点广告投放系统

电商、广告平台、新闻站和竖屏短视频站分别运行。各站使用独立 PostgreSQL 实例，通过版本化 HTTP 接口合作。首版推荐以最近 7 天的电商商品共览为依据。媒体匿名访客只传广告位和内容主题。有意启用个性化的访客也可以用一次性码授权。

| 站点 | 本机访问 | 数据库 | 主要功能 |
| --- | --- | --- | --- |
| 电商 | `http://127.0.0.1:8101/` | `shop_db` | 商品浏览、商家管理、广告草稿、驳回后重送、浏览上报 |
| 广告平台 | `http://127.0.0.1:8102/` | `ad_platform_db` | 管理员审核、广告主启停、会员管理、广告主与媒体结算明细 |
| 新闻 | `http://127.0.0.1:8103/` | `news_db` | 新闻、图片广告和编辑台 |
| 短视频 | `http://127.0.0.1:8104/` | `video_db` | 竖屏播放、第三条后插广告和视频管理 |

每站的 Vue 前端单独构建和发布 HTML、JavaScript、图片与视频。Spring Boot 后端独立构建和部署 API，按 `Controller → Service → DAO → 本站数据库` 分层。DAO 用 Spring JdbcClient 执行参数化查询。跨站接口、状态码及事件格式见 `contracts/partner-v1.yaml`。当前部署分层以本文及 `deploy` 中的配置为准。

商家可以编辑未送审草稿。广告被驳回后，商家从原广告创建修改稿，原审核记录保留。平台暂时不可用时，工作台显示「等待平台确认」，重试用同一个提交编号。广告投放商和媒体可在平台的「结算明细」查看按北京时间汇总的曝光、点击、未计费次数和金额。两家媒体只接受获得该回执的本站会话产生的曝光和点击，回执有效期为 30 分钟。

本机测试和待上线项目见 [验收结果](验收结果.md)。

## Windows 工作区内运行

本节适用于课程开发工作区。首次克隆这个仓库后，可以直接按下方 Linux 部署说明运行。Windows 启动脚本使用原工作区的 JDK、Maven 和 PostgreSQL 准备目录。

已有构建时，双击 `启动本机四站.cmd` 可以启动本机服务并打开广告平台。若仍在运行旧版一体进程，首次切换时运行 `./ad-ecosystem/scripts/local.ps1 -Action restart-apps`。

此工作区内 Windows 启动脚本使用已有的 PostgreSQL 17.11 和 Maven 缓存。Java 应支持 Java 21，Node 需要支持项目中锁定的 Vite 版本。第一次构建时，在每个前端目录执行 `npm ci` 和 `npm run build`。平台目录是 `ad-platform/frontend`，其余各站使用 `web`。前端构建输出放在各自的 `dist`。四个 Java 后端可以单独打包，例如从工作区根目录执行以下命令。

```powershell
& ./backend/mvnw.cmd -Poffline-local -f ./ad-ecosystem/ad-platform/pom.xml clean package
& ./backend/mvnw.cmd -Poffline-local -f ./ad-ecosystem/shop/pom.xml clean package
& ./backend/mvnw.cmd -Poffline-local -f ./ad-ecosystem/news/pom.xml clean package
& ./backend/mvnw.cmd -Poffline-local -f ./ad-ecosystem/short-video/pom.xml clean package
& ./ad-ecosystem/scripts/local.ps1 -Action up
& ./ad-ecosystem/scripts/local.ps1 -Action credentials
```

本机脚本为每站启动一个 Vue 静态预览进程、一个 Java API 进程和一个仅监听回环地址的 PostgreSQL 实例。前端端口为 `8101` 至 `8104`，后端端口为 `8201` 至 `8204`。本机预览把 `/api` 转发至同一站的后端。后端使用显式 `offline-local` 构建以及相同的版本一 SQL 初始化独立库。服务器后端镜像使用 Flyway。`credentials` 从本机忽略目录读取随机生成的演示登录密码。

```powershell
node ./ad-ecosystem/scripts/verify.mjs
& ./ad-ecosystem/scripts/verify-isolation.ps1
& ./ad-ecosystem/scripts/local.ps1 -Action status
& ./ad-ecosystem/scripts/local.ps1 -Action restart-apps -Site short-video -Part frontend
& ./ad-ecosystem/scripts/local.ps1 -Action restart-apps -Site short-video -Part backend
& ./ad-ecosystem/scripts/local.ps1 -Action down
```

`verify.mjs` 只针对本机演示数据库。它会创建验收广告和浏览记录，并暂停上一次验收留下的投放中测试广告。它覆盖两家媒体的免绑定推荐、推荐更新、审核驳回与重送、回执会话校验、账单筛选、额度和扣费、角色权限及可选授权。

## Linux 服务器部署

准备一台可访问的 Linux 服务器、Docker Engine 和 Docker Compose、OpenSSL、curl，以及一个可管理的域名。在域名管理台把 `shop`、`ads`、`news`、`video` 四个子域名解析到该服务器。对外开放 80 和 443，SSH 入口按服务器实际管理方式配置。各站应用和 PostgreSQL 端口留在各自网络。Caddy 按域名分站，在每站把页面和静态文件交给前端容器，把 `/api` 交给后端容器。广告平台的 `/partner` 仅在站间应用网络使用。

将四站发布包上传并解压到服务器。从包含 `deploy/` 的目录执行以下命令。

```bash
chmod 0644 deploy/postgres-init.sh
bash deploy/control.sh configure example.com 1.2.0
bash deploy/control.sh preflight
bash deploy/control.sh up all
bash deploy/control.sh status all
bash deploy/control.sh verify
```

把 `example.com` 换成实际域名。PostgreSQL 容器内的 `postgres` 用户需要读取挂载的初始化脚本。`configure` 在 `deploy/config/.env` 生成每站的数据库管理、迁移和运行密码，以及合作接口与登录密钥。已有配置会保留。`preflight` 校验五份 Compose 配置。`up all` 在服务器构建四个前端镜像和四个后端镜像，初始化四套数据库并启动入口。`verify` 通过 HTTPS 核对四站首页和数据库健康检查，再检查商品直链、视频分段下载和外部访问合作接口返回 404。密钥文件应限制为部署账号可读。[Docker Compose 配置校验](https://docs.docker.com/reference/cli/docker/compose/config/)

平台初始用户名为 `admin`、`advertiser`、`news-publisher`、`video-publisher`。各站编辑用户名为 `merchant`、`news-editor`、`video-editor`。上线后先用商店的商家工作台提交图片和短视频广告，经平台管理员批准、广告投放商启用。远端演示素材及商品地址应使用实际 HTTPS 域名。新闻示例为 `/#/article/backpack-guide`，短视频站的第 3 条为背包主题。让多个独立电商浏览器先查看背包和登山杖，再进入两个媒体查看推荐。图片素材与视频素材示例路径可见各站目录和本机验收脚本。

## 单站更新与回滚

每次发布前先保留当前镜像，在 `.env` 中为对应组件填写新镜像标签。只发布视频前端时用 `bash deploy/control.sh up short-video frontend`，后端改动时用 `bash deploy/control.sh up short-video backend`。发布前后可用 `verify` 检查四个线上地址。

```bash
bash deploy/control.sh backup short-video /path/to/new-video-backup.dump
bash deploy/control.sh rollback short-video frontend adlab/short-video-frontend:1.1.0
bash deploy/control.sh rollback short-video backend adlab/short-video-backend:1.1.0
bash deploy/control.sh verify
```

回滚前确认旧镜像仍存在及数据库结构向后兼容。成功后把对应镜像标签写回 `.env`，避免下一次更新重新使用故障版本。备份命令按站导出数据。把导出文件加密放到服务器以外，并在临时库里用 `pg_restore` 做恢复验证。若另外托管媒体文件，也要独立备份它们。镜像回滚保留数据库数据卷。
