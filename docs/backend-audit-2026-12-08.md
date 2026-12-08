# 后端缺陷排查 · 2026-12-08

## 修复与验收

本轮已修复下方原始审计的 27 项问题，改动在本地工作区，尚未部署。原始清单保留排查时的证据，行号对应修复前。

| 原审计编号 | 修复后的行为 |
| --- | --- |
| 1、2、6 | 新包只含公开默认配置；缺失或使用示例签名密钥时拒绝启动。新装基线可独立建库；普通资料更新不再改邮箱，验证换绑和注册受数据库唯一键约束。 |
| 3、4、5、13–16 | 关系建立和审批决策在事务内串行校验；迟到的转写不改审批状态。无效录音不建草稿，上传尝试不能重复提交；成功时同事务记录状态与时间线。删除附件先删除 OSS 对象，失败保留记录供重试。 |
| 7、11、12、17、23、24 | 验证码不写日志；共享待办保留参与人并支持清空日期。评论校验父节点，删除后保留有回复的占位。SMTP 可选，审批通知先记录再发送；按原渠道退避，最多尝试四次，期限统一按数据库 UTC 计算。 |
| 8–10、18–22、25–27 | 三类游戏的房间订阅、指令和任务操作按成员隔离。飞行棋历史、任务和广播共用走棋结果，心跳不写棋盘；限时任务和空闲对局会到期。五子棋处理过时悔棋、满盘平局；麻将续局清空上局结束时间。 |

**验收证据**

- Java 17 离线执行 `mvn -o -f backend/pom.xml package`：265 项通过，0 失败、0 错误、0 跳过。1.2.5 可执行 JAR 的应用配置条目只有 `BOOT-INF/classes/application.properties`。
- MySQL 8.0.31 空库成功建出 23 张表，实际写入并读回评论、待办、事件和模板。另从旧基线补 V3、V5 并执行 V12–V14，核对两条安装路径的表、列类型及可空性一致；两个历史空邮箱均转为 NULL。
- 隔离 MySQL 集成验证：竞争邀请只建立一段关系；批准和驳回竞争只提交一次决策；迟到转写与旧上传回调不回退状态。游戏任务到期边界、通知跨时区抢占与退避也有单独验证。
- 在回环地址启动打包服务，走通健康检查、注册、登录、资料更新、建立对象关系、创建申请、批准和查询终态；前端生产构建通过。

**上线前**：按 [README](../README.md#后端配置) 备份、核实重复邮箱并升级存量库。若旧 JAR 曾离开受控环境，核对分发记录并轮换实际暴露的凭据；更换 JWT 密钥后需重新登录。核查旧验证码日志的访问范围。新实现不会自动重投无法区分语音与短信的历史失败记录。本次未操作生产库、未验证真实 OSS、邮件、短信、语音电话或模型供应商的连通性。

## 原始排查

**发布判断：部署前先处理凭据、房间与账号权限、对象关系和审批状态一致性。新装环境还需修复数据库基线。** 本报告针对当前工作区（含未提交改动）。现有 Maven 测试 **238 项通过，0 失败、0 错误、0 跳过**。以下第 2 项有隔离数据库实测，其余按源码、配置和调用链判断；并发影响指特定交错下的后果，不是已在线上观测到的事件。

## P1：部署或核心业务的阻断项

1. **本机 JWT 使用示例签名密钥，其他服务凭据也写在打包资源目录。** `backend/src/main/resources/application.yml` 第 85 行；[JwtUtils:19](../backend/src/main/java/com/approval/system/common/utils/JwtUtils.java#L19)。该文件被 Git 忽略，但现有本机 1.2.4 JAR 的资源清单中确实包含 `BOOT-INF/classes/application.yml`。未核实该旧包的值或是否分发。不要分发含真实凭据的配置；生产签名密钥改用独立随机值，并拒绝示例值启动。核对已分发制品，轮换其中实际暴露的凭据。更换 JWT 密钥需安排重新登录。
2. **文档规定的初始化方式不能建出完整数据库。** 在独立、禁用网络监听的 **MySQL 8.0.31** 空实例按 [README](../README.md#L95) 导入，得到 `ERROR 1060 (42S21) at line 438: Duplicate column name 'task_positions'`。两列在 [建表](../database.sql#L174) 时已声明，又在[脚本末尾](../database.sql#L438)添加。导入后实际只有 19 张表，缺 `application_comments`、`daily_items`、`couple_events`、`application_templates`；相应 DDL 只在 [V3](../backend/src/main/resources/db/migration/V3__create_application_comments.sql) 和 [V5](../backend/src/main/resources/db/migration/V5__add_daily_features.sql)，POM 未接入自动迁移。验收：从空库执行文档命令，退出码为 0，再实际读写这四类业务。存量库单独升级，不直接重跑基线。
3. **同一人能建立两个对象关系，且普通审批未复查关系。** [UserRelationServiceImpl:68](../backend/src/main/java/com/approval/system/service/impl/UserRelationServiceImpl.java#L68) 接受邀请只检查接收方；发起人的两份待处理邀请即使先后被接受，也能形成两段有效关系。唯一键只限制有向用户对。[ApplicationServiceImpl:232](../backend/src/main/java/com/approval/system/service/impl/ApplicationServiceImpl.java#L232) 的普通同意和驳回仅核对指定审批人，因此解除关系前创建的待办仍可被原对象处理。创建关系检查在控制器、业务写入在另一个事务。接受时串行校验双方；普通创建和审批在服务事务中校验有效关系，保留管理员代审和历史阅读的独立规则。
4. **批准、驳回、撤回和编辑可互相覆盖。** [ApplicationServiceImpl:197](../backend/src/main/java/com/approval/system/service/impl/ApplicationServiceImpl.java#L197)、[ApplicationServiceImpl:284](../backend/src/main/java/com/approval/system/service/impl/ApplicationServiceImpl.java#L284)。各路径先读待审批状态，再只按主键写入；没有版本条件或行锁。同一张单的两次决策都可能成功、都写日志并发通知，库里只保留最后一次；并发编辑还可能把终态改回待审批。验收：同一单并发决策只有一次成功，终态、决策日志和通知一致。
5. **语音转写可能撤销刚完成的审批。** [VoiceApplicationProcessor:198](../backend/src/main/java/com/approval/system/service/impl/VoiceApplicationProcessor.java#L198) 下载和识别前已持有完整申请对象，第 212 行把旧对象整行更新。识别期间若已批准，转写返回可以把旧的待审批状态写回，而审批日志和通知仍显示已批准。只更新转写字段；回归应让识别在审批提交后才返回，并检查最终状态。
6. **资料更新绕开了换绑邮箱的验证。** [UserServiceImpl:143](../backend/src/main/java/com/approval/system/service/impl/UserServiceImpl.java#L143) 直接写邮箱；专用[换绑流程](../backend/src/main/java/com/approval/system/controller/AuthController.java#L176)却要求密码和邮箱验证码。注册也不检查邮箱唯一性，基线的 `users.email` 没有唯一键；有重复值时，管理员按邮箱查单条用户可能异常。让非管理员所有邮箱变更共用验证流程，处理历史重复后再加唯一约束。
7. **邮箱验证码写进 INFO 日志。** [EmailServiceImpl:109](../backend/src/main/java/com/approval/system/service/impl/EmailServiceImpl.java#L109) 同时记录收件人和有效验证码。移除验证码参数，并核对已有日志和日志平台的访问范围；验收应覆盖发送成功的日志内容。
8. **飞行棋房间的实时消息和任务记录缺少成员隔离。** [GameSubscriptionInterceptor:47](../backend/src/main/java/com/approval/system/websocket/GameSubscriptionInterceptor.java#L47) 只校验五子棋和麻将订阅；飞行棋也向房间广播玩家、任务和完成备注。[GameTaskController:152](../backend/src/main/java/com/approval/system/controller/GameTaskController.java#L152) 查询历史与当前任务时没有取当前用户；对应 Service 只按游戏 ID 查询。飞行棋心跳也未校验成员。把飞行棋 HTTP、订阅和心跳统一接到同一成员判断；房外账号不能读记录、收到广播或刷新活跃时间。
9. **客户端向消息代理投递消息缺少方向限制。** [WebSocketConfig:41](../backend/src/main/java/com/approval/system/common/config/WebSocketConfig.java#L41) 开启广播和队列代理；[GameSubscriptionInterceptor:40](../backend/src/main/java/com/approval/system/websocket/GameSubscriptionInterceptor.java#L40) 校验连接与部分订阅，但不限制客户端向服务端广播目的地发送消息。房间界面因而可能接收非服务端产生的事件。入站仅允许客户端向业务处理器发指令；保留服务端广播及合法的房间订阅。
10. **游戏心跳可能覆盖棋盘。** [GameServiceImpl:483](../backend/src/main/java/com/approval/system/service/impl/GameServiceImpl.java#L483) 和 [GobangServiceImpl:364](../backend/src/main/java/com/approval/system/service/impl/GobangServiceImpl.java#L364) 为刷新时间先读取完整游戏，再整行更新。心跳读旧棋盘、玩家走棋提交、心跳最后写入时，已落的棋和当前回合可能倒退，走棋历史却还在。心跳只更新自己的时间列；关键验收是心跳和落子交错后棋盘与历史仍一致。

## P2：功能错误、遗漏和数据残留

11. **共享待办由对方编辑后，会从对方列表消失。** [DailyItemServiceImpl:60](../backend/src/main/java/com/approval/system/service/impl/DailyItemServiceImpl.java#L60) 在未传 `partnerId` 时以编辑者为基准重新查对象。A 创建并分享给 B，B 从移动端只改标题，保存后 `creator_id` 与 `partner_id` 都变为 A。保留原参与者，除非显式变更。同一更新的日期置空也走默认跳过 null 的 `updateById`，所以清除日期后刷新会恢复旧日期。
12. **回复可能保存成功却无法显示。** [ApplicationCommentServiceImpl:33](../backend/src/main/java/com/approval/system/service/impl/ApplicationCommentServiceImpl.java#L33) 不校验父评论存在且属于同一申请；第 81 行删除父评论时只移除父节点，组树时又丢弃找不到父节点的回复。应拒绝无效父引用，并明确删除父节点后保留占位或连同子树删除。
13. **无效录音也会留下“上传中”的草稿。** [ApplicationController:77](../backend/src/main/java/com/approval/system/controller/ApplicationController.java#L77) 先单独提交草稿事务，才校验 multipart 文件。空文件或格式错误会返回失败，但已有草稿和创建日志，且没有上传任务能让它结束。先校验并读取音频，再提交草稿和任务。
14. **语音上传重试不能保证只生效一次。** [VoiceApplicationProcessor:127](../backend/src/main/java/com/approval/system/service/impl/VoiceApplicationProcessor.java#L127) 将“上传中”也视为可接收新上传；两个任务可以分别保存附件，之后才复查状态。并发时可能多存音频、重复提交事件；失败后重试的清错操作又用默认跳过 null 的整行更新，旧错误可留在已就绪记录。按上传尝试标识占用草稿，原子结束该次尝试，显式清空旧错误。
15. **语音草稿转待审批缺一条时间线记录。** [VoiceApplicationProcessor:105](../backend/src/main/java/com/approval/system/service/impl/VoiceApplicationProcessor.java#L105) 写草稿创建日志；第 167 行改为待审批后只发通知事件，未记录这次状态变化。成功路径应在同一数据库事务写入待审批状态和流转日志，然后通知。
16. **删除附件不删除 OSS 文件。** [ApplicationAttachmentServiceImpl:84](../backend/src/main/java/com/approval/system/service/impl/ApplicationAttachmentServiceImpl.java#L84)、[ApprovalAttachmentServiceImpl:67](../backend/src/main/java/com/approval/system/service/impl/ApprovalAttachmentServiceImpl.java#L67) 都只删数据库记录，删除对象的调用被注释；上传时也没存对象键。界面显示删除后，旧文件仍存储在 OSS，在原有读取权限下可能仍可访问。保存对象键，并为对象删除失败保留可重试的清理记录。
17. **审批邮件可能已发出，后台却没有投递记录。** [ApplicationNotifier:221](../backend/src/main/java/com/approval/system/service/notification/ApplicationNotifier.java#L221) 把前缀拼到原标题前；申请允许 255 字符，而 [通知标题列](../database.sql#L73) 也只有 255。MySQL 严格模式下，合法长标题会在发信后的写记录步骤报错。按字段容量构造记录，回归用最大合法标题。
18. **五子棋可接受已经过时的悔棋。** [GobangServiceImpl:161](../backend/src/main/java/com/approval/system/service/impl/GobangServiceImpl.java#L161) 在有待处理请求时仍能落子；第 275 行接受请求时按原步号移除，不验证它仍是最新有效落子，后续棋子却保留。与[规则](superpowers/specs/2026-06-05-gobang-game-design.md#L116)不符。等待回应时禁止落子，或在新落子后原子失效旧请求。
19. **飞行棋实际任务和移动历史使用两套分配规则。** [GameServiceImpl:350](../backend/src/main/java/com/approval/system/service/impl/GameServiceImpl.java#L350) 按引擎固定位置另选随机任务写历史；[GameWebSocketController:172](../backend/src/main/java/com/approval/system/websocket/GameWebSocketController.java#L172) 按本局自定义位置及预分配任务实际触发。自定义格可实际触发任务但历史为空；同一格也可能记录两个不同任务 ID。移动、任务记录和广播应消费同一个判定结果。
20. **限时任务不会自动到期。** [GameTaskRecordServiceImpl:137](../backend/src/main/java/com/approval/system/service/impl/GameTaskRecordServiceImpl.java#L137) 定义了超时检查，但后端没有生产调用点；`getCurrentTask` 仍返回超期记录，而 `triggerTask` 会因此跳过后续任务。把到期处理接入查询/调度并做条件更新；时限单位统一为前端已使用的秒。
21. **未操作的飞行棋对局可能永不过期。** [GameServiceImpl:185](../backend/src/main/java/com/approval/system/service/impl/GameServiceImpl.java#L185) 开局设置开始时间但未设最后操作时间；[GameScheduler:73](../backend/src/main/java/com/approval/system/schedule/GameScheduler.java#L73) 只查最后操作时间早于两小时前的记录。双方开局后立即离开、未掷骰且无心跳时，空值不会命中。以开始时间兜底，更新时再次检查状态和活跃时间。
22. **飞行棋完成/放弃任务时可把消息发错房间。** [GameWebSocketController:274](../backend/src/main/java/com/approval/system/websocket/GameWebSocketController.java#L274) 按任务记录和执行人修改状态，却按消息中的房间号广播，没有核对记录所属房间。由持久化记录确定广播房间，或在修改前校验二者一致。
23. **缺省 SMTP 配置会影响整站启动。** [EmailServiceImpl:28](../backend/src/main/java/com/approval/system/service/impl/EmailServiceImpl.java#L28) 用四个没有缺省值的配置占位符注入 SMTP，而项目约定邮件可选；即使希望随后在后台配置邮件，缺少这些属性也会在构造 Bean 时失败。允许邮件未配置，只有实际发送时报告不可用。
24. **失败的审批通知不会被定时器重试。** [NotificationServiceImpl:96](../backend/src/main/java/com/approval/system/service/impl/NotificationServiceImpl.java#L96) 的调度查询只取待发送；审批通知投递失败后直接创建失败记录。若外部邮件服务短暂不可用，恢复后该通知仍不会送达。实现有次数上限和退避的重试，并区分真实语音和短信渠道，避免重试时换渠道。
25. **飞行棋移动广播把起点固定为基地。** [GameWebSocketController:168](../backend/src/main/java/com/approval/system/websocket/GameWebSocketController.java#L168) 构造移动消息时始终给起点传 0，即使这枚棋子已经离开基地。用同一次走棋实际保存的起止位置构造广播；第二次移动时事件起点应等于第一次的落点。
26. **麻将续局会带出上一局的结束时间。** [MahjongServiceImpl:383](../backend/src/main/java/com/approval/system/service/impl/MahjongServiceImpl.java#L383) 把房间改回进行中，但不清除第 435 行结算保存的 `endedAt`；第 534 行又将其放入响应。开始下一局时显式把结束时间清空，并检查刷新后的响应。
27. **五子棋满盘无五连时不能正常结束。** [GobangServiceImpl:173](../backend/src/main/java/com/approval/system/service/impl/GobangServiceImpl.java#L173) 落子只分“有五连”和“换下一方”，满盘平局仍是进行中，但已无空点可落。最后一个空点落下后，若无人获胜应结算为平局。

## 验证边界与修复次序

- 测试使用当前工作区直接执行 `mvn -o -f backend/pom.xml test`；未改业务代码、测试和数据库脚本。数据库基线验证使用单独的临时实例，未读取业务数据。
- 未验证生产配置、实际凭据有效性或外部 OSS、SMTP、短信、语音电话、模型服务的可用性；未对运行中服务做权限探测，也未对并发场景做压力测试。
- 建议先处理凭据与房间/账号隔离，并行修复建库基线；随后用真实 MySQL 的事务测试锁定对象关系和审批唯一终态，再处理语音、共享数据与游戏状态。不应把现有测试全部通过当作这些缺陷已经关闭。
