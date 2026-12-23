# 校园自习空间调度与信用治理系统（轨道 B：AI 辅助开发）

> 《智能系统开发》期末大作业作品  
> **学生姓名 / 学号**：代万民 / `241411040113`  
> **学院与专业班级**：计算机与人工智能学院 · 人工智能 24智能本04  
> **申报开发轨道**：轨道 B（AI 辅助开发）—— 深度人工重构视觉层级、去模板化与去胶囊、智能调度算法与实时治理能力落地  
> **公开仓库地址**：https://github.com/huan2187791980/campus-study-seat-system

---

## 一、项目定位与核心能力

区别于传统静态档案 CRUD 管理系统，本项目面向高校图书馆高峰期“热门静音区一位难求而相邻楼层空置、书包占座有约无人、高并发抢座超订、违约缺乏量化治理与救济通道”等真实痛点，构建了一套集**并发防超订锁座、实时状态流同步、桌贴二维码核验、负荷预测与错峰分流、自然语言排程、信用分级限权与报修/组队治理**于一体的校园自习空间调度平台。

### 核心功能矩阵

| 模块 | 核心落地机制 |
| :--- | :--- |
| **高并发防超订预约** | 事务外座位级分段公平锁 + `TransactionTemplate` 编程式事务 + InnoDB `FOR UPDATE` 行锁 + `seat.version` 乐观锁（12 线程 `CyclicBarrier` 同毫秒压测实测 0 超订） |
| **桌贴二维码与定时巡检** | 书桌固定二维码核验入座（适配 390×844 手机视口）；30 秒级定时任务自动释放超时未签到（15 分钟）与暂离超限（30 分钟）座位，并即时触发满座候补 15 分钟限时转正 |
| **微环境差异化推荐** | 结合近 60 天复选熟座记忆、平面网格左右邻座 `(rowIdx, colIdx ± 1)` 实时空闲度与跨室余座率，按「常坐熟座」「邻座全空 · 低干扰」「错峰宽松备选」三类正交维度输出推荐与事实依据 |
| **Holt 负荷预测与错峰闭环** | 基于近 28 天预约序列进行同星期季节系数 + Holt 双参数指数平滑（`alpha=0.36, beta=0.15`）并绘制置信波动带与 7×4 热力表；所选时段预测峰值 ≥ 66% 时自动触发跨室/改时一键错峰建议 |
| **自然语言检索与多日排程** | 支持 DeepSeek / OpenAI 兼容大模型 API 抽取严格 JSON 检索槽位（未配置外部 Key 时静默切换本地语义解析，杜绝编造空位），自动生成连续多日低负荷自习排程并一键批量锁座 |
| **信用分级限权与治理闭环** | 信用分低于 75 分自动限权（仅可提前 1 天预约且单次最长 2 小时），守约完结自动加分，支持在线申诉审核返分、异常占座风险识别及 `.md` 周报 / `.csv` 统计一键导出 |
| **v2 实时扩展治理模块** | 集成 SSE 实时事件流推送（`StreamController` / `RealtimeEventService`）、座位故障报修与自动换座（`SeatIncident`）、自习组队协作（`StudyTeam`）、站内通知与意见反馈、全局自习大屏看板（`BigScreenView`）及馆史/房间使用率分析 |

---

## 二、技术架构与目录结构

- **后端技术栈**：Spring Boot 2.7.18 + Spring MVC + MyBatis 2.3.1 + MySQL 8.4.0 + JWT (HS256) + SSE
- **前端技术栈**：Vue 3.5 + Vite 5.4 + Vue Router + ECharts 5.5 + Lucide 线性图标 + QRCode

```text
campus-study-seat-system/
├── .env.example                           # 数据库、JWT 与大模型 API 环境变量模板
├── sql/
│   ├── schema.sql                         # 基础 10 张业务表结构、复合索引与乐观锁字段
│   ├── seed_data.sql                      # 基于 CURDATE() 动态偏移的 72 座 + 376 条历史与当日种子数据
│   └── migrate_v2.sql                     # v2 扩展表迁移脚本（座位报修、自习组队、通知、反馈等）
├── backend/
│   ├── pom.xml                            # Maven 依赖配置
│   └── src/
│       ├── main/java/com/campus/seat/
│       │   ├── common/                    # Result、GlobalExceptionHandler、JwtUtil、AuthInterceptor、@RequireRole
│       │   ├── entity/                    # 核心与 v2 实体类（User、Seat、Reservation、SeatIncident、StudyTeam 等）
│       │   ├── mapper/                    # MyBatis @Mapper 接口层
│       │   ├── service/                   # 预约状态机、智能推荐/预测、SSE 实时事件、信用治理、报修、组队、定时任务
│       │   └── controller/                # 14 个 REST/SSE 控制器（认证、空间、预约、智能、治理、实时流、报修、组队等）
│       ├── main/resources/
│       │   ├── application.yml            # 主配置（支持 optional:classpath:application-local.yml 与环境变量注入）
│       │   ├── application-dev.yml        # 本地开发默认配置（8088 端口）
│       │   └── mapper/*.xml               # MyBatis XML 映射（含 FOR UPDATE 行锁与统计聚合 SQL）
│       └── test/java/com/campus/seat/
│           ├── ConcurrencyBookingTest.java        # 12 线程同毫秒并发抢座防超订集成测试
│           ├── SmartIntelligenceServiceTest.java  # 智能推荐、预测与排程单元测试
│           ├── StudyProfileTest.java              # 学习画像与偏好测试
│           └── service/                           # 候补、报修、馆史、房间使用率与日间占用初始化测试
├── frontend/
│   ├── vite.config.js                     # 5173 开发端口及 /api 代理至 127.0.0.1:8088
│   ├── src/
│   │   ├── api/http.js                    # Fetch 统一鉴权、Bearer Token 注入与异常处理
│   │   ├── stores/                        # auth.js、realtime.js（SSE）、ambience.js、phone.js 状态管理
│   │   ├── utils/                         # seatCompare.js、seatDay.js、studyWeek.js 等业务计算工具
│   │   ├── styles/theme.css               # 墨绿图书馆纸感视觉体系与 390px 移动窄屏响应式规则
│   │   ├── components/                    # CrowdForecastPanel.vue、QrModal.vue、WaitlistPanel.vue
│   │   └── views/                         # LoginView、WorkspaceView、SmartSearchView、BigScreenView、
│   │                                      # MyCenterView、MobileCheckinView、AdminView
│   └── tests/                             # 9 份前端核心业务与时间/候补/对比单元测试（*.test.mjs）
└── docs/
    ├── concurrency_test_12threads.txt     # 12 线程并发压测实测时间线报告
    └── screenshots/                       # 1440×900 桌面视口与 390×844 手机视口真实运行截图
```

---

## 三、本地环境与运行指南

### 1. 实测运行环境

| 组件 | 实测版本 | 说明 |
| :--- | :--- | :--- |
| **JDK / Maven** | Temurin JDK 1.8.0_492 / Maven 3.9.9 | 支持 Java 8+ |
| **Node.js / Vite** | Node.js v24.15.0 / Vite 5.4.10 | 前端默认监听 `5173`，自动代理 `/api` 至 `8088` |
| **MySQL** | MySQL Community Server 8.4.0 | 库名 `campus_study_seat`，字符集 `utf8mb4` |

### 2. 数据库初始化（按顺序导入）

```bash
mysql -uroot -proot --default-character-set=utf8mb4 < sql/schema.sql
mysql -uroot -proot --default-character-set=utf8mb4 < sql/seed_data.sql
mysql -uroot -proot --default-character-set=utf8mb4 < sql/migrate_v2.sql
```

### 3. 配置修改说明

- 后端默认激活 `application-dev.yml`（端口 `8088`，数据库 `campus_study_seat`）。若本地 MySQL 账号密码与默认 `root/root` 不同，可直接修改 `backend/src/main/resources/application-dev.yml`，或在 `backend/src/main/resources/` 下新建被 `.gitignore` 忽略的 `application-local.yml` 覆盖本地配置。
- 如需接入 DeepSeek / OpenAI 兼容大模型，可参考 `.env.example` 注入 `LLM_API_KEY`、`DB_PASSWORD`、`JWT_SECRET`，或在系统总管页面内存热配置；未配置外部 API Key 时系统自动走本地语义槽位解析，无需额外配置即可离线完整运行。

### 4. 运行测试与启动服务

```bash
# 1. 运行后端并发防超订与全量单元测试，并启动 Spring Boot（http://127.0.0.1:8088）
cd backend
mvn test
mvn spring-boot:run

# 2. 新开终端安装前端依赖、运行前端单元测试并启动 Vite（http://127.0.0.1:5173）
cd frontend
npm install
node --test tests/*.test.mjs
npm run dev
```

### 5. 答辩快捷验收账号

打开 `http://127.0.0.1:5173` 后，登录页右侧已内置四类答辩验收身份一键填入（无需手输密码）：
- **普通学生 · 代万民**（信用优秀，体验完整选座、错峰排程、扫码入座、报修与组队）
- **限权学生 · 周清晏**（信用分低于 75，体验分级限权拦截与违约申诉）
- **楼层馆员 · 张馆员**（体验申诉审核、异常占座监测与座位维护）
- **系统总管 · 李主任**（体验治理周报导出、12 项规则阈值热更新与大模型热配置）

---

## 四、轨道 B 前端“去 AI 味”重构要点

- **配色与图标克制**：采用纸感浅灰白底（`#F4F5F2`）配墨绿主色（`#1D5946`），拒绝紫蓝渐变、霓虹边框与无意义 Hero 官网首屏，全站 0 个 Emoji，统一采用 Lucide 线性矢量图标。
- **信息层级与主舞台聚焦**：将房间切换压缩为紧凑水平 Tab，公告收纳至顶栏弹窗，左侧 70% 主舞台呈现 2D 交互平面图，右侧精简为座位详情与差异化推荐。
- **去胶囊化与去引擎术语外露**：移除装饰性彩色圆点胶囊与虚高匹配分，彻底隐藏内部大模型/降级技术字样，用户界面仅呈现平实准确的业务条件确认与真实接口数据。
- **移动端真机适配**：桌面端提供 390px 扫码交互演示壳，390×844 真手机视口下自动全屏铺满、顶栏自适应折行无溢出。

---

## 五、实测验证与演进记录

- **12 线程并发防超订压测**：`ConcurrencyBookingTest` 实测 12 个并发线程同毫秒竞争同一座位，`success=1, rejected=11, dbActiveOverlap=1`，完整时间线报告见 [`docs/concurrency_test_12threads.txt`](docs/concurrency_test_12threads.txt)。
- **自动化测试覆盖**：包含 8 组后端 JUnit 集成/单元测试及 9 份前端 `.test.mjs` 单元测试。
- **分阶段开发提交**：完整保留从建库建表、后端认证与状态机、智能算法、前端去 AI 味重构到 v2 实时流/报修/组队/大屏扩展的全流程 Git 提交演进记录（详见仓库 Commits 历史与《代码说明文档》）。
