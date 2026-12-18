# 校园约（UniGo）

> 面向校园场景的活动限量预约平台。核心解决多个用户同时争抢有限名额时，如何避免超卖和重复报名，并通过 RabbitMQ 异步落库、失败重试与补偿机制保证最终一致性。

本项目是面向校园预约场景的 Java 后端项目，**当前已完成核心报名链路，并非生产系统**。项目不包含前端页面、活动发布后台、评论、点赞、排行榜和站内通知。

![校园约 UniGo 核心报名链路](docs/核心链路架构图.svg)

## 一、项目简介

校园活动中经常存在「名额有限、定时开放、短时间内大量报名」的场景，例如讲座、社团活动、实验课程和分享会。UniGo 把这类场景抽象为：

```text
限量名额
→ 并发争抢
→ 一人一次
→ 异步落库
→ 状态可查询
→ 失败可补偿
```

项目重点不是活动管理功能，而是 Redis、MySQL 和 RabbitMQ 三者如何配合完成可靠的限量预约。

### 已完成功能

- 手机号或学号 + 密码登录
- Token 存 Redis，双拦截器恢复登录态，ThreadLocal 保存当前用户
- 活动分页列表与活动详情
- 活动详情缓存：空值缓存、互斥锁、逻辑过期、TTL 随机抖动
- 剩余名额查询：优先 Redis，缺失时回退 MySQL
- 报名时间窗口校验
- Lua 原子完成名额判断、查重、扣减和防重标记
- RabbitMQ 异步落库，手动 ACK
- 消费失败重试 3 次，超过后进入死信队列
- 死信消费者先查 MySQL，再决定是否补偿 Redis
- MQ 发送异常时，生产者立即补偿 Redis
- 我的报名列表，支持分页和状态筛选
- 单活动报名状态查询
- 取消报名，事务内更新 MySQL，并补偿 Redis 名额
- 全局异常处理与统一响应结构
- 自动化单元测试及真实链路联调

### 明确未实现

- 活动或课程的创建、编辑、发布后台
- 讨论区、父子评论、点赞、ZSet 热门榜
- 站内通知、短信、邮件
- BitMap 签到、GEO 附近活动、HyperLogLog UV 统计、RateLimiter 限流
- 前端页面
- 支付、退款、权限管理
- Publisher Confirm、本地消息表或 Outbox
- 监控面板、线上部署与线上访问地址

数据库保留了 `tb_post` 和 `tb_notice` 表，但没有对应的业务接口。

## 二、技术栈

| 层次 | 技术 |
|---|---|
| JDK | 1.8 |
| 框架 | Spring Boot 2.3.12.RELEASE |
| Web | Spring MVC |
| 持久层 | MyBatis-Plus 3.4.3、MySQL 8 |
| 缓存 | Redis String、Hash、Set |
| 分布式锁 | Redisson 3.13.6 |
| 消息队列 | RabbitMQ、Spring AMQP |
| 脚本 | Redis Lua |
| 工具 | Hutool、Lombok |
| 构建与测试 | Maven、JUnit 5、Mockito |

项目使用 `javax.*` 命名空间。IDEA 中需要将 Project SDK 和 Language level 设置为 JDK 8；使用高版本 JDK 编译旧版 Lombok 可能出现 `JCImport.qualid` 错误。

## 三、核心链路

```mermaid
flowchart TD
    A[用户携带 Token 请求报名] --> B[双拦截器校验并恢复登录态]
    B --> C[校验活动报名时间窗口]
    C --> D[从 MySQL 初始化 Redis 名额]
    D --> E[执行 Lua 原子脚本]
    E --> F{名额充足且未报名}
    F -->|否| G[返回名额已满或不可重复报名]
    F -->|是| H[Redis 扣名额并写入防重 Set]
    H --> I[组装报名消息并发送 RabbitMQ]
    I --> J[接口返回 orderNo]
    J --> K[消费者加 Redisson 锁]
    K --> L[事务内查重、扣 MySQL 名额、写报名记录]
    L -->|成功| M[手动 ACK]
    L -->|失败| N{重试次数小于 3}
    N -->|是| O[次数加一并重新发送]
    N -->|否| P[NACK 进入死信队列]
    P --> Q{MySQL 已有有效记录}
    Q -->|是| R[直接 ACK，不补偿]
    Q -->|否| S[执行 Lua 返还 Redis 名额]
```

### 为什么用 Redis 和 MySQL 两份名额？

- **Redis** 负责高并发下的资格预扣。Lua 把查名额、查重、扣名额、写防重标记合成原子操作，避免多个请求同时读到最后一个名额。
- **MySQL** 负责最终落库。消费端使用 `quota > 0` 条件更新和唯一索引，保证结果可靠且不可超卖。

接口返回成功只表示：

```text
报名时间校验通过
→ Redis 已预扣资格
→ MQ 发送方法没有抛异常
```

它不代表 MySQL 已经落库。用户需要通过状态接口查询 `PROCESSING` 或 `ENROLLED`。

## 四、目录与关键类

```text
com.unigo
├── controller
│   ├── UserController             登录与当前用户
│   ├── ActivityController         活动列表、详情、剩余名额
│   └── EnrollmentController       报名、取消、列表、状态
├── service
│   ├── UserServiceImpl            登录、Token 与 Redis Hash
│   ├── ActivityServiceImpl        分页、详情与名额查询
│   ├── EnrollmentServiceImpl      报名时间、Lua 预扣、MQ、补偿
│   ├── EnrollmentQueryServiceImpl 报名列表与状态查询
│   └── EnrollmentPersistenceServiceImpl 事务落库与取消
├── listener
│   ├── EnrollmentMQListener       正常消费、重试、手动 ACK
│   └── DeadLetterMQListener       死信判断与 Redis 补偿
├── utils
│   ├── CacheClient                缓存查询通用封装
│   ├── UserHolder                 ThreadLocal 当前用户
│   ├── RedisConstants             Redis key 与 TTL
│   └── RedisData                  逻辑过期数据包装
├── config                         MVC、MyBatis-Plus、Redis、Redisson、MQ 配置
├── exception/GlobalExceptionHandler 统一异常处理
├── dto                            接口请求与响应对象
├── entity                          数据库实体
└── mapper                          MyBatis-Plus Mapper
```

Redis Lua 脚本位于 `src/main/resources`：

- `enroll.lua`：返回 `0` 成功、`1` 名额已满、`2` 重复报名、`4` 名额未初始化。
- `compensateEnroll.lua`：只有 `SREM` 成功移除防重标记时，才执行 `INCR` 返还名额。

## 五、接口说明

基础地址：`http://localhost:8081`

需要登录的接口使用请求头：

```text
authorization: 登录接口返回的 Token
```

### 5.1 用户登录

```http
POST /user/login
Content-Type: application/json
```

请求体：

```json
{
  "phone": "13800138000",
  "password": "123456"
}
```

响应 `data` 是 Token，有效期 120 分钟。

### 5.2 获取当前用户

```http
GET /user/me
```

需要登录，返回当前 ThreadLocal 中的用户信息。

### 5.3 活动列表

```http
GET /activity/list?current=1&size=10
```

公开访问。`current` 小于 1 时按 1 处理；`size` 小于 1 或大于 50 时按 10 处理。

### 5.4 活动详情

```http
GET /activity/{id}
```

公开访问。使用逻辑过期缓存；数据中没有物理 TTL，由 `expireTime` 判断是否需要后台重建。

### 5.5 剩余名额

```http
GET /activity/{id}/quota
```

公开访问。优先读取 `enroll:quota:{id}`，Redis 缺失时回退 MySQL，但查询本身不初始化 Redis。

### 5.6 提交报名

```http
POST /enroll/{activityId}
```

需要登录。响应 `data` 是本次报名流水号 `orderNo`。该接口采用异步落库，返回成功不代表报名记录已经进入 MySQL。

### 5.7 我的报名列表

```http
GET /enroll/list?current=1&size=10&status=1
```

需要登录。`status` 可传：

- `1`：有效报名
- `2`：已取消

用户 ID 从登录态获取，不接受客户端传参。

### 5.8 单活动报名状态

```http
GET /enroll/{activityId}/status
```

需要登录。返回结果：

| 状态 | 含义 |
|---|---|
| `NOT_ENROLLED` | 未报名 |
| `PROCESSING` | Redis 已预扣，MySQL 尚未落库 |
| `ENROLLED` | MySQL 已有有效报名记录 |
| `CANCELLED` | 报名已取消 |

先查 MySQL，没有记录时再查 Redis Set。MySQL 是最终结果来源。

### 5.9 取消报名

```http
DELETE /enroll/{activityId}
```

需要登录。事务内把报名状态从 `1` 改为 `2`，数据库名额加一，然后执行补偿 Lua 返还 Redis 名额并移除防重标记。

只有 MySQL 中已有报名记录时才能取消。MQ 尚未落库时，接口会提示稍后重试。

## 六、Redis 与 RabbitMQ 设计

### 6.1 Redis key

| Key | 类型 | 用途 |
|---|---|---|
| `login:token:{token}` | Hash | 登录用户信息和 Token TTL |
| `cache:activity:{id}` | String | 活动详情逻辑过期缓存 |
| `lock:cache:activity:{id}` | String | 缓存重建互斥锁 |
| `enroll:quota:{id}` | String | 活动剩余名额 |
| `enroll:order:{id}` | Set | 已抢到报名资格的用户 ID |
| `lock:enroll:{userId}` | Lock | 消费端按用户串行处理消息 |

名额 key 不设置 TTL，避免名额扣到 `0` 后因过期被错误重建。首次报名用 `setIfAbsent` 从 MySQL 初始化，避免并发覆盖。

### 6.2 活动详情缓存

`CacheClient` 实现了三种通用能力：

- `queryWithPassThrough`：空值缓存防穿透，并设置带随机抖动的 TTL。
- `queryWithMutex`：缓存重建互斥锁，其他请求等待并二次检查缓存。
- `queryWithLogicalExpire`：逻辑过期后当前请求先返回旧数据，后台线程池异步重建。

当前活动详情实际使用 `queryWithLogicalExpire`。

### 6.3 消息可靠性

- 正常队列：`unigo.enroll.queue`
- 死信交换机：`unigo.enroll.dlx`
- 死信队列：`unigo.enroll.dead.queue`
- 死信路由键：`unigo.enroll.dead`

消费者在事务成功后才执行 `basicAck`。失败时通过消息头 `x-retry-count` 记录应用层重试次数；达到 3 次后执行 `basicNack(tag, false, false)`，由死信交换机转入死信队列。

死信消费者先调用 `hasEnrollment` 查询 MySQL。如果报名已落库，则直接 ACK；否则执行补偿 Lua。补偿脚本通过 `SREM` 的返回值保证幂等，避免重复返还名额。

## 七、数据库

初始化脚本：`sql/init.sql`

| 表 | 用途 |
|---|---|
| `tb_user` | 用户信息 |
| `tb_activity` | 活动信息、报名时间窗口 |
| `tb_activity_quota` | 剩余名额与版本号 |
| `tb_enroll_record` | 报名记录 |
| `tb_post` | 讨论表，当前未实现接口 |
| `tb_notice` | 通知表，当前未实现接口 |

关键约束：

```sql
UNIQUE KEY uk_activity_id (activity_id)
UNIQUE KEY uk_user_activity (user_id, activity_id)
UNIQUE KEY uk_order_no (order_no)
```

`uk_user_activity` 意味着当前设计中，用户取消报名后不能重新报名同一活动。

## 八、启动方式

启动顺序：

```text
MySQL → Redis → RabbitMQ → 应用
```

默认端口：

| 组件 | 端口 |
|---|---|
| MySQL | 3306 |
| Redis | 6379 |
| RabbitMQ AMQP | 5672 |
| RabbitMQ 管理台 | 15672 |
| UniGo | 8081 |

步骤：

```bash
# 1. 初始化数据库
mysql -u root -p < sql/init.sql

# 2. 修改 src/main/resources/application.yaml 中的数据库、Redis、RabbitMQ 配置

# 3. 启动应用
mvn spring-boot:run
```

也可以直接在 IDEA 中运行 `UniGoApplication`。队列、交换机和绑定关系由消费者注解自动声明；如果曾经创建过参数不同的同名队列，需要先在 RabbitMQ 管理台删除再启动。

测试账号：

```text
手机号：13800138000
密码：123456
```

## 九、测试与验证

运行测试：

```bash
mvn clean test
```

最近一次结果：

```text
Tests run: 30
Failures: 0
Errors: 0
Skipped: 1
BUILD SUCCESS
```

跳过的 1 个是依赖本机完整中间件环境的 Mapper 集成测试。如需开启：

```powershell
$env:RUN_INTEGRATION_TESTS = "true"
mvn test
Remove-Item Env:RUN_INTEGRATION_TESTS
```

已完成真实链路联调：

```text
登录
→ 查询名额
→ 提交报名
→ 观察 PROCESSING
→ MQ 消费落库
→ 查询 ENROLLED
→ 查询我的报名
→ 重复报名拦截
→ 取消报名
→ 查询 CANCELLED
→ 核对 MySQL 与 Redis 名额
```

### JMeter 并发压测

针对限量名额报名场景做了并发压测：200 个并发用户抢 50 个名额（Ramp-up 1 秒）。

```text
请求总数：400（200 登录 + 200 报名）
报名成功：50（恰好等于名额数）
业务拒绝：150（名额已满，非系统错误）
HTTP 错误率：0.00%
有效报名记录：50，去重用户：50
数据库剩余名额：0
Redis 剩余名额：0，报名集合成员：50
```

结论：**无超卖、无重复报名，MySQL 与 Redis 名额数据一致。**

![JMeter 压测聚合报告](docs/压测报告.png)

压测脚本、测试活动策划与操作说明见 `docs/press-test/README.md`。

当前尚未完成的内容：

- 重复消费、落库失败、MQ 发送失败的截图化故障演练报告
- 云端部署和线上访问地址

## 十、已知边界

- Lua 扣减成功但进程在发送 MQ 前宕机，报名意图可能丢失。
- 未启用 Publisher Confirm，发送方法正常返回不等于 Broker 已持久化消息。
- Redis 整体丢失后，报名资格 Set 不能自动从 MySQL 重建。
- 取消报名时，MySQL 事务已提交而 Redis 补偿失败，只记录日志，不回滚数据库取消结果。
- 缓存互斥锁释放时直接删除 key，没有校验锁持有者。
- 当前单机部署，未做 Redis、RabbitMQ 或 MySQL 高可用。
- 活动数据通过 SQL 初始化，没有活动发布后台。
- 由于唯一索引 `UNIQUE(user_id, activity_id)`，取消后不能重新报名同一活动。

上述边界作为后续可靠性增强方向，不应当被描述成已经实现。
