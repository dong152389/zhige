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
├── android/            # 轻量原生 Android WebView 客户端工程（支持 GitHub Actions 自动打包 APK）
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

## Android 客户端打包（GitHub Actions 自动构建 APK）

仓库内置轻量原生 Android WebView 客户端（`android/`）与自动打包工作流 [`.github/workflows/android-apk.yml`](.github/workflows/android-apk.yml)，直接承载已部署的知阁站点，无需改动前后端接口与防盗链配置，网页端更新后手机端即刻生效。

### 1. 配置必填站点地址

在 GitHub 仓库的 **Settings → Secrets and variables → Actions** 中新增变量或密钥（二选一，推荐放 **Secrets** 避免公开）：

- `ZHIGE_APP_URL`：已部署的知阁公网地址（例如 `https://notes.example.com`，不带末尾斜杠）。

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

- **手动打包**：进入 GitHub 仓库 **Actions → Build Android APK → Run workflow**，构建完成后在页面底部的 **Artifacts** 下载 `zhige-android-*.zip` 解压得到 APK（勾选 `create_release` 可同步发布到 Releases）。
- **发版自动打包**：推送 `v*` 标签（如 `git tag v2.1.0 && git push origin v2.1.0`），工作流会自动编译并上传 APK 至对应 **GitHub Release**，手机直接访问 Releases 页面下载安装即可。
