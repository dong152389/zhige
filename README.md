# 知阁（ZhiGe）

面向公众开放注册的多租户云端知识库平台（对标语雀 SaaS 模式），阅读端采用现代升级版 VuePress 三栏文档站骨架，视觉由平台统一把控（Mintlify / 现代 VitePress / Linear 美学）。

详细技术蓝图请见 [docs/TECH_SPEC.md](./docs/TECH_SPEC.md)，开发协作规范请见 [AGENTS.md](./AGENTS.md)。

## 技术栈

- **后端（`zhige/`）**：Java 25 · Spring Boot 4 (`4.0.11`) · Maven 3.9 · MyBatis-Plus (`mybatis-plus-spring-boot4-starter`) · Lombok · Hutool · MySQL 8（手动执行 SQL）· Redis 7 · Meilisearch · Storage 抽象（Local / S3）
- **前端（`zhige-ui/`）**：Vue 3 · TypeScript · Vite · Pinia · Vue Router 4 · Tailwind CSS · Naive UI · CodeMirror 6 · `markdown-it` · Shiki · Mermaid · KaTeX · DOMPurify
- **部署（`deploy/`）**：Docker · Docker Compose · Nginx

## 目录结构

```text
├── docs/TECH_SPEC.md   # 权威技术设计方案
├── AGENTS.md           # 研发规范与边界约束
├── sql/                # 手动执行的 MySQL 建表与变更脚本（01_init_schema.sql）
├── zhige/              # Spring Boot 4 REST API
├── zhige-ui/           # Vue 3 + Vite SPA
└── deploy/             # Dockerfile、docker-compose.yml、Nginx 配置、环境变量模板
```

## 本地开发启动（无 Docker）

### 1. 环境要求
- JDK 25（本机参考路径：`C:\Program Files\Java\jdk-25.0.5.1`）
- Maven 3.9+
- Node.js 24+ / npm
- 可访问的 MySQL 8、Redis 7（Meilisearch 可选，默认可配置 `zhige.search.provider=mysql` 降级）

### 2. 初始化数据库与后端启动

首次启动前，在 MySQL 8 中手动执行建表脚本 `sql/01_init_schema.sql`：

```powershell
Get-Content sql/01_init_schema.sql -Raw | mysql -u root -p
```

复制本地配置模板并填写真实连接信息（`application-local.yml` 已加入 `.gitignore`，切勿提交）：

```powershell
Copy-Item zhige/src/main/resources/application-local.yml.example zhige/src/main/resources/application-local.yml
```

切换至 JDK 25 并运行测试、打包或启动：

```powershell
$env:JAVA_HOME='C:\Program Files\Java\jdk-25.0.5.1'
$env:Path="$env:JAVA_HOME\bin;$env:Path"

cd zhige
mvn test
mvn -DskipTests package
mvn spring-boot:run -Dspring-boot.run.profiles=local
```

默认监听 `http://localhost:8080`，健康检查端点：`GET http://localhost:8080/api/health`。

### 3. 前端启动

```powershell
cd zhige-ui
npm install
npm run dev
```

## Docker Compose 生产部署

1. 进入 `deploy/` 并复制环境变量模板：

```bash
cd deploy
cp .env.example .env
# 编辑 .env，务必替换所有强密码与 JWT / Meilisearch 密钥
```

2. 构建并启动全部服务（MySQL 8、Redis 7、Meilisearch、后端、前端 Nginx）：

```bash
docker compose up -d --build
```

3. 查看状态与健康检查：

```bash
docker compose ps
curl http://localhost/api/health
```
