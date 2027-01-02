# 知阁（ZhiGe）

纯粹、克制、现代高质感的**单站个人笔记与技术博客系统**——首页展示极简现代博客门面与最新文章，点进正文即呈现「**顶栏（Logo+名称 / 账户）+ 左目录 + 中正文 + 右大纲**」三栏文档站，站长登录后支持**原地管理目录、原地切换 CodeMirror 6 写作与发布**。

> 第一版多租户语雀式原型已归档在历史分支。

## 技术栈

- **后端（`zhige/`）**：Java 25 · Spring Boot 4 (`4.0.11`) · Maven 3.9 · MyBatis-Plus (`3.5.19`) · Lombok · Hutool · MySQL 8（手动执行 SQL）· Redis 7 · Meilisearch/MySQL 双策略检索 · Storage 抽象（Local / S3 兼容 Silo·MinIO·OSS）
- **前端（`zhige-ui/`）**：Vue 3 · TypeScript · Vite · Pinia · Vue Router 4 · Tailwind CSS · Naive UI · CodeMirror 6 · `markdown-it` · Shiki 4 · Mermaid 13 · KaTeX · DOMPurify
- **部署（`deploy/`）**：Docker · Docker Compose · Nginx

## 目录结构

```text
├── sql/                # 手动执行的一体化 MySQL 初始化脚本（init.sql，不使用 Flyway）
├── zhige/              # Spring Boot 4 REST API
├── zhige-ui/           # Vue 3 + Vite SPA
├── zhige-android/      # Kotlin + Jetpack Compose 原生 Android 客户端（离线缓存/原生 Markdown/AI 流式问答）
└── deploy/             # Dockerfile、docker-compose.yml、Nginx 配置、环境变量模板
```

## 本地开发启动

### 1. 手动初始化数据库
在 MySQL 8 中执行一体化初始化脚本（内含全部表结构、默认管理员 `admin` / `admin` 与入门教程，首次登录后系统会强制要求修改用户名、邮箱与密码）：

```powershell
Get-Content sql/init.sql -Raw -Encoding UTF8 | mysql -u root -p --default-character-set=utf8mb4
```

### 2. 启动后端（JDK 25）

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-25.0.5.1'
$env:Path="$env:JAVA_HOME\bin;$env:Path"

cd zhige
mvn test
mvn spring-boot:run
```

### 3. 启动前端

```powershell
cd zhige-ui
npm install
npm run dev
```

访问 `http://localhost:5173`，点击右上角账户使用默认凭证 `admin` / `admin` 登录，按引导完成用户名、邮箱与密码修改后即可原地新建目录与写作。

## Docker Compose 生产部署

### 方式一：本地源码构建部署

```bash
cd deploy
cp .env.example .env
# 编辑 .env 替换强密码与密钥
docker compose up -d --build
```

### 方式二：拉取 GitHub Actions 自动构建的多架构镜像（amd64 / arm64）

仓库已内置 [`.github/workflows/docker-publish.yml`](.github/workflows/docker-publish.yml)，在推送至 `main`、打 `v*` 标签或手动触发时，会自动构建并推送 `linux/amd64` 与 `linux/arm64` 双架构镜像至 GitHub Container Registry（`ghcr.io`）：

- 后端镜像：`ghcr.io/<owner>/<repo>-backend:<tag>`
- 前端镜像：`ghcr.io/<owner>/<repo>-frontend:<tag>`

在 `deploy/.env` 中配置 `ZHIGE_BACKEND_IMAGE` 与 `ZHIGE_FRONTEND_IMAGE` 后执行：

```bash
cd deploy
docker compose pull
docker compose up -d
```

## Android 原生客户端打包（GitHub Actions 自动测试与构建 APK）

仓库内置纯原生 Android 客户端（`zhige-android/`，Kotlin + Jetpack Compose + Material 3 纸感亮/深邃暗双主题 + Room 离线缓存 + 原生 Markdown 扩展渲染引擎 + 离线 Mermaid/KaTeX + AI 知识库 SSE 流式问答）与自动打包工作流 [`.github/workflows/android-apk.yml`](.github/workflows/android-apk.yml)，编译前自动执行全部单元测试并生成 Release APK。

### 1. 配置必填站点地址与可选签名密钥

在 GitHub 仓库的 **Settings → Secrets and variables → Actions** 中新增变量或密钥（推荐放 **Secrets** 避免公开）：

- `ZHIGE_APP_URL`（必填）：已部署的知阁公网 HTTPS 地址（例如 `https://notes.example.com`，不带末尾斜杠）。
- `ZHIGE_ANTI_CRAWL_SIGN_SECRET`（可选）：仅当后端自定义了反爬 HMAC 签名盐时配置；留空自动使用后端默认值。

> 本地 Debug 联调可在 `zhige-android/local.properties`（已被 `.gitignore` 忽略）中设置 `zhige.debug.siteUrl=http://10.0.2.2:8080` 或局域网后端地址，仅 Debug 变体放行明文 HTTP，Release 变体强制仅允许 HTTPS。

### 2. （可选）配置固定正式签名 Keystore

未配置时，工作流会自动生成临时自签名证书打包（手机可直接安装，但后续安装新版本需先卸载旧版）。若希望未来覆盖安装保留登录态，可在本地生成一次 Keystore 并配置以下 4 个 **Secrets**：

```bash
keytool -genkeypair -v -keystore zhige-release.jks -storetype PKCS12 \
  -keyalg RSA -keysize 2048 -validity 10000 -alias zhige
# 转为 Base64（Linux/macOS: base64 -w 0 zhige-release.jks；Windows PowerShell: [Convert]::ToBase64String([IO.File]::ReadAllBytes('zhige-release.jks'))）
```

- `ANDROID_KEYSTORE_BASE64`：Keystore 文件的 Base64 编码字符串
- `ANDROID_KEYSTORE_PASSWORD`：Keystore 密码
- `ANDROID_KEY_ALIAS`：密钥别名（如 `zhige`）
- `ANDROID_KEY_PASSWORD`：密钥密码

### 3. 触发打包与手机下载安装

- **手动打包**：进入 GitHub 仓库 **Actions → Build Android APK → Run workflow**，构建完成后会自动发布到 **Releases**（手机可直接下载 `.apk` 安装），同时也会在本次运行页底部的 **Artifacts** 保留一份备份。
- **发版自动打包**：推送 `v*` 标签（如 `git tag v2.1.0 && git push origin v2.1.0`），工作流会自动编译并上传 APK 至对应 **GitHub Release**，手机直接访问 Releases 页面下载安装即可。
