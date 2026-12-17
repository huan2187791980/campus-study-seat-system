# 校园自习座位智能预约系统（轨道 B：AI 辅助开发）

- **课程名称**：《智能系统开发》期末大作业
- **学生姓名**：代万民
- **学号**：`241411040113`
- **专业班级**：人工智能 · 24智能本04
- **申报模式**：轨道 B（AI 辅助开发）

## 一、系统简介与核心亮点

本系统针对高校图书馆自习室存在的“书包占座、空位信息不透明、预约爽约、座位设施偏好差异大、管理端缺乏量化依据”五大痛点，构建了一套前后端分离、数据全链路打通的校园自习座位智能预约系统。

### 核心业务与工程特性
1. **完整预约状态机与定时闭环**：覆盖 `PENDING_CHECKIN（待签到）→ IN_USE（使用中）→ TEMP_LEAVE（暂离）→ COMPLETED（已完成）` 及 `CANCELLED / NO_SHOW_VIOLATION / LEAVE_TIMEOUT_VIOLATION` 全状态流转；后台 `@Scheduled` 每 30 秒自动扫描释放未签到超时与暂离超时座位，并触发信用扣分与候补队列递补。
2. **三重并发防超订机制**：在 `ReservationService` 中采用「应用层 `seatId` 公平分段锁（位于事务边界外）+ `TransactionTemplate` 编程式事务 + InnoDB 行级锁 `SELECT ... FOR UPDATE` + 座位 `version` 乐观锁」实现严格零超订，已通过 6 线程并发抢同一座位的 JUnit 集成测试（`success=1, rejected=5`）。
3. **信用分体系与满座候补补位**：信用分低于 75 分自动触发限权（仅可提前 1 天、单次最长 2 小时），支持违约申诉与管理员一键审核返分；满座可加入候补队列，座位释放后按时间顺序自动匹配并下发限时确认 Offer。
4. **接口级 RBAC 权限控制**：自实现 HS256 JWT + 自定义 `@RequireRole` 注解与 `AuthInterceptor` 拦截器，严格区分 `STUDENT / ADMIN / SUPER_ADMIN` 三级权限。

### 深度融入业务流程的智能特性
1. **个性化可解释座位推荐**：统计学生近 60 天真实预约历史（常去自习室、靠窗占比、电源占比、台灯占比）结合显式筛选与实时空座池多维加权打分，输出匹配分与中文可解释推荐理由。
2. **空位与拥挤度预测**：基于近 28 天真实历史预约按「同星期加权 + 平日/周末加权 + 时间衰减」移动平均建模，输出当日 08:00–22:00 分时段预测占用率曲线、7×4 周内热力矩阵与高峰预警建议。
3. **自然语言智能找座（双引擎）**：支持配置任意 OpenAI 兼容大模型 API（环境变量 `LLM_API_KEY` / `LLM_BASE_URL` / `LLM_MODEL`），未配置 Key 或离线环境下自动无缝降级至本地中文槽位语义解析器；大模型/语义引擎仅负责提取结构化 JSON 槽位，查座与下单全部走后端真实座池，杜绝编造座位。
4. **异常占座识别与智能周报**：自动扫描近 30 天爽约率、暂离超时频次与临近取消行为生成风险评分与证据链，并支持基于真实运营指标一键生成管理分析周报。

## 二、技术架构

| 层级 | 技术选型 | 版本 |
| :--- | :--- | :--- |
| 后端框架 | Spring Boot + Spring MVC + MyBatis | Spring Boot 2.7.18 / MyBatis 2.3.1 |
| 运行环境 | JDK + Maven | JDK 1.8.0_492 / Maven 3.9.9 |
| 数据库 | MySQL（InnoDB / utf8mb4） | MySQL 8.4.0 |
| 前端框架 | Vue 3 + Vite + Vue Router | Vue 3.5.12 / Vite 5.4.10 / Node v24.15.0 |
| 可视化与工具 | ECharts + Lucide 线性图标 + QRCode | ECharts 5.5.1 / lucide-vue-next 0.460 |

## 三、快速部署与启动

### 1. 初始化数据库
在本地 MySQL 8.x 中依次执行建表与初始化脚本（种子日期基于 `CURDATE()` 动态偏移，任意时间导入均可完整演示）：

```bash
mysql -uroot -proot --default-character-set=utf8mb4 < sql/schema.sql
mysql -uroot -proot --default-character-set=utf8mb4 < sql/seed_data.sql
```

如本地 MySQL 密码不是 `root`，修改 `backend/src/main/resources/application.yml` 中的 `spring.datasource.password`（或设置环境变量 `DB_PASSWORD`）。

### 2. 启动后端（默认端口 8088）
```bash
cd backend
mvn spring-boot:run
```

运行 6 线程并发防超订测试：
```bash
cd backend
mvn test
```

### 3. 启动前端（默认端口 5173）
```bash
cd frontend
npm install
npm run dev
```

浏览器访问 `http://127.0.0.1:5173`。

## 四、预设演示账号

| 角色 | 账号 | 密码 | 说明 |
| :--- | :--- | :--- | :--- |
| 学生（正常信用） | `241411040113` | `123456` | 代万民，初始信用 96 分，历史偏好三楼靠窗带电源 |
| 学生（低信用限权） | `241411040119` | `123456` | 周清晏，信用 68 分，演示低信用限权与异常预警 |
| 楼层馆员 | `admin01` | `admin123` | 张馆员，可查看数据大屏、审申诉、维护封座、发公告 |
| 系统总管理员 | `superadmin` | `admin123` | 李主任，拥有全部权限及在线修改系统规则参数权限 |
