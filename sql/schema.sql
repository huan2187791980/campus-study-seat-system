-- ============================================================
-- 校园自习座位智能预约系统 - 数据库建表脚本 (MySQL 8.x)
-- 作者：代万民 (241411040113)
-- 字符集：utf8mb4 / InnoDB
-- ============================================================

CREATE DATABASE IF NOT EXISTS `campus_study_seat`
  DEFAULT CHARACTER SET utf8mb4
  COLLATE utf8mb4_0900_ai_ci;

USE `campus_study_seat`;

SET NAMES utf8mb4;
SET FOREIGN_KEY_CHECKS = 0;

-- 1. 用户表
DROP TABLE IF EXISTS `sys_user`;
CREATE TABLE `sys_user` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '用户ID',
  `student_no` VARCHAR(32) NOT NULL COMMENT '学号/工号（登录账号）',
  `password_hash` VARCHAR(128) NOT NULL COMMENT '加盐SHA-256密码摘要',
  `real_name` VARCHAR(64) NOT NULL COMMENT '姓名',
  `college` VARCHAR(100) DEFAULT '' COMMENT '学院/部门',
  `major_class` VARCHAR(100) DEFAULT '' COMMENT '专业班级',
  `phone` VARCHAR(32) DEFAULT '' COMMENT '手机号',
  `role` VARCHAR(24) NOT NULL DEFAULT 'STUDENT' COMMENT '角色：STUDENT / ADMIN / SUPER_ADMIN',
  `credit_score` INT NOT NULL DEFAULT 100 COMMENT '信用分（0-100）',
  `status` TINYINT NOT NULL DEFAULT 1 COMMENT '账号状态：1正常 0禁用',
  `prefer_tags` VARCHAR(255) DEFAULT '' COMMENT '手动偏好标签（逗号分隔）',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_student_no` (`student_no`),
  KEY `idx_role_status` (`role`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统用户表';

-- 2. 自习室表
DROP TABLE IF EXISTS `study_room`;
CREATE TABLE `study_room` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '自习室ID',
  `room_code` VARCHAR(32) NOT NULL COMMENT '房间编号，如 301',
  `room_name` VARCHAR(100) NOT NULL COMMENT '自习室名称',
  `building` VARCHAR(64) NOT NULL DEFAULT '主图书馆' COMMENT '所属楼宇',
  `floor` INT NOT NULL COMMENT '楼层',
  `room_type` VARCHAR(24) NOT NULL DEFAULT 'QUIET' COMMENT '分区类型：QUIET安静区 / GENERAL综合区 / DISCUSSION讨论区 / POWER电源区',
  `open_time` TIME NOT NULL DEFAULT '08:00:00' COMMENT '每日开放时间',
  `close_time` TIME NOT NULL DEFAULT '21:00:00' COMMENT '每日关闭时间',
  `grid_rows` INT NOT NULL DEFAULT 5 COMMENT '平面图行数',
  `grid_cols` INT NOT NULL DEFAULT 6 COMMENT '平面图列数',
  `capacity` INT NOT NULL DEFAULT 20 COMMENT '座位总数',
  `description` VARCHAR(255) DEFAULT '' COMMENT '环境说明',
  `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1开放 0闭馆维护',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_room_code` (`room_code`),
  KEY `idx_floor_type` (`floor`, `room_type`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='自习室信息表';

-- 3. 座位表（带平面坐标、设施属性与乐观锁版本号）
DROP TABLE IF EXISTS `seat`;
CREATE TABLE `seat` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '座位ID',
  `room_id` BIGINT NOT NULL COMMENT '所属自习室ID',
  `seat_no` VARCHAR(24) NOT NULL COMMENT '座位编号，如 A01',
  `row_idx` INT NOT NULL COMMENT '平面图行坐标（从1开始）',
  `col_idx` INT NOT NULL COMMENT '平面图列坐标（从1开始）',
  `has_window` TINYINT NOT NULL DEFAULT 0 COMMENT '是否靠窗：1是 0否',
  `has_power` TINYINT NOT NULL DEFAULT 0 COMMENT '是否有电源插座：1是 0否',
  `has_lamp` TINYINT NOT NULL DEFAULT 0 COMMENT '是否有护眼台灯：1是 0否',
  `zone_label` VARCHAR(32) DEFAULT '标准区' COMMENT '区域标签：靠窗区/静音核心区/小组桌等',
  `qr_token` VARCHAR(64) NOT NULL COMMENT '座位固定签到二维码Token',
  `status` VARCHAR(24) NOT NULL DEFAULT 'AVAILABLE' COMMENT '设备状态：AVAILABLE可用 / MAINTENANCE维修封座',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号（并发防超订与状态保护）',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_room_seat` (`room_id`, `seat_no`),
  UNIQUE KEY `uk_qr_token` (`qr_token`),
  KEY `idx_room_status` (`room_id`, `status`),
  CONSTRAINT `fk_seat_room` FOREIGN KEY (`room_id`) REFERENCES `study_room` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='自习室座位表';

-- 4. 预约记录表（状态机核心表）
DROP TABLE IF EXISTS `reservation`;
CREATE TABLE `reservation` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '预约ID',
  `reservation_no` VARCHAR(40) NOT NULL COMMENT '预约单号',
  `user_id` BIGINT NOT NULL COMMENT '学生ID',
  `room_id` BIGINT NOT NULL COMMENT '自习室ID',
  `seat_id` BIGINT NOT NULL COMMENT '座位ID',
  `reserve_date` DATE NOT NULL COMMENT '预约日期',
  `start_time` TIME NOT NULL COMMENT '开始时间',
  `end_time` TIME NOT NULL COMMENT '结束时间',
  `status` VARCHAR(32) NOT NULL DEFAULT 'PENDING_CHECKIN' COMMENT '状态：PENDING_CHECKIN / IN_USE / TEMP_LEAVE / COMPLETED / CANCELLED / NO_SHOW_VIOLATION / LEAVE_TIMEOUT_VIOLATION',
  `source` VARCHAR(24) NOT NULL DEFAULT 'MANUAL' COMMENT '来源：MANUAL手动 / RECOMMEND推荐 / NLP自然语言 / WAITLIST候补转正',
  `checkin_deadline` DATETIME NOT NULL COMMENT '最晚签到时间',
  `checkin_time` DATETIME DEFAULT NULL COMMENT '实际签到时间',
  `leave_start_time` DATETIME DEFAULT NULL COMMENT '暂离开始时间',
  `leave_deadline` DATETIME DEFAULT NULL COMMENT '暂离最晚返座时间',
  `checkout_time` DATETIME DEFAULT NULL COMMENT '实际签退/释放时间',
  `extend_count` INT NOT NULL DEFAULT 0 COMMENT '续约次数',
  `team_code` VARCHAR(12) DEFAULT NULL COMMENT '关联协作组队码（201研讨室连座组队）',
  `remark` VARCHAR(255) DEFAULT '' COMMENT '备注或违约说明',
  `version` INT NOT NULL DEFAULT 0 COMMENT '乐观锁版本号',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_reservation_no` (`reservation_no`),
  KEY `idx_seat_date_status` (`seat_id`, `reserve_date`, `status`),
  KEY `idx_user_date_status` (`user_id`, `reserve_date`, `status`),
  KEY `idx_room_date_status` (`room_id`, `reserve_date`, `status`),
  KEY `idx_status_deadlines` (`status`, `checkin_deadline`, `leave_deadline`),
  CONSTRAINT `fk_res_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_res_room` FOREIGN KEY (`room_id`) REFERENCES `study_room` (`id`),
  CONSTRAINT `fk_res_seat` FOREIGN KEY (`seat_id`) REFERENCES `seat` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='座位预约记录表';

-- 5. 信用分流水表
DROP TABLE IF EXISTS `credit_log`;
CREATE TABLE `credit_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '记录ID',
  `user_id` BIGINT NOT NULL COMMENT '用户ID',
  `reservation_id` BIGINT DEFAULT NULL COMMENT '关联预约ID',
  `change_amount` INT NOT NULL COMMENT '变动分值（负为扣分，正为加分/返还）',
  `balance_after` INT NOT NULL COMMENT '变动后信用分',
  `reason_type` VARCHAR(32) NOT NULL COMMENT '类型：NO_SHOW / LEAVE_TIMEOUT / APPEAL_RESTORE / NORMAL_COMPLETE / MANUAL_ADJUST',
  `description` VARCHAR(255) NOT NULL COMMENT '详细说明',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_credit_user_time` (`user_id`, `created_at`),
  CONSTRAINT `fk_credit_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='信用分变动流水表';

-- 6. 违约申诉表
DROP TABLE IF EXISTS `violation_appeal`;
CREATE TABLE `violation_appeal` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '申诉ID',
  `user_id` BIGINT NOT NULL COMMENT '申诉学生ID',
  `reservation_id` BIGINT NOT NULL COMMENT '关联违约预约ID',
  `reason` VARCHAR(500) NOT NULL COMMENT '申诉理由',
  `status` VARCHAR(24) NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING待审核 / APPROVED已通过 / REJECTED已驳回',
  `restore_points` INT NOT NULL DEFAULT 0 COMMENT '返还信用分',
  `reviewer_id` BIGINT DEFAULT NULL COMMENT '审核管理员ID',
  `review_comment` VARCHAR(255) DEFAULT '' COMMENT '审核意见',
  `reviewed_at` DATETIME DEFAULT NULL COMMENT '审核时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_appeal_user` (`user_id`, `status`),
  KEY `idx_appeal_res` (`reservation_id`),
  CONSTRAINT `fk_appeal_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_appeal_res` FOREIGN KEY (`reservation_id`) REFERENCES `reservation` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='违约申诉表';

-- 7. 候补队列与智能补位表
DROP TABLE IF EXISTS `waitlist`;
CREATE TABLE `waitlist` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '候补ID',
  `user_id` BIGINT NOT NULL COMMENT '候补学生ID',
  `room_id` BIGINT NOT NULL COMMENT '目标自习室ID',
  `seat_id` BIGINT DEFAULT NULL COMMENT '目标座位ID（空表示同自习室任意匹配座位）',
  `reserve_date` DATE NOT NULL COMMENT '候补日期',
  `start_time` TIME NOT NULL COMMENT '开始时间',
  `end_time` TIME NOT NULL COMMENT '结束时间',
  `prefer_window` TINYINT NOT NULL DEFAULT 0 COMMENT '偏好靠窗',
  `prefer_power` TINYINT NOT NULL DEFAULT 0 COMMENT '偏好电源',
  `status` VARCHAR(24) NOT NULL DEFAULT 'WAITING' COMMENT 'WAITING排队中 / OFFERED已匹配待确认 / CONFIRMED已转正 / EXPIRED已超时 / CANCELLED已取消',
  `offered_seat_id` BIGINT DEFAULT NULL COMMENT '系统分配的候补座位ID',
  `offer_deadline` DATETIME DEFAULT NULL COMMENT '补位确认截止时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_wait_room_date_status` (`room_id`, `reserve_date`, `status`),
  KEY `idx_wait_user_status` (`user_id`, `status`),
  CONSTRAINT `fk_wait_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_wait_room` FOREIGN KEY (`room_id`) REFERENCES `study_room` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='满座候补与补位队列';

-- 8. 公告表
DROP TABLE IF EXISTS `notice`;
CREATE TABLE `notice` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '公告ID',
  `title` VARCHAR(120) NOT NULL COMMENT '标题',
  `content` TEXT NOT NULL COMMENT '正文内容',
  `notice_type` VARCHAR(24) NOT NULL DEFAULT 'GENERAL' COMMENT '类型：GENERAL常规 / MAINTENANCE维护 / RULE规则调整',
  `pinned` TINYINT NOT NULL DEFAULT 0 COMMENT '是否置顶：1是 0否',
  `publisher_id` BIGINT NOT NULL COMMENT '发布人ID',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_notice_pinned_time` (`pinned`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='自习室公告表';

-- 9. 系统规则配置表
DROP TABLE IF EXISTS `rule_config`;
CREATE TABLE `rule_config` (
  `config_key` VARCHAR(64) NOT NULL COMMENT '配置键',
  `config_value` VARCHAR(128) NOT NULL COMMENT '配置值',
  `config_label` VARCHAR(100) NOT NULL COMMENT '配置名称',
  `description` VARCHAR(255) DEFAULT '' COMMENT '配置说明',
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`config_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='系统运行规则配置表';

-- 10. 关键操作日志表
DROP TABLE IF EXISTS `operation_log`;
CREATE TABLE `operation_log` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '日志ID',
  `user_id` BIGINT DEFAULT NULL COMMENT '操作人ID',
  `operator_name` VARCHAR(64) DEFAULT '' COMMENT '操作人姓名',
  `action` VARCHAR(64) NOT NULL COMMENT '动作类型',
  `target_type` VARCHAR(32) DEFAULT '' COMMENT '目标对象类型',
  `target_id` VARCHAR(64) DEFAULT '' COMMENT '目标对象ID',
  `detail` VARCHAR(500) DEFAULT '' COMMENT '操作详情',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_oplog_time` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='关键业务操作日志表';

-- 11. 桌面滞留占座与私人物品清台巡检表
DROP TABLE IF EXISTS `seat_incident`;
CREATE TABLE `seat_incident` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '工单ID',
  `incident_no` VARCHAR(40) NOT NULL COMMENT '清台工单号',
  `reporter_id` BIGINT NOT NULL COMMENT '现场上报学生ID',
  `room_id` BIGINT NOT NULL COMMENT '自习室ID',
  `seat_id` BIGINT NOT NULL COMMENT '涉事座位ID',
  `reporter_reservation_id` BIGINT DEFAULT NULL COMMENT '上报人关联预约ID',
  `suspect_user_id` BIGINT DEFAULT NULL COMMENT '自动溯源前序占用人ID',
  `suspect_reservation_id` BIGINT DEFAULT NULL COMMENT '前序占用预约ID',
  `incident_type` VARCHAR(32) NOT NULL DEFAULT 'BELONGINGS_LEFT' COMMENT 'BELONGINGS_LEFT私人物品滞留 / OVERSTAY_HOGGING超时未离座 / UNAUTHORIZED_OCCUPY无预约强占',
  `description` VARCHAR(400) NOT NULL COMMENT '现场情况说明',
  `reassigned_seat_id` BIGINT DEFAULT NULL COMMENT '一键改派的同室邻近空座ID',
  `status` VARCHAR(24) NOT NULL DEFAULT 'PENDING' COMMENT 'PENDING待清台处理 / RESOLVED已清台追责 / DISMISSED已核销免责',
  `penalty_points` INT NOT NULL DEFAULT 0 COMMENT '追扣前序占座人信用分',
  `handler_id` BIGINT DEFAULT NULL COMMENT '处理馆员ID',
  `handle_note` VARCHAR(255) DEFAULT '' COMMENT '清台处理备注',
  `handled_at` DATETIME DEFAULT NULL COMMENT '处理完成时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_incident_no` (`incident_no`),
  KEY `idx_incident_status_time` (`status`, `created_at`),
  KEY `idx_incident_seat` (`seat_id`, `created_at`),
  CONSTRAINT `fk_inc_reporter` FOREIGN KEY (`reporter_id`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_inc_room` FOREIGN KEY (`room_id`) REFERENCES `study_room` (`id`),
  CONSTRAINT `fk_inc_seat` FOREIGN KEY (`seat_id`) REFERENCES `seat` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='桌面遗留物占座上报与清台巡检表';

-- 12. 站内实时消息通知表
DROP TABLE IF EXISTS `sys_notification`;
CREATE TABLE `sys_notification` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '通知ID',
  `user_id` BIGINT NOT NULL COMMENT '接收用户ID',
  `category` VARCHAR(24) NOT NULL DEFAULT 'SYSTEM' COMMENT '分类：WAITLIST候补 / INCIDENT清台 / APPEAL申诉 / REMINDER提醒 / TEAM组队 / SYSTEM系统',
  `title` VARCHAR(120) NOT NULL COMMENT '通知标题',
  `content` VARCHAR(500) NOT NULL COMMENT '通知正文',
  `related_type` VARCHAR(32) DEFAULT '' COMMENT '关联业务类型',
  `related_id` VARCHAR(64) DEFAULT '' COMMENT '关联业务ID或编码',
  `is_read` TINYINT NOT NULL DEFAULT 0 COMMENT '是否已读：0未读 1已读',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  KEY `idx_notif_user_read` (`user_id`, `is_read`, `created_at`),
  CONSTRAINT `fk_notif_user` FOREIGN KEY (`user_id`) REFERENCES `sys_user` (`id`) ON DELETE CASCADE
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='站内实时消息通知中心表';

-- 13. 协作研讨室连座组队预约表（201研讨室 2-4 人物理相邻连座）
DROP TABLE IF EXISTS `study_team`;
CREATE TABLE `study_team` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '组队ID',
  `team_code` VARCHAR(12) NOT NULL COMMENT '6位组队加入码',
  `leader_id` BIGINT NOT NULL COMMENT '队长学生ID',
  `room_id` BIGINT NOT NULL COMMENT '自习室ID（默认201协作研讨室）',
  `reserve_date` DATE NOT NULL COMMENT '预约日期',
  `start_time` TIME NOT NULL COMMENT '开始时间',
  `end_time` TIME NOT NULL COMMENT '结束时间',
  `member_limit` INT NOT NULL DEFAULT 2 COMMENT '队伍人数上限（2-4人）',
  `seat_ids` VARCHAR(128) NOT NULL COMMENT '锁定的物理相邻连座ID列表（逗号分隔）',
  `seat_nos` VARCHAR(128) NOT NULL COMMENT '锁定的物理相邻连座编号列表（逗号分隔）',
  `claimed_count` INT NOT NULL DEFAULT 1 COMMENT '已认领入队人数（含队长）',
  `status` VARCHAR(24) NOT NULL DEFAULT 'OPEN' COMMENT 'OPEN招募中 / FULL已满员 / CANCELLED已解散',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_team_code` (`team_code`),
  KEY `idx_team_room_date` (`room_id`, `reserve_date`, `status`),
  CONSTRAINT `fk_team_leader` FOREIGN KEY (`leader_id`) REFERENCES `sys_user` (`id`),
  CONSTRAINT `fk_team_room` FOREIGN KEY (`room_id`) REFERENCES `study_room` (`id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='协作研讨室小组连座组队预约表';

-- 14. 学生设施报修与意见反馈表
DROP TABLE IF EXISTS `sys_feedback`;
CREATE TABLE `sys_feedback` (
  `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '反馈ID',
  `feedback_no` VARCHAR(40) NOT NULL COMMENT '反馈编号',
  `user_id` BIGINT NOT NULL COMMENT '提交学生ID',
  `category` VARCHAR(24) NOT NULL DEFAULT 'SUGGESTION' COMMENT '类型：FACILITY设施报修 / ENVIRONMENT静音环境 / SUGGESTION功能建议',
  `room_id` BIGINT DEFAULT NULL COMMENT '关联自习室ID',
  `seat_no` VARCHAR(24) DEFAULT '' COMMENT '关联座位号（可选）',
  `title` VARCHAR(120) NOT NULL COMMENT '标题',
  `content` VARCHAR(800) NOT NULL COMMENT '详情描述',
  `status` VARCHAR(24) NOT NULL DEFAULT 'PENDING' COMMENT '状态：PENDING待受理 / PROCESSING处理中 / RESOLVED已办结',
  `admin_reply` VARCHAR(500) DEFAULT '' COMMENT '管理员回复',
  `handler_id` BIGINT DEFAULT NULL COMMENT '处理管理员ID',
  `handled_at` DATETIME DEFAULT NULL COMMENT '处理时间',
  `created_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP,
  `updated_at` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_feedback_no` (`feedback_no`),
  KEY `idx_fb_user_status` (`user_id`, `status`),
  KEY `idx_fb_status_time` (`status`, `created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='学生设施报修与意见反馈表';

SET FOREIGN_KEY_CHECKS = 1;
