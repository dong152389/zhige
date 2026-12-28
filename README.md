# 知阁（ZhiGe）

纯粹、克制、现代高质感的**单站个人笔记与技术博客系统**——首页展示极简现代博客门面与最新文章，点进正文即呈现「**顶栏（Logo+名称 / 账户）+ 左目录 + 中正文 + 右大纲**」三栏文档站，站长登录后支持**原地管理目录、原地切换 CodeMirror 6 写作与发布**。

> 第一版多租户语雀式原型已完整归档在 Git 分支 `archive/v1` 与标签 `v1.0.0`。  
> 详细技术方案请见 [docs/TECH_SPEC.md](./docs/TECH_SPEC.md)，协作规范请见 [AGENTS.md](./AGENTS.md)。

## 技术栈

- **后端（`zhige/`）**：Java 25 · Spring Boot 4 (`4.0.11`) · Maven 3.9 · MyBatis-Plus (`3.5.19`) · Lombok · Hutool · MySQL 8（手动执行 SQL）· Redis 7 · Meilisearch/MySQL 双策略检索 · Storage 抽象（Local / S3 兼容 Silo·MinIO·OSS）
- **前端（`zhige-ui/`）**：Vue 3 · TypeScript · Vite · Pinia · Vue Router 4 · Tailwind CSS · Naive UI · CodeMirror 6 · `markdown-it` · Shiki 4 · Mermaid 13 · KaTeX · DOMPurify
- **部署（`deploy/`）**：Docker · Docker Compose · Nginx

## 目录结构

```text
├── docs/TECH_SPEC.md   # V2 技术设计方案
├── AGENTS.md           # 研发规范与边界约束
├── sql/                # 手动执行的 MySQL 建表与初始化脚本（不使用 Flyway）
├── zhige/              # Spring Boot 4 REST API
├── zhige-ui/           # Vue 3 + Vite SPA
└── deploy/             # Dockerfile、docker-compose.yml、Nginx 配置、环境变量模板
```

## 本地开发启动

### 1. 手动初始化数据库
在 MySQL 8 中依次手动执行建表脚本和初始管理员脚本（默认管理员：`admin` / `admin`，上线请及时修改）：

```powershell
Get-Content sql/01_init_schema.sql -Raw | mysql -u root -p
Get-Content sql/02_seed_admin.sql -Raw | mysql -u root -p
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

访问 `http://localhost:5173`，点击右上角账户登录 `admin` / `admin` 即可原地新建目录与写作。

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
