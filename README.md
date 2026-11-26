# 轮渡码头客运管理系统

Spring Boot、MyBatis、MySQL 和 Knife4j 驱动的轮渡后台。三个角色共用同一服务。业务日期使用上海时间。

## 初始化与启动

现有数据库按编号补齐尚未执行的 [数据库脚本](sky-server/src/main/resources/db/ferry)，最新脚本为 `06-sailing-archive.sql`。新库按编号执行，`02-demo.sql` 可选，演示账号初始禁用。

在项目根目录打开 PowerShell 7，设置本机数据库密码、启动密钥和首个管理员密码。已有管理员时可省略管理员密码变量。普通会话有效 2 小时，记住登录为 7 天。用同一密钥启动才能继续验证已签发的 JWT。

```powershell
$env:FERRY_DB_PASSWORD = Read-Host '本机 MySQL 密码' -MaskInput
$env:FERRY_ADMIN_PASSWORD = Read-Host '首个管理员密码（至少 8 字符）' -MaskInput
if (-not $env:FERRY_JWT_SECRET) {
    $env:FERRY_JWT_SECRET = [Convert]::ToBase64String(
        [Security.Cryptography.RandomNumberGenerator]::GetBytes(32)
    )
}
mvn -DskipTests package
java -jar sky-server/target/sky-server-1.0-SNAPSHOT.jar
```

默认连接 `root@localhost:3306/ferry_terminal`。用 `FERRY_DB_HOST`、`FERRY_DB_PORT`、`FERRY_DB_NAME` 和 `FERRY_DB_USER` 覆盖连接参数。默认管理员用户名为 `ferry_admin`，可用 `FERRY_ADMIN_USERNAME` 指定。设置 `FERRY_REDIS_ENABLED=true` 可选用 Redis 登录和注册限流，主机、端口和密码由 `FERRY_REDIS_HOST`、`FERRY_REDIS_PORT`、`FERRY_REDIS_PASSWORD` 配置。

## Knife4j 联调

打开 [接口调试页](http://localhost:8080/doc.html)。调用 **POST /api/auth/login** 获取 `data.token`，在全局认证填写 `Bearer <token>`。换角色时重新填写对应令牌。

1. 管理员调用 `POST /api/admin/users` 创建售票员，角色填 `CLERK`。乘客通过 `POST /api/auth/register` 注册。
2. 管理员依次创建航线、船舶和班次，再用 `POST /api/admin/sailings/{id}/publish` 发布。班次发船时间格式为 `yyyy-MM-ddTHH:mm:ss`。
3. 乘客查询 `GET /api/sailings/{id}` 获取座位 ID，用 `PUT /api/sailings/{id}/hold` 提交 `seatIds`。调用 `POST /api/orders` 提交 `sailingId` 和 `passengers`。每位乘客填写 `seatId`、`passengerName`、`identityNo` 和 `mobile`。然后调用 `POST /api/orders/{id}/pay` 模拟支付。售票员可通过 `POST /api/counter/orders` 为游客出票。
4. 售票员通过 `GET /api/check-ins/lookup` 用 `sailingId` 和票号或订单号 `number` 查询船票，再用 `POST /api/check-ins` 提交 `sailingId` 和 `ticketNo` 完成检票。票面可通过 `GET /api/tickets/{ticketNo}/print` 获取。
5. 管理员查看 `GET /api/admin/reports`，同组接口提供 `/export` 下载 Excel、`/print` 获取打印页面。售票员查看 `GET /api/staff/reports/me`。

登录后可查 `GET /api/routes` 和 `GET /api/routes/{id}`。改签时，按原订单详情中的船票顺序提交 `seatIds`。到港后可通过 `GET /api/orders?status=INCOMPLETE_TRAVEL` 查询未全部乘船的订单。

班次取消后，窗口散客和同行人可用 `POST /api/notices/ticket-lookup` 提交该张票的 `ticketNo` 和 `identityNo` 查询退款通知。

班次报表的售票数包含直接售出和改入出票。退票率按原始售票日期归组，统计截至结束日已退款的改签链。收入占比按实收总额计算，净收入计入退款和补退差价。

管理员可用 `DELETE /api/admin/sailings/{id}` 归档已完成或已取消的班次，用 `GET /api/admin/sailings?archived=true` 查看归档列表，按 ID 仍可查看详情。已完成班次归档后继续计入历史上座率。检票统计的 `historicalCheckedCount` 包含全部历史检票记录，`validTicketCount` 统计状态为已支付、已检票或已完成的票。

班次未发船且无有效订单和有效锁座时，管理员可以保留原航线、船舶及发船时间，通过 `PUT /api/admin/sailings/{id}` 只改票价。新价格用于后续购票。

## 自动联调

从项目根目录执行 `pwsh -File scripts/smoke-ferry.ps1`。脚本使用打包后的 JAR 和本机 MySQL，自动建一个独立测试库，运行登录鉴权、并发锁座、退改签、检票和报表测试，结束后清理测试库。
