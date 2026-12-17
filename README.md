# 校园自习空间资源调度与信用治理系统（轨道 B：AI 辅助开发）

- **课程名称**：《智能系统开发》期末大作业
- **学生姓名 / 学号**：代万民 / `241411040113`
- **学院与班级**：计算机与人工智能学院 · 人工智能 24智能本04
- **申报开发轨道**：轨道 B（AI 辅助开发）

## 一、项目定位与差异化设计

区别于常规“图书/学生基础信息增删改查管理系统”，本项目聚焦高校图书馆高峰期**公共自习空间资源紧缺、占座空置与冷热楼层负荷失衡**三大现实治理难题，围绕**并发座位调度、分时负荷预测与错峰分流、多维邻域差异化推荐、周期学习排程、信用分级限权闭环**构建完整系统：

1. **事务外分段锁 + 行锁 + 乐观锁防超订架构**：在 `ReservationService` 中采用「`seatId` 公平互斥锁（包裹在事务边界外）+ `TransactionTemplate` 编程式事务 + InnoDB `SELECT ... FOR UPDATE` + `seat.version` 乐观锁」，通过 12 线程 `CyclicBarrier` 同毫秒抢座集成测试（`threads=12, success=1, rejected=11, dbActiveOverlap=1`，实录见 `docs/concurrency_test_12threads.txt`）。
2. **Holt 季节-趋势负荷预测与嵌入式错峰引导闭环**：基于近 28 天真实预约序列进行周季节分解与双参数指数平滑（含波动置信区间带），并在空间调度台直接检测高负荷时段，主动给出可一键切换的跨室分流或错峰时段方案。
3. **空间微环境 + 熟座记忆的差异化推荐**：综合个人历史复选熟座、同排左右邻座实时空闲度、远离主过道安静度与跨室余座率，按互补归因视角输出差异化推荐依据（`常坐熟座`、`邻座全空 · 低干扰`、`错峰宽松备选`），杜绝模板复读与同质化虚高打分。
4. **自然语言选座与多日周期学习排程（双引擎静默无缝切换）**：支持接入 DeepSeek / OpenAI 兼容大模型 API（环境变量 `LLM_API_KEY` 或总管理员后台内存热配置），未配置或离线环境下静默无缝走本地中文语义槽位解析；支持一次性规划未来 2–3 天低负荷错峰自习排程并一键批量锁座，所有候选座位 100% 来自后端真实可用座池。
5. **信用分级限权与满座候补自动递补**：30 秒级 `@Scheduled` 定时巡检自动释放超时未签到（15 分钟）与暂离超限（30 分钟）座位，扣减信用分并按序自动匹配满座候补队列；信用分低于 75 分自动触发限权（仅提前 1 天、单次最长 2 小时），配套学生申诉与馆员审核返分闭环。

## 二、技术架构

| 层级 | 技术选型 | 实测版本 |
| :--- | :--- | :--- |
| 后端核心框架 | Spring Boot + Spring MVC + MyBatis | Spring Boot 2.7.18 / MyBatis 2.3.1 |
| 运行与构建工具 | JDK + Maven | Temurin JDK 1.8.0_492 / Maven 3.9.9 |
| 关系型数据库 | MySQL（InnoDB / utf8mb4） | MySQL 8.4.0 |
| 前端框架与工程化 | Vue 3 + Vite + Vue Router | Vue 3.5.12 / Vite 5.4.10 / Node v24.15.0 |
| 图表与交互组件 | ECharts + Lucide 线性图标 + QRCode | ECharts 5.5.1 / lucide-vue-next 0.460 |

## 三、核心 RESTful 接口清单

后端统一返回结构 `{ "code": 200, "msg": "ok", "data": ... }`，鉴权采用 `Authorization: Bearer <JWT>` 配合 `@RequireRole` 拦截器：

| 模块 | 方法 | 接口路径 | 权限要求 | 功能说明 |
| :--- | :--- | :--- | :--- | :--- |
| 认证与规则 | `POST` | `/api/auth/login` | 公开 | 学号/教工号登录，签发 HS256 JWT |
| 认证与规则 | `POST` | `/api/auth/register` | 公开 | 新学生注册并初始化 100 信用分 |
| 认证与规则 | `GET` | `/api/auth/me` | 登录用户 | 获取当前脱敏身份与实时信用分 |
| 认证与规则 | `PUT` | `/api/auth/preferences` | 登录用户 | 更新个人冷启动偏好标签 |
| 认证与规则 | `GET` | `/api/auth/rules` | 公开 | 查询当前生效的签到/暂离/限权阈值 |
| 空间与平面图 | `GET` | `/api/rooms` | 公开 | 查询 1–4 层自习室指定时段实时余座与占用率 |
| 空间与平面图 | `GET` | `/api/rooms/{roomId}/seats` | 公开/登录 | 获取自习室 2D 平面座位矩阵及单座全日占用时间轴 |
| 空间与平面图 | `PUT` | `/api/rooms/seats/{seatId}/status` | `ADMIN`+ | 座位乐观锁检修封座 / 恢复开放 |
| 预约状态机 | `POST` | `/api/reservations` | 登录用户 | 防超订锁定座位（含信用分级限权与冲突校验） |
| 预约状态机 | `GET` | `/api/reservations/my` | 登录用户 | 查询本人预约列表（支持按状态过滤） |
| 预约状态机 | `POST` | `/api/reservations/{id}/checkin` | 登录用户 | 预约单扫码签到（`PENDING_CHECKIN → IN_USE`） |
| 预约状态机 | `POST` | `/api/reservations/checkin-by-qr` | 登录用户 | 移动端凭桌贴二维码一键完成签到或暂离返座 |
| 预约状态机 | `POST` | `/api/reservations/{id}/temp-leave` | 登录用户 | 在座登记暂离并计算保留截止时间 |
| 预约状态机 | `POST` | `/api/reservations/{id}/return` | 登录用户 | 暂离返座恢复使用 |
| 预约状态机 | `POST` | `/api/reservations/{id}/extend` | 登录用户 | 在座无冲突续约延长 |
| 预约状态机 | `POST` | `/api/reservations/{id}/checkout` | 登录用户 | 主动签退释放座位、结算守约加分并触发候补递补 |
| 预约状态机 | `POST` | `/api/reservations/{id}/cancel` | 登录用户 | 取消待签到预约（管理员可强制释放异常占座） |
| 信用与申诉 | `GET` | `/api/credit/summary` | 登录用户 | 查询个人信用分、限权状态、预约额度与变动流水 |
| 信用与申诉 | `POST` | `/api/credit/appeals` | 登录用户 | 对违约记录提交客观原因申诉 |
| 信用与申诉 | `POST` | `/api/credit/appeals/{id}/review` | `ADMIN`+ | 管理员审核申诉（通过时自动返还信用分并记流水） |
| 满座候补 | `POST` | `/api/waitlist` | 登录用户 | 加入满座候补队列 |
| 满座候补 | `POST` | `/api/waitlist/{id}/confirm` | 登录用户 | 限时确认候补递补名额并转为正式预约 |
| 智能调度层 | `GET` | `/api/smart/recommend` | 公开/登录 | 多维邻域与熟座差异化推荐空位 |
| 智能调度层 | `GET` | `/api/smart/forecast` | 公开 | Holt 季节-趋势逐小时占用率预测（含波动带与周热力表） |
| 智能调度层 | `GET` | `/api/smart/peak-shift` | 公开/登录 | 检测所选时段拥挤度并生成跨室/改时错峰调度方案 |
| 智能调度层 | `POST` | `/api/smart/nlp-book` | 登录用户 | 自然语言选座与多日周期自习排程解析匹配 |
| 智能调度层 | `POST` | `/api/smart/study-plan/apply` | 登录用户 | 一键批量锁定多日错峰学习排程 |
| 治理与统计 | `GET` | `/api/smart/analytics` | `ADMIN`+ | 近 30 日各室吞吐、学时、违约趋势、高频座位与异常名单 |
| 治理与统计 | `POST` | `/api/smart/weekly-report` | `ADMIN`+ | 生成结构化治理指标与三段式周报（含 Markdown 导出源） |
| 治理与统计 | `PUT` | `/api/admin/rules/{key}` | `SUPER_ADMIN` | 在线热更新系统调度与信用治理规则阈值 |
| 治理与统计 | `PUT` | `/api/smart/llm-config` | `SUPER_ADMIN` | 运行时配置 DeepSeek / OpenAI 兼容 API 参数 |

## 四、环境配置与本地启动

### 1. 导入数据库（日期基于 `CURDATE()` 动态偏移，任意时间导入均可完整演示）
```bash
mysql -uroot -proot --default-character-set=utf8mb4 < sql/schema.sql
mysql -uroot -proot --default-character-set=utf8mb4 < sql/seed_data.sql
```

### 2. 配置环境变量（可选，未设置时默认启用 `dev` 本地开发 Profile）
参考根目录 `.env.example`，可通过环境变量覆盖 `DB_USERNAME`、`DB_PASSWORD`、`JWT_SECRET`、`LLM_API_KEY`（或 `DEEPSEEK_API_KEY`）。

### 3. 启动后端（端口 8088）与运行 12 线程并发压测
```bash
cd backend
mvn test            # 运行 12 线程同毫秒抢座防超订测试
mvn spring-boot:run
```

### 4. 启动前端（端口 5173）
```bash
cd frontend
npm install
npm run dev
```

访问 `http://127.0.0.1:5173`。演示账号：
- 正常信用学生：`241411040113` / `123456`（代万民，信用 96）
- 低信用受限学生：`241411040119` / `123456`（周清晏，信用 68）
- 楼层馆员：`admin01` / `admin123`
- 系统总管：`superadmin` / `admin123`
