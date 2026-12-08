-- 创建数据库
CREATE DATABASE IF NOT EXISTS approval_system DEFAULT CHARACTER SET utf8mb4 COLLATE utf8mb4_unicode_ci;

USE approval_system;

-- 用户表
CREATE TABLE users (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '用户ID',
  username VARCHAR(50) NOT NULL UNIQUE COMMENT '用户名',
  phone VARCHAR(20) NOT NULL UNIQUE COMMENT '手机号',
  email VARCHAR(100) COMMENT '邮箱',
  password VARCHAR(255) NOT NULL COMMENT '密码（加密）',
  real_name VARCHAR(50) COMMENT '真实姓名',
  avatar VARCHAR(255) COMMENT '头像URL',
  role TINYINT DEFAULT 0 COMMENT '角色：0=普通用户，1=管理员',
  voice_notification_enabled TINYINT DEFAULT 0 COMMENT '语音通知权限：0=禁用，1=启用',
  status TINYINT DEFAULT 1 COMMENT '用户状态：1=正常，0=禁用',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  INDEX idx_username (username),
  UNIQUE KEY uk_users_email (email),
  INDEX idx_phone (phone)
) COMMENT='用户表';

-- 用户关系表（双向对象关系）
CREATE TABLE user_relations (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '关系ID',
  user_id BIGINT NOT NULL COMMENT '用户A的ID',
  related_user_id BIGINT NOT NULL COMMENT '用户B的ID',
  relation_type TINYINT DEFAULT 1 COMMENT '关系类型：1=申请中，2=已互为对象',
  requester_id BIGINT NOT NULL COMMENT '谁发起的申请：user_id或related_user_id',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  UNIQUE KEY unique_relation (user_id, related_user_id),
  FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  FOREIGN KEY (related_user_id) REFERENCES users(id) ON DELETE CASCADE,
  FOREIGN KEY (requester_id) REFERENCES users(id) ON DELETE CASCADE,
  INDEX idx_user_id (user_id),
  INDEX idx_related_user_id (related_user_id),
  INDEX idx_relation_type (relation_type)
) COMMENT='用户关系表';

-- 申请单表
CREATE TABLE applications (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '申请ID',
  applicant_id BIGINT NOT NULL COMMENT '申请人ID',
  approver_id BIGINT NOT NULL COMMENT '审批人ID',
  app_type TINYINT NOT NULL DEFAULT 1 COMMENT '申请类型：1=普通申请，2=语音申请',
  title VARCHAR(255) NOT NULL COMMENT '事项标题',
  description LONGTEXT COMMENT '事项描述/理由',
  remark VARCHAR(500) COMMENT '备注',
  voice_transcript LONGTEXT COMMENT '语音申请ASR转写文本',
  voice_status TINYINT NOT NULL DEFAULT 0 COMMENT '语音上传状态: 0=none,1=uploading,2=ready,3=failed',
  voice_upload_error VARCHAR(500) COMMENT '语音上传失败信息',
  voice_upload_attempt CHAR(36) NULL,
  voice_upload_claimed_at DATETIME NULL,
  status TINYINT DEFAULT 1 COMMENT '申请状态：1=待审批，2=已批准，3=已驳回，4=草稿',
  reject_reason VARCHAR(500) COMMENT '驳回原因',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  approved_at DATETIME COMMENT '审批时间',
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  FOREIGN KEY (applicant_id) REFERENCES users(id) ON DELETE CASCADE,
  FOREIGN KEY (approver_id) REFERENCES users(id) ON DELETE CASCADE,
  INDEX idx_applicant_id (applicant_id),
  INDEX idx_approver_id (approver_id),
  INDEX idx_status (status),
  INDEX idx_created_at (created_at)
) COMMENT='申请单表';

-- 通知表（短信和邮件记录）
CREATE TABLE notifications (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '通知ID',
  application_id BIGINT NOT NULL COMMENT '申请ID',
  notify_user_id BIGINT NOT NULL COMMENT '接收通知的用户ID',
  notify_type TINYINT NOT NULL COMMENT '通知方式：1=短信，2=邮件，3=APP推送，4=语音',
  notify_title VARCHAR(255) COMMENT '通知标题',
  notify_content LONGTEXT COMMENT '通知内容',
  phone VARCHAR(20) COMMENT '接收的手机号',
  email VARCHAR(100) COMMENT '接收的邮箱',
  send_status TINYINT DEFAULT 1 COMMENT '发送状态：1=待发送，2=已发送，3=发送失败',
  send_error VARCHAR(500) COMMENT '发送失败原因',
  attempt_count INT NOT NULL DEFAULT 0,
  next_attempt_at DATETIME NULL,
  delivery_payload TEXT NULL,
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  sent_at DATETIME COMMENT '发送时间',
  FOREIGN KEY (application_id) REFERENCES applications(id) ON DELETE CASCADE,
  FOREIGN KEY (notify_user_id) REFERENCES users(id) ON DELETE CASCADE,
  INDEX idx_notify_user_id (notify_user_id),
  INDEX idx_send_status (send_status),
  INDEX idx_notification_due (send_status, next_attempt_at, id),
  INDEX idx_created_at (created_at)
) COMMENT='通知记录表';

-- 操作日志表（用于流程时间线记录）
CREATE TABLE operation_logs (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '日志ID',
  application_id BIGINT NOT NULL COMMENT '申请ID',
  operator_id BIGINT NOT NULL COMMENT '操作人ID',
  operation_type TINYINT NOT NULL COMMENT '操作类型：1=创建，2=审批通过，3=驳回，4=修改，5=取消',
  old_status TINYINT COMMENT '旧状态',
  new_status TINYINT COMMENT '新状态',
  operation_detail VARCHAR(500) COMMENT '操作详情/备注',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
  FOREIGN KEY (application_id) REFERENCES applications(id) ON DELETE CASCADE,
  FOREIGN KEY (operator_id) REFERENCES users(id) ON DELETE CASCADE,
  INDEX idx_application_id (application_id),
  INDEX idx_created_at (created_at)
) COMMENT='操作日志表';

-- 系统运行配置表（后台可编辑的邮件与语音模型配置）
CREATE TABLE system_settings (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '配置ID',
  setting_key VARCHAR(100) NOT NULL COMMENT '配置键',
  setting_value TEXT COMMENT '配置值',
  `sensitive` TINYINT NOT NULL DEFAULT 0 COMMENT '是否敏感配置',
  description VARCHAR(255) COMMENT '配置说明',
  updated_by BIGINT COMMENT '最后更新管理员ID',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  UNIQUE KEY uk_system_settings_key (setting_key),
  INDEX idx_system_settings_updated_at (updated_at)
) COMMENT='系统运行配置表';

-- 申请附件表（存储图片等附件）
CREATE TABLE application_attachments (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '附件ID',
  application_id BIGINT NOT NULL COMMENT '申请ID',
  file_name VARCHAR(255) NOT NULL COMMENT '原始文件名',
  file_url VARCHAR(500) NOT NULL COMMENT '文件URL（OSS地址）',
  file_type VARCHAR(50) COMMENT '文件类型',
  file_size BIGINT COMMENT '文件大小（字节）',
  oss_key VARCHAR(500) COMMENT 'OSS中的对象键',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
  FOREIGN KEY (application_id) REFERENCES applications(id) ON DELETE CASCADE,
  INDEX idx_application_id (application_id),
  INDEX idx_created_at (created_at)
) COMMENT='申请附件表';

-- 审批附件表（存储审批时上传的图片）
CREATE TABLE approval_attachments (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '附件ID',
  application_id BIGINT NOT NULL COMMENT '申请ID',
  operation_log_id BIGINT COMMENT '操作日志ID',
  operator_id BIGINT NOT NULL COMMENT '上传者ID',
  file_name VARCHAR(255) NOT NULL COMMENT '原始文件名',
  file_url VARCHAR(500) NOT NULL COMMENT '文件URL（OSS地址）',
  file_type VARCHAR(50) COMMENT '文件类型',
  file_size BIGINT COMMENT '文件大小（字节）',
  oss_key VARCHAR(500) COMMENT 'OSS中的对象键',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '上传时间',
  FOREIGN KEY (application_id) REFERENCES applications(id) ON DELETE CASCADE,
  FOREIGN KEY (operator_id) REFERENCES users(id) ON DELETE CASCADE,
  INDEX idx_application_id (application_id),
  INDEX idx_operator_id (operator_id),
  INDEX idx_created_at (created_at)
) COMMENT='审批附件表';

-- 创建索引以提高查询性能
CREATE INDEX idx_applications_applicant_approver ON applications(applicant_id, approver_id);
CREATE INDEX idx_applications_approver_status ON applications(approver_id, status);

-- ============================================
-- 游戏系统相关表
-- ============================================

-- 游戏表（飞行棋游戏）
CREATE TABLE games (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '游戏ID',
  game_code VARCHAR(20) NOT NULL UNIQUE COMMENT '游戏房间号（6位随机码）',
  player1_id BIGINT NOT NULL COMMENT '玩家1（房主）ID',
  player2_id BIGINT COMMENT '玩家2 ID（未加入时为NULL）',
  current_turn TINYINT DEFAULT 1 COMMENT '当前轮到谁：1=玩家1，2=玩家2',
  game_status TINYINT DEFAULT 1 COMMENT '游戏状态：1=等待加入，2=游戏中，3=已结束，4=已取消',
  winner_id BIGINT COMMENT '获胜者ID',
  board_data JSON COMMENT '棋盘状态（JSON格式存储所有棋子位置）',
  player1_pieces JSON COMMENT '玩家1的4个棋子位置数组 [0,0,0,0]',
  player2_pieces JSON COMMENT '玩家2的4个棋子位置数组 [0,0,0,0]',
  last_dice_result TINYINT COMMENT '最后一次骰子结果（1-6）',
  last_move_time DATETIME COMMENT '最后一次操作时间',
  task_positions JSON COMMENT '自定义任务位置数组，如 [5,10,15,20,25]',
  task_assignments JSON COMMENT '任务位置分配映射，如 {"5":1,"10":3}',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  started_at DATETIME COMMENT '游戏开始时间',
  ended_at DATETIME COMMENT '游戏结束时间',
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  FOREIGN KEY (player1_id) REFERENCES users(id) ON DELETE CASCADE,
  FOREIGN KEY (player2_id) REFERENCES users(id) ON DELETE CASCADE,
  FOREIGN KEY (winner_id) REFERENCES users(id) ON DELETE CASCADE,
  INDEX idx_game_code (game_code),
  INDEX idx_player1_id (player1_id),
  INDEX idx_player2_id (player2_id),
  INDEX idx_game_status (game_status),
  INDEX idx_created_at (created_at)
) COMMENT='飞行棋游戏表';

-- 游戏任务表（情侣升温任务）
CREATE TABLE game_tasks (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '任务ID',
  task_type TINYINT DEFAULT 1 COMMENT '任务类型：1=预设任务，2=用户自定义',
  creator_id BIGINT COMMENT '创建者ID（自定义任务时有值）',
  category VARCHAR(50) COMMENT '任务分类：romantic（浪漫）, fun（趣味）, challenge（挑战）, intimate（亲密）',
  difficulty TINYINT DEFAULT 1 COMMENT '难度等级：1=简单，2=中等，3=困难',
  title VARCHAR(255) NOT NULL COMMENT '任务标题',
  description TEXT COMMENT '任务描述',
  requirement TEXT COMMENT '完成要求',
  time_limit INT COMMENT '完成时限（秒；0 或 NULL 不限时）',
  points INT DEFAULT 10 COMMENT '任务积分',
  is_active TINYINT DEFAULT 1 COMMENT '是否启用：1=启用，0=禁用',
  usage_count INT DEFAULT 0 COMMENT '被使用次数',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  FOREIGN KEY (creator_id) REFERENCES users(id) ON DELETE SET NULL,
  INDEX idx_task_type (task_type),
  INDEX idx_category (category),
  INDEX idx_creator_id (creator_id),
  INDEX idx_is_active (is_active)
) COMMENT='游戏任务表';

-- 游戏任务完成记录表
CREATE TABLE game_task_records (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '记录ID',
  game_id BIGINT NOT NULL COMMENT '游戏ID',
  task_id BIGINT NOT NULL COMMENT '任务ID',
  trigger_player_id BIGINT NOT NULL COMMENT '触发任务的玩家ID',
  executor_player_id BIGINT NOT NULL COMMENT '执行任务的玩家ID（可能与触发者不同）',
  task_status TINYINT DEFAULT 1 COMMENT '任务状态：1=进行中，2=已完成，3=已放弃，4=已超时',
  completion_note TEXT COMMENT '完成备注/说明',
  triggered_position INT COMMENT '触发任务时的棋盘位置',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '触发时间',
  completed_at DATETIME COMMENT '完成时间',
  FOREIGN KEY (game_id) REFERENCES games(id) ON DELETE CASCADE,
  FOREIGN KEY (task_id) REFERENCES game_tasks(id) ON DELETE CASCADE,
  FOREIGN KEY (trigger_player_id) REFERENCES users(id) ON DELETE CASCADE,
  FOREIGN KEY (executor_player_id) REFERENCES users(id) ON DELETE CASCADE,
  INDEX idx_game_id (game_id),
  INDEX idx_task_id (task_id),
  INDEX idx_trigger_player_id (trigger_player_id)
) COMMENT='游戏任务完成记录表';

-- 游戏操作历史表
CREATE TABLE game_moves (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '操作ID',
  game_id BIGINT NOT NULL COMMENT '游戏ID',
  player_id BIGINT NOT NULL COMMENT '操作玩家ID',
  move_type TINYINT NOT NULL COMMENT '操作类型：1=掷骰子，2=移动棋子，3=吃子，4=触发任务，5=完成任务',
  dice_result TINYINT COMMENT '骰子结果（1-6）',
  piece_index TINYINT COMMENT '棋子索引（0-3）',
  from_position INT COMMENT '起始位置',
  to_position INT COMMENT '目标位置',
  captured_piece_index TINYINT COMMENT '被吃的对方棋子索引',
  task_id BIGINT COMMENT '触发的任务ID',
  move_data JSON COMMENT '操作详细数据（JSON格式）',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '操作时间',
  FOREIGN KEY (game_id) REFERENCES games(id) ON DELETE CASCADE,
  FOREIGN KEY (player_id) REFERENCES users(id) ON DELETE CASCADE,
  FOREIGN KEY (task_id) REFERENCES game_tasks(id) ON DELETE SET NULL,
  INDEX idx_game_id (game_id),
  INDEX idx_player_id (player_id),
  INDEX idx_created_at (created_at)
) COMMENT='游戏操作历史表';

-- Gobang game tables
CREATE TABLE gobang_games (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT 'Gobang game ID',
  game_code VARCHAR(20) NOT NULL UNIQUE COMMENT '6-digit room code',
  black_player_id BIGINT NOT NULL COMMENT 'Black player ID',
  invited_player_id BIGINT NOT NULL COMMENT 'Invited partner ID',
  white_player_id BIGINT COMMENT 'White player ID',
  current_turn TINYINT NOT NULL DEFAULT 1 COMMENT '1=black,2=white',
  game_status TINYINT NOT NULL DEFAULT 1 COMMENT '1=waiting,2=playing,3=finished,4=cancelled',
  winner_id BIGINT COMMENT 'Winner user ID',
  board_data JSON COMMENT 'Board snapshot JSON',
  last_move_id BIGINT COMMENT 'Last move ID',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created time',
  started_at DATETIME COMMENT 'Started time',
  ended_at DATETIME COMMENT 'Ended time',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Updated time',
  FOREIGN KEY (black_player_id) REFERENCES users(id) ON DELETE CASCADE,
  FOREIGN KEY (invited_player_id) REFERENCES users(id) ON DELETE CASCADE,
  FOREIGN KEY (white_player_id) REFERENCES users(id) ON DELETE CASCADE,
  FOREIGN KEY (winner_id) REFERENCES users(id) ON DELETE SET NULL,
  INDEX idx_gobang_game_code (game_code),
  INDEX idx_gobang_black_player (black_player_id),
  INDEX idx_gobang_invited_player (invited_player_id),
  INDEX idx_gobang_white_player (white_player_id),
  INDEX idx_gobang_game_status (game_status),
  INDEX idx_gobang_created_at (created_at),
  INDEX idx_gobang_pair_status (black_player_id, invited_player_id, game_status)
) COMMENT='Gobang game table';

CREATE TABLE gobang_moves (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT 'Gobang move ID',
  game_id BIGINT NOT NULL COMMENT 'Gobang game ID',
  player_id BIGINT NOT NULL COMMENT 'Acting player ID',
  move_number INT NOT NULL COMMENT 'Sequential move number',
  move_type VARCHAR(32) NOT NULL COMMENT 'PLACE_STONE,UNDO,SURRENDER,SYSTEM_END',
  row_index TINYINT COMMENT 'Board row 0-14',
  col_index TINYINT COMMENT 'Board column 0-14',
  color TINYINT COMMENT '1=black,2=white',
  move_data JSON COMMENT 'Move detail JSON',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created time',
  FOREIGN KEY (game_id) REFERENCES gobang_games(id) ON DELETE CASCADE,
  FOREIGN KEY (player_id) REFERENCES users(id) ON DELETE CASCADE,
  UNIQUE KEY uk_gobang_move_number (game_id, move_number),
  INDEX idx_gobang_moves_game_id (game_id),
  INDEX idx_gobang_moves_player_id (player_id),
  INDEX idx_gobang_moves_created_at (created_at)
) COMMENT='Gobang move and event log';

CREATE TABLE gobang_undo_requests (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT 'Gobang undo request ID',
  game_id BIGINT NOT NULL COMMENT 'Gobang game ID',
  requester_id BIGINT NOT NULL COMMENT 'Requester user ID',
  responder_id BIGINT NOT NULL COMMENT 'Responder user ID',
  target_move_number INT NOT NULL COMMENT 'Move number targeted by undo',
  status TINYINT NOT NULL DEFAULT 1 COMMENT '1=pending,2=accepted,3=rejected,4=expired',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created time',
  responded_at DATETIME COMMENT 'Responded time',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Updated time',
  FOREIGN KEY (game_id) REFERENCES gobang_games(id) ON DELETE CASCADE,
  FOREIGN KEY (requester_id) REFERENCES users(id) ON DELETE CASCADE,
  FOREIGN KEY (responder_id) REFERENCES users(id) ON DELETE CASCADE,
  INDEX idx_gobang_undo_game_id (game_id),
  INDEX idx_gobang_undo_requester (requester_id),
  INDEX idx_gobang_undo_responder (responder_id),
  INDEX idx_gobang_undo_status (status),
  INDEX idx_gobang_undo_game_status (game_id, status)
) COMMENT='Gobang undo requests';

CREATE TABLE gobang_ai_reviews (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT 'Gobang AI review ID',
  game_id BIGINT NOT NULL COMMENT 'Gobang game ID',
  source VARCHAR(32) NOT NULL COMMENT 'mimo or heuristic',
  review_data JSON NOT NULL COMMENT 'Serialized AI review response',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created time',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Updated time',
  FOREIGN KEY (game_id) REFERENCES gobang_games(id) ON DELETE CASCADE,
  UNIQUE KEY uk_gobang_ai_review_game (game_id),
  INDEX idx_gobang_ai_review_created_at (created_at)
) COMMENT='Gobang saved AI reviews';

-- 上海麻将（百搭 / 敲麻）房间与动作日志
CREATE TABLE mahjong_games (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT 'Mahjong room ID',
  game_code VARCHAR(20) NOT NULL UNIQUE COMMENT '6 位房间号',
  owner_id BIGINT NOT NULL COMMENT '房主，固定坐 0 号位',
  mode TINYINT NOT NULL COMMENT '1=百搭,2=敲麻',
  seat_count TINYINT NOT NULL COMMENT '座位数 2-4',
  seat0_user_id BIGINT COMMENT '0 号位真人玩家（房主）',
  seat1_user_id BIGINT COMMENT '1 号位真人玩家',
  seat2_user_id BIGINT COMMENT '2 号位真人玩家',
  seat3_user_id BIGINT COMMENT '3 号位真人玩家',
  bot_mask TINYINT NOT NULL DEFAULT 0 COMMENT '电脑座位位图：第 i 位为 1 表示 i 号位是电脑',
  invited_user_id BIGINT COMMENT '房主直接邀请的对象',
  cap_points INT NOT NULL DEFAULT 128 COMMENT '每个付分人每局最多付多少分，0=不封顶',
  game_status TINYINT NOT NULL DEFAULT 1 COMMENT '1=waiting,2=playing,3=round finished,4=cancelled',
  round_no INT NOT NULL DEFAULT 0 COMMENT '已开到第几局',
  dealer_seat TINYINT NOT NULL DEFAULT 0 COMMENT '庄家座位',
  huang_count INT NOT NULL DEFAULT 0 COMMENT '下一局带的荒番数',
  total_scores JSON COMMENT '每个座位的累计得分',
  state_data JSON COMMENT '完整牌局状态（含牌墙和暗牌，只能在服务端使用）',
  state_version INT NOT NULL DEFAULT 0 COMMENT '状态版本，每次变化 +1',
  action_deadline DATETIME(3) COMMENT '下一次自动行动或超时代打的时间',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created time',
  started_at DATETIME COMMENT 'First round started time',
  ended_at DATETIME COMMENT 'Latest round ended time',
  updated_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT 'Updated time',
  FOREIGN KEY (owner_id) REFERENCES users(id) ON DELETE CASCADE,
  FOREIGN KEY (seat0_user_id) REFERENCES users(id) ON DELETE SET NULL,
  FOREIGN KEY (seat1_user_id) REFERENCES users(id) ON DELETE SET NULL,
  FOREIGN KEY (seat2_user_id) REFERENCES users(id) ON DELETE SET NULL,
  FOREIGN KEY (seat3_user_id) REFERENCES users(id) ON DELETE SET NULL,
  FOREIGN KEY (invited_user_id) REFERENCES users(id) ON DELETE SET NULL,
  INDEX idx_mahjong_owner (owner_id),
  INDEX idx_mahjong_seat0 (seat0_user_id),
  INDEX idx_mahjong_seat1 (seat1_user_id),
  INDEX idx_mahjong_seat2 (seat2_user_id),
  INDEX idx_mahjong_seat3 (seat3_user_id),
  INDEX idx_mahjong_invited (invited_user_id),
  INDEX idx_mahjong_status_deadline (game_status, action_deadline)
) COMMENT='上海麻将房间表';

CREATE TABLE mahjong_moves (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT 'Mahjong move ID',
  game_id BIGINT NOT NULL COMMENT 'Mahjong room ID',
  round_no INT NOT NULL COMMENT '第几局',
  move_number INT NOT NULL COMMENT '房间内递增序号',
  seat_index TINYINT NOT NULL COMMENT '座位',
  player_id BIGINT COMMENT '真人玩家；电脑为 NULL',
  action_type VARCHAR(16) NOT NULL COMMENT 'DRAW,FLOWER,DISCARD,QIAO,CHI,PONG,MING_GANG,JIA_GANG,AN_GANG,HU,DRAW_GAME,AUTO_ON,AUTO_OFF',
  tile TINYINT COMMENT '牌编码',
  move_data JSON COMMENT '附加信息',
  created_at DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT 'Created time',
  FOREIGN KEY (game_id) REFERENCES mahjong_games(id) ON DELETE CASCADE,
  FOREIGN KEY (player_id) REFERENCES users(id) ON DELETE SET NULL,
  UNIQUE KEY uk_mahjong_move_number (game_id, move_number),
  INDEX idx_mahjong_moves_game_round (game_id, round_no),
  INDEX idx_mahjong_moves_player (player_id)
) COMMENT='上海麻将动作日志';

-- 用户游戏统计表
CREATE TABLE user_game_stats (
  id BIGINT PRIMARY KEY AUTO_INCREMENT COMMENT '统计ID',
  user_id BIGINT NOT NULL UNIQUE COMMENT '用户ID',
  total_games INT DEFAULT 0 COMMENT '总游戏场次',
  win_count INT DEFAULT 0 COMMENT '胜利次数',
  lose_count INT DEFAULT 0 COMMENT '失败次数',
  draw_count INT DEFAULT 0 COMMENT '平局次数',
  total_tasks_completed INT DEFAULT 0 COMMENT '完成任务总数',
  total_points INT DEFAULT 0 COMMENT '累计积分',
  win_rate DECIMAL(5,2) DEFAULT 0.00 COMMENT '胜率（百分比）',
  favorite_task_category VARCHAR(50) COMMENT '最喜欢的任务分类',
  created_at DATETIME DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
  updated_at DATETIME DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
  FOREIGN KEY (user_id) REFERENCES users(id) ON DELETE CASCADE,
  INDEX idx_win_rate (win_rate),
  INDEX idx_total_points (total_points)
) COMMENT='用户游戏统计表';

-- 插入预设任务数据
INSERT INTO game_tasks (task_type, category, difficulty, title, description, requirement, points) VALUES
(1, 'romantic', 1, '说出三个喜欢对方的理由', '用心感受对方的美好', '真诚说出三个具体的理由', 10),
(1, 'romantic', 2, '唱一首情歌', '用歌声传递爱意', '完整唱一首情歌给对方听', 15),
(1, 'romantic', 2, '说出你们的三个美好回忆', '回忆过去的甜蜜时光', '具体描述三个难忘的瞬间', 15),
(1, 'romantic', 3, '写一首小诗表达爱意', '用文字表达内心的情感', '创作并朗读一首4句以上的小诗', 20),
(1, 'fun', 1, '模仿对方的口头禅', '观察对方的小习惯', '模仿3句对方的口头禅', 10),
(1, 'fun', 1, '做5个搞怪表情', '逗对方开心', '连续做5个夸张的表情', 10),
(1, 'fun', 2, '用三个词描述对方', '考验你对对方的了解', '选择三个最贴切的形容词', 15),
(1, 'fun', 2, '说出对方最喜欢的5样东西', '展示你的细心', '说出对方最爱的食物/电影/歌曲等', 15),
(1, 'challenge', 2, '15秒四目相对不笑', '考验彼此的默契', '对视15秒不笑场', 15),
(1, 'challenge', 2, '背诵对方的生日和重要纪念日', '考验记忆力', '准确说出至少3个重要日期', 15),
(1, 'challenge', 3, '用一句话总结你们的关系', '深度思考和表达', '用最精炼的语言表达你们的爱情', 20),
(1, 'intimate', 2, '给对方一个20秒的拥抱', '增进亲密关系', '拥抱20秒不松开', 15),
(1, 'intimate', 3, '给对方一个60秒的拥抱', '增进亲密关系', '拥抱60秒不松开', 20),
(1, 'intimate', 2, '亲吻对方的额头', '温柔的爱意表达', '轻轻亲吻对方的额头', 15),
(1, 'intimate', 3, '计划一次约会', '用心准备美好时光', '详细说出约会的时间、地点和活动安排', 20);

-- 创建申请评论表
CREATE TABLE IF NOT EXISTS `application_comments` (
    `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '评论ID',
    `application_id` BIGINT NOT NULL COMMENT '申请ID',
    `user_id` BIGINT NOT NULL COMMENT '评论人ID',
    `content` TEXT NOT NULL COMMENT '评论内容',
    `parent_id` BIGINT DEFAULT NULL COMMENT '父评论ID（用于回复评论）',
    `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `updated_at` DATETIME DEFAULT NULL COMMENT '更新时间',
    `deleted_at` DATETIME DEFAULT NULL COMMENT '软删除时间',
    PRIMARY KEY (`id`),
    KEY `idx_application_id` (`application_id`),
    KEY `idx_user_id` (`user_id`),
    KEY `idx_parent_id` (`parent_id`),
    KEY `idx_created_at` (`created_at`),
    CONSTRAINT `fk_comment_application` FOREIGN KEY (`application_id`) REFERENCES `applications` (`id`) ON DELETE CASCADE,
    CONSTRAINT `fk_comment_user` FOREIGN KEY (`user_id`) REFERENCES `users` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='申请评论表';
CREATE TABLE IF NOT EXISTS `daily_items` (
  `id` BIGINT PRIMARY KEY AUTO_INCREMENT,
  `creator_id` BIGINT NOT NULL,
  `partner_id` BIGINT NULL,
  `item_type` TINYINT NOT NULL DEFAULT 1 COMMENT '1=todo,2=shopping,3=date_plan,4=promise',
  `title` VARCHAR(255) NOT NULL,
  `content` TEXT NULL,
  `status` TINYINT NOT NULL DEFAULT 1 COMMENT '1=pending,2=completed,3=archived',
  `priority` TINYINT NOT NULL DEFAULT 1 COMMENT '1=normal,2=important',
  `target_date` DATE NULL,
  `completed_at` DATETIME NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  INDEX `idx_daily_creator` (`creator_id`),
  INDEX `idx_daily_partner` (`partner_id`),
  INDEX `idx_daily_status_date` (`status`, `target_date`),
  CONSTRAINT `fk_daily_creator` FOREIGN KEY (`creator_id`) REFERENCES `users`(`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_daily_partner` FOREIGN KEY (`partner_id`) REFERENCES `users`(`id`) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS `couple_events` (
  `id` BIGINT PRIMARY KEY AUTO_INCREMENT,
  `creator_id` BIGINT NOT NULL,
  `partner_id` BIGINT NULL,
  `event_type` TINYINT NOT NULL DEFAULT 1 COMMENT '1=anniversary,2=birthday,3=date,4=custom',
  `title` VARCHAR(255) NOT NULL,
  `event_date` DATE NOT NULL,
  `repeat_type` TINYINT NOT NULL DEFAULT 1 COMMENT '0=none,1=yearly',
  `remind_days_before` INT NOT NULL DEFAULT 1,
  `note` TEXT NULL,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  INDEX `idx_events_creator` (`creator_id`),
  INDEX `idx_events_partner` (`partner_id`),
  INDEX `idx_events_date` (`event_date`),
  CONSTRAINT `fk_events_creator` FOREIGN KEY (`creator_id`) REFERENCES `users`(`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_events_partner` FOREIGN KEY (`partner_id`) REFERENCES `users`(`id`) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS `application_templates` (
  `id` BIGINT PRIMARY KEY AUTO_INCREMENT,
  `creator_id` BIGINT NOT NULL,
  `partner_id` BIGINT NULL,
  `title` VARCHAR(255) NOT NULL,
  `description` TEXT NOT NULL,
  `remark` VARCHAR(500) NULL,
  `shared` TINYINT(1) NOT NULL DEFAULT 0,
  `usage_count` INT NOT NULL DEFAULT 0,
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  INDEX `idx_templates_creator` (`creator_id`),
  INDEX `idx_templates_partner_shared` (`partner_id`, `shared`),
  CONSTRAINT `fk_templates_creator` FOREIGN KEY (`creator_id`) REFERENCES `users`(`id`) ON DELETE CASCADE,
  CONSTRAINT `fk_templates_partner` FOREIGN KEY (`partner_id`) REFERENCES `users`(`id`) ON DELETE CASCADE
);
