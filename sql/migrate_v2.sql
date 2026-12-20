USE `campus_study_seat`;
SET NAMES utf8mb4;

SET @col_exists = (
  SELECT COUNT(*) FROM information_schema.COLUMNS
  WHERE TABLE_SCHEMA = 'campus_study_seat'
    AND TABLE_NAME = 'reservation'
    AND COLUMN_NAME = 'team_code'
);
SET @sql_add_col = IF(@col_exists = 0,
  'ALTER TABLE `reservation` ADD COLUMN `team_code` VARCHAR(12) DEFAULT NULL COMMENT ''关联协作组队码'' AFTER `extend_count`, ADD KEY `idx_res_team_code` (`team_code`)',
  'SELECT 1');
PREPARE stmt FROM @sql_add_col;
EXECUTE stmt;
DEALLOCATE PREPARE stmt;

CREATE TABLE IF NOT EXISTS `sys_notification` (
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

CREATE TABLE IF NOT EXISTS `study_team` (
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

INSERT INTO `sys_notification` (`user_id`,`category`,`title`,`content`,`related_type`,`related_id`,`is_read`,`created_at`)
SELECT 1, 'REMINDER', '欢迎使用校园自习空间实时调度台', '预约开始前后 10 分钟内到场扫描书桌二维码即可入座；结束前 10 分钟系统会提醒提前整理随身物品，避免留物占座。', 'SYSTEM', 'WELCOME', 0, DATE_SUB(NOW(), INTERVAL 2 HOUR)
WHERE NOT EXISTS (SELECT 1 FROM `sys_notification` LIMIT 1);

INSERT INTO `sys_notification` (`user_id`,`category`,`title`,`content`,`related_type`,`related_id`,`is_read`,`created_at`)
SELECT 1, 'APPEAL', '违约申诉已受理排队中', '您提交的实验课拖堂违约申诉已进入楼层馆员审核队列，审核完成后将通过站内消息实时通知。', 'APPEAL', '1', 0, DATE_SUB(NOW(), INTERVAL 1 DAY)
WHERE NOT EXISTS (SELECT 1 FROM `sys_notification` WHERE `related_type`='APPEAL' AND `related_id`='1');

INSERT INTO `sys_notification` (`user_id`,`category`,`title`,`content`,`related_type`,`related_id`,`is_read`,`created_at`)
SELECT 2, 'INCIDENT', '301 室 B03 座清台工单已派发', '您上报的桌面私人物品滞留工单 INC20261201 已派发楼层馆员，并为您自动改派同室邻近空座 B04。', 'SEAT_INCIDENT', 'INC20261201', 0, DATE_SUB(NOW(), INTERVAL 24 MINUTE)
WHERE NOT EXISTS (SELECT 1 FROM `sys_notification` WHERE `related_type`='SEAT_INCIDENT' AND `related_id`='INC20261201');
