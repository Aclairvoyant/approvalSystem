# 审批管理系统

一个完整的双向审批管理系统，支持移动端和后台管理。用户可以互相创建申请，对方可以在移动端或电脑端进行审批，支持图片上传，并能实时查看处理流程。

## 项目特点

✅ **双向审批**：只有互为对象的用户才能相互创建申请和审批
✅ **移动端优化**：专为手机设计的界面，支持离线操作
✅ **电脑管理后台**：使用 Arco Design 组件库
✅ **图片上传**：支持审批时上传图片，存储到阿里云 OSS
✅ **完整流程记录**：详细的时间线展示所有操作
✅ **多渠道通知**：支持短信和邮件通知
✅ **TypeScript**：前端使用完整的 TypeScript 类型支持

## 技术栈

### 后端
- **Framework**: Spring Boot 3.5.9
- **ORM**: MyBatis Plus 3.5.5
- **Database**: MySQL 8.0+
- **Authentication**: JWT + Spring Security
- **File Storage**: 阿里云 OSS
- **Notifications**: 阿里云短信 + 邮件（SMTP）

### 前端
- **Framework**: Vue 3 + TypeScript
- **Build**: Vite 5
- **Component**: Arco Design + Vant
- **State Management**: Pinia
- **Routing**: Vue Router 4
- **HTTP Client**: Axios

## 项目结构

```
approval-system/
├── database.sql              # 数据库初始化脚本
├── backend/
│   ├── pom.xml
│   ├── src/main/
│   │   ├── java/com/approval/system/
│   │   │   ├── ApprovalSystemApplication.java
│   │   │   ├── entity/           # 实体类
│   │   │   ├── dto/              # 数据传输对象
│   │   │   ├── mapper/           # MyBatis Mapper
│   │   │   ├── service/          # 业务逻辑层
│   │   │   ├── controller/       # 控制层
│   │   │   └── common/
│   │   │       ├── config/       # 配置文件
│   │   │       ├── utils/        # 工具类
│   │   │       ├── enums/        # 枚举
│   │   │       ├── exception/    # 异常处理
│   │   │       ├── response/     # 响应类
│   │   │       ├── security/     # 安全相关
│   │   │       └── schedule/     # 定时任务
│   │   └── resources/
│   │       └── application.yml   # 配置文件
│   └── pom.xml
├── frontend/
│   ├── package.json
│   ├── tsconfig.json
│   ├── vite.config.ts
│   ├── index.html
│   └── src/
│       ├── main.ts
│       ├── App.vue
│       ├── pages/
│       │   ├── auth/             # 认证页面
│       │   ├── mobile/           # 移动端页面
│       │   └── admin/            # 管理端页面
│       ├── layouts/              # 布局组件
│       ├── router/               # 路由配置
│       ├── store/                # 状态管理
│       ├── services/             # API 服务
│       └── env.d.ts
```

## 数据库表设计

### 核心表
- **users**: 用户信息表
- **user_relations**: 用户关系表（互为对象关系）
- **applications**: 申请单表
- **operation_logs**: 操作日志表（流程记录）
- **application_attachments**: 申请附件表
- **approval_attachments**: 审批附件表
- **notifications**: 通知记录表

## 安装使用

### Linux 一键部署

把完整项目放到 Linux 服务器，在项目根目录运行：

```bash
./deploy.sh
```

服务器需要 Bash、OpenSSL、已启动的 Docker Engine 和支持 `up --wait-timeout` 的 Docker Compose 插件。当前账号须能运行 `docker info`。首次构建需能访问容器镜像仓库、Maven Central 和 npm；不必在宿主机安装 Java、Maven、Node 或 MySQL。

脚本构建前后端，用 `database.sql` 初始化**新的** MySQL 数据卷，等数据库、API 和前端入口都就绪后才报告成功。默认只在服务器本机开放 **http://127.0.0.1:8080**。公网使用时让现有 HTTPS 反向代理将整个站点（含 `/ws/` 的 WebSocket 升级）转到该地址。数据库和后端不单独开放端口。

- **改端口或开放内网访问：** 首次运行可先执行 `./deploy.sh init`，在 `.approval/deploy.env` 修改 `APPROVAL_PORT` 和 `APPROVAL_BIND`（例如指定服务器内网 IP），再运行 `./deploy.sh`。该文件也保存首次生成的数据库密码和 JWT 密钥，请加密备份；不要用重新生成文件的方式轮换密码。
- **配置外部服务：** 在 `.approval/backend.env` 填入需要的 Spring 环境变量，每行一个 `KEY=value`。例如，上传使用 `ALIYUN_OSS_ENDPOINT`、`ALIYUN_OSS_ACCESSKEYID`、`ALIYUN_OSS_ACCESSKEYSECRET`、`ALIYUN_OSS_BUCKETNAME`、`ALIYUN_OSS_BUCKETURL`。SMTP 可在管理后台配置。改完重新运行 `./deploy.sh`；不要将凭据放入源码或镜像。
- **更新：** 先运行 `./deploy.sh backup`，更新项目文件，保留 `.approval/` 和 Docker 命名卷，再运行 `./deploy.sh`。脚本不覆盖数据或自动执行增量 SQL；**从旧版本升级时**，先按下节核实现有结构、暂停业务写入并应用所需迁移。不要在已有库上重新导入 `database.sql`。

```bash
./deploy.sh status         # 查看三项服务的运行和健康状态
./deploy.sh logs backend   # 查看后端日志，Ctrl+C 退出
./deploy.sh backup         # 一致性逻辑备份，输出 .approval/backups/*.sql.gz
./deploy.sh stop           # 停止服务，保留数据；./deploy.sh 再启动
```

部署使用项目名 `approval-system`，MySQL 和本地 `/uploads/` 分别存入独立命名卷。数据库备份不含本地上传、OSS 对象或密钥，须分别保存到服务器之外。恢复数据库时，在**新的隔离部署**执行 `./deploy.sh init`（或恢复原配置），只启动数据库，将备份导入该空业务库后再启动应用：

```bash
dc=(docker compose -p approval-system -f compose.yaml --env-file .approval/deploy.env)
"${dc[@]}" up -d --wait db
# 将下面的路径换成实际备份文件；导入会替换目标库里的同名表。
set -o pipefail
gzip -dc /path/to/approval-backup.sql.gz | "${dc[@]}" exec -T db sh -c \
  'MYSQL_PWD="$MYSQL_PASSWORD" exec mysql -u"$MYSQL_USER" "$MYSQL_DATABASE"'
# 若备份来自旧版本，先执行下节要求的迁移。
./deploy.sh
```

### 后端配置
1. **新装：只在空库运行基线（MySQL 8）**。请从仓库根目录执行：
```bash
mysql -u root -p < database.sql
```

**存量库不要重跑基线。** 本项目不会自动执行迁移。备份后暂停写入，核对已应用版本；曾使用旧基线而缺少评论或日常功能表的库，先在目标库执行 `V3__create_application_comments.sql` 和 `V5__add_daily_features.sql`。对于已具备 V11 结构的库，按下列顺序升级：

```sql
-- 有结果时，先与用户核实归属；不要自动删除账户或随意指定邮箱。
SELECT email, COUNT(*) AS n FROM users
WHERE email IS NOT NULL AND TRIM(email) <> '' GROUP BY email HAVING COUNT(*) > 1;
```
```bash
m=backend/src/main/resources/db/migration
mysql -u root -p approval_system < "$m/V12__unique_user_email.sql" &&
mysql -u root -p approval_system < "$m/V13__voice_upload_claim.sql" &&
mysql -u root -p approval_system < "$m/V14__notification_delivery_retries.sql"
```

2. **凭据放在运行环境，不放进 JAR。** 通过密钥管理器注入 `JWT_SECRET`、`SPRING_DATASOURCE_USERNAME`、`SPRING_DATASOURCE_PASSWORD`；数据库不在默认地址时另设 `SPRING_DATASOURCE_URL`。JWT 使用至少 32 字节的独立随机密钥（可用 `openssl rand -base64 48` 生成一次并安全保存）；同一部署的所有实例、每次重启均使用同一值。缺失或使用示例密钥会阻止启动，轮换会使已有会话需要重新登录。

已有私有 YAML 可作为**外部文件**继续使用。开发时在 `backend/` 下设置 `SPRING_CONFIG_ADDITIONAL_LOCATION=file:./src/main/resources/application.yml`，再运行下方命令。部署时改为服务器上受控文件的绝对路径。邮件可省略或在后台配置；需要上传、短信、语音或模型服务时，在外部配置原有 `aliyun.oss.*`、`aliyun.sms.*`、`ihuyi.voice.*`、`mimo.*`。新安装默认不开启语音电话。不要向他人发送私有 YAML、含该文件的旧 JAR 或 Maven 构建目录。

3. **启动后端（Java 17）**
```bash
cd backend
mvn package
java -jar target/approval-system-1.2.5.jar
```

### 前端配置

1. **安装依赖**
```bash
cd frontend
npm install
```

2. **开发模式**
```bash
npm run dev
```

3. **生产构建**
```bash
npm run build
npm run preview
```

## API 接口

### 认证相关
- `POST /api/auth/register` - 用户注册
- `POST /api/auth/login` - 用户登录
- `GET /api/auth/user-info` - 获取用户信息

### 申请管理
- `POST /api/applications` - 创建申请
- `GET /api/applications/my-applications` - 获取我的申请列表
- `GET /api/applications/pending` - 获取待审批列表
- `GET /api/applications/{id}` - 获取申请详情
- `POST /api/applications/{id}/approve` - 审批通过
- `POST /api/applications/{id}/reject` - 审批驳回

### 对象关系
- `POST /api/relations/request/{targetUserId}` - 发起对象申请
- `POST /api/relations/accept/{relatedUserId}` - 接受对象申请
- `POST /api/relations/reject/{relatedUserId}` - 拒绝对象申请
- `GET /api/relations/my-relations` - 获取我的对象列表
- `DELETE /api/relations/{relatedUserId}` - 删除对象关系

### 操作日志
- `GET /api/operation-logs/timeline/{applicationId}` - 获取申请的处理流程

### 附件管理
- `POST /api/attachments/application/{applicationId}` - 上传申请附件
- `POST /api/attachments/approval/{applicationId}` - 上传审批附件
- `GET /api/attachments/application/{applicationId}` - 获取申请附件列表
- `GET /api/attachments/approval/{applicationId}` - 获取审批附件列表
- `DELETE /api/attachments/application/{attachmentId}` - 删除申请附件
- `DELETE /api/attachments/approval/{attachmentId}` - 删除审批附件

## 功能流程

### 基本使用流程

1. **注册/登录**
   - 用户注册账号后登录系统

2. **添加对象**
   - 搜索并添加另一个用户为对象
   - 对方接受或拒绝申请
   - 建立互为对象关系

3. **创建申请**
   - 在对象列表中选择审批人
   - 填写事项标题、描述、备注
   - 可选上传图片附件
   - 提交申请

4. **审批流程**
   - 审批人收到申请通知（短信/邮件）
   - 在移动端查看申请详情
   - 查看完整的处理时间线
   - 填写审批意见，可选上传图片
   - 选择批准或驳回

5. **查看结果**
   - 申请人可查看审批结果
   - 实时看到完整的处理流程
   - 所有操作记录都保存在时间线中

## 系统特性

### 移动端优势
- ✅ 响应式设计，适配各种屏幕
- ✅ 底部导航栏快速切换功能
- ✅ 直观的申请卡片展示
- ✅ 一键审批操作
- ✅ 清晰的时间线流程展示

### 后台管理
- ✅ 统计仪表盘
- ✅ 申请数据管理
- ✅ 用户管理
- ✅ 通知记录查询
- ✅ Arco Design 专业外观

### 安全特性
- ✅ JWT 身份验证
- ✅ Spring Security 权限控制
- ✅ 对象关系验证（只有互为对象才能申请）
- ✅ 申请人和审批人权限隔离
- ✅ 密码加密存储

### 通知功能
- ✅ 申请创建时通知
- ✅ 审批完成时通知
- ✅ 支持短信通知
- ✅ 支持邮件通知
- ✅ 异步处理，不阻塞主流程

## 开发指南

### 添加新的 API 端点

1. 在 `entity` 包创建实体类
2. 在 `mapper` 包创建 Mapper 接口
3. 在 `service` 包创建 Service 接口和实现
4. 在 `controller` 包创建 Controller
5. 在前端 `services/api.ts` 添加 API 调用

### 前端页面开发

1. 创建 `.vue` 文件（使用 `<script setup lang="ts">`）
2. 使用 TypeScript 定义类型
3. 使用 Pinia store 管理状态
4. 使用 Arco Design 或 Vant 组件
5. 在 router 中配置路由

## 常见问题

**Q: 如何配置阿里云 OSS？**
A: 需要在阿里云创建 OSS bucket，获取 AccessKey，然后在 application.yml 中配置。

**Q: 短信和邮件如何配置？**
A: 短信使用阿里云短信服务，需要创建签名和模板。邮件使用 SMTP，可使用 QQ 邮箱或其他支持 SMTP 的邮箱。

**Q: 怎样修改前端的样式？**
A: 编辑各个 `.vue` 文件的 `<style scoped>` 部分，或修改 `variables.scss` 全局样式。

**Q: 如何添加新的通知渠道？**
A: 在 `INotificationService` 中添加新的通知方法，在 `NotificationServiceImpl` 实现，然后在需要通知的地方调用。

## 许可证

MIT

## 作者

Claude Code
