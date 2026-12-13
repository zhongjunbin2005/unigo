# UniGo 报名接口 JMeter 压测说明

## 压测目标

验证并发抢名额时的四件事，重点是正确性而非性能：

1. **不超卖**：10 个名额最多成功 10 人
2. **不重复**：同一用户最多一条有效报名
3. **数据一致**：MySQL 记录数、数据库名额、Redis 名额对得上
4. **性能数据**：顺带记录并发数、耗时、P95/P99

## 一、准备测试数据

### 1. 导入测试用户

执行 `压测准备-测试活动.sql` 同目录下的 SQL 之前，先创建 50 个测试用户。

用命令行连 MySQL 执行（密码按本机实际填写）：

```bash
mysql -h 127.0.0.1 -P 3306 -u root -p -e "USE unigo; INSERT INTO tb_user(phone,password,nick_name) VALUES ('13900000001','c39db5c0c96c1414de12628a5fcf5367','压测用户1');"
```

更简单的做法：在 Excel 里生成INSERT语句。
- A1 输入 `INSERT INTO tb_user(phone,password,nick_name) VALUES ('13900000`
- 用填充柄拉出 01~50
- 拼接成完整 SQL 到 Navicat 执行

所有测试用户密码都是 `123456`（数据库中存的是加盐 MD5：`c39db5c0c96c1414de12628a5fcf5367`）。

### 2. 创建压测活动

在 Navicat 或 MySQL 命令行执行：

```sql
source 项目根目录/docs/press-test/压测准备-测试活动.sql
```

或直接在 Navicat 执行 `压测准备-测试活动.sql` 文件内容。

这会创建一个 id=99、名额 10 个的压测专用活动。

### 3. 清理 Redis 旧数据

```bash
redis-cli DEL enroll:quota:99 enroll:order:99 cache:activity:99
```

### 4. 确认应用和中间件都在运行

```text
MySQL 3306 ✓
Redis 6379 ✓
RabbitMQ 5672 ✓
应用 8081 ✓
```

## 二、准备 JMeter 用户数据 CSV

JMeter 需要一份 CSV，每个线程读一行手机号，用它登录。

新建 `users.csv`，内容格式：

```csv
phone,password
13900000001,123456
13900000002,123456
13900000003,123456
...
13900000050,123456
```

Excel 生成方法：
1. A1 填 `13900000001`，B1 填 `123456`
2. A2 填 `13900000002`，选中 A1:A2 下拉填充到 50 行
3. B 列同样下拉填充
4. 首行手动加表头 `phone,password`
5. 另存为 CSV（UTF-8）到 jmeter-install 目录

## 三、JMeter 脚本配置（图形界面操作）

### 1. 打开 JMeter

双击 `apache-jmeter-5.6.3/bin/jmeter.bat`（Windows）。

### 2. 添加线程组

```text
测试计划 → 右键 → 添加 → Threads → 线程组
```

配置：

```text
线程数（用户数）：50
Ramp-up 时间（秒）：1      ← 关键！让 50 人几乎同时冲
循环次数：1
```

### 3. 添加 CSV 数据源

```text
线程组 → 右键 → 添加 → 配置元件 → CSV Data Set Config
```

配置：

```text
Filename：users.csv 的完整路径
Variable Names：phone,password
Delimiter：,
Recycle on EOF：False
Stop thread on EOF：True
```

### 4. 添加 HTTP 请求默认值

```text
线程组 → 右键 → 添加 → 配置元件 → HTTP Request Defaults
```

```text
Server Name：localhost
Port：8081
```

### 5. 添加「登录」请求

```text
线程组 → 右键 → 添加 → Sampler → HTTP Request
```

```text
Name：01-登录
Method：POST
Path：/user/login
Body Data（勾选 POST 的 body）：
{"phone":"${phone}","password":"${password}"}
```

给登录请求加 HTTP Header Manager：

```text
登录请求 → 右键 → 添加 → 配置元件 → HTTP Header Manager
```

```text
Content-Type：application/json
```

### 6. 提取 Token

```text
登录请求 → 右键 → 添加 → 后置处理器 → JSON Extractor
```

```text
Names of created variables：token
JSON Path expressions：$.data
```

说明：登录接口返回 `{"code":...,"data":"<token>"}`，`$.data` 取出 Token。

### 7. 添加「报名」请求

```text
线程组 → 右键 → 添加 → Sampler → HTTP Request
```

```text
Name：02-报名
Method：POST
Path：/enroll/99
```

给报名请求加 HTTP Header Manager：

```text
authorization：${token}
```

注意：请求头名字必须是 `authorization`，不是 `token`。

### 8. 添加结果监听器

```text
线程组 → 右键 → 添加 → 监听器 → 聚合报告
线程组 → 右键 → 添加 → 监听器 → 查看结果树
```

## 四、运行压测

1. 确认 50 个测试用户、活动 99 都已准备好
2. 点击 JMeter 顶部绿色三角「启动」
3. 等待运行完成（很快，因为只有两个请求）
4. 看「聚合报告」里的 Samples / Average / Error% 等

## 五、核对结果（最重要）

压测结束不要只看 JMeter 报告，要去数据库核对：

```sql
-- 有效报名记录数，预期 = 10
SELECT COUNT(*) FROM tb_enroll_record WHERE activity_id=99 AND status=1;

-- 数据库剩余名额，预期 = 0
SELECT quota FROM tb_activity_quota WHERE activity_id=99;
```

```bash
# Redis 剩余名额，预期 = 0
redis-cli GET enroll:quota:99
```

**预期结果**（10 名额，50 人抢）：

```text
成功报名：10 人
失败原因：其余 40 人都是「名额已满」（正常业务拒绝，不是 Bug）
有效记录数：10
数据库名额：0
Redis 名额：0
```

## 六、失败请求分类

JMeter 里的失败不一定都是问题：

```text
「名额已满」    → 正常业务拒绝 ✓
「重复报名」    → 正常业务拒绝 ✓
500 / 超时      → 这才是系统错误 ✗
```

如果失败全是「名额已满」，反而说明防超卖生效了。

## 七、清理压测数据

```sql
DELETE FROM tb_enroll_record WHERE activity_id=99;
DELETE FROM tb_activity_quota WHERE activity_id=99;
DELETE FROM tb_activity WHERE id=99;
DELETE FROM tb_user WHERE phone LIKE '139000000%';
```

```bash
redis-cli DEL enroll:quota:99 enroll:order:99 cache:activity:99
```

## 八、简历可用描述（测完填真实数字）

> 使用 JMeter 模拟 50 并发用户抢 10 个名额，最终成功 10 人、无超卖无重复，MySQL 与 Redis 名额一致。

性能数字请以实际聚合报告为准，测不出来就不要写。
