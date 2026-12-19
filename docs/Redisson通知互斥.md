# Redisson 通知互斥

使用 [pom.xml](../pom.xml) 指定的 Redisson 核心客户端和 `StringCodec`，复用 Spring Boot 的 Redis 连接信息。用户名和密码在 Redisson 的 `Config` 上设置。单节点配置沿用数据库编号、TLS 和连接超时，业务缓存及 Sa-Token 继续通过 Lettuce 访问 Redis。集群/哨兵配置会明确报错，需要先扩展对应的 Redisson 连接模式。

## 锁的范围

- 首页卡片提醒通过统一调度锁 `scheduled-job:execution:{id}` 避免并发执行，定时和手动触发共享业务入口。
- 邮件、站内信：按通知类型、日期事件、用户和渠道加锁，锁内检查成功标记，发送成功后保留标记两天。发送失败或跳过不写成功标记，下一次触发允许再尝试；各渠道独立处理。
- 飞书入队：按用户和业务事件保护查询、插入。已有 JDBC 事务时，锁延迟到提交或回滚后释放；只使用普通 SELECT：先识别本事务已有入队；若查不到，临时挂起外层事务核对最新已提交记录，再恢复原事务插入。避免 REPEATABLE READ 旧快照造成重复入队，不使用显式数据库锁。
- 飞书重试：`notification:feishu:retry:redisson-lock`，互斥覆盖整次扫描和投递。

所有锁使用非阻塞 `tryLock()`，竞争失败立即跳过，不排队逐个执行。不指定固定 leaseTime，由 watchdog 续期。结束时直接调用 `unlock()` 停止本次续期，由 Redis 原子校验锁归属并释放。锁已转交给其他实例时，原持有者退出不会释放新持有者的锁。机制参考 [Redisson 官方锁文档](https://redisson.pro/docs/data-and-services/locks-and-synchronizers/#lock)。

## 部署和边界

事务内去重核对会短暂使用额外数据库连接；连接池需为这种读取预留容量。

首页卡片提醒依赖 [定时任务管理](定时任务管理.md#数据库与发布) 中的迁移。所有实例必须共享同一个 Redis、PostgreSQL 和业务时区。所有运行实例使用同一当前互斥实现与键约定。

成功标记解决锁释放后晚到实例再次执行的问题，不能把外部邮件/飞书发送和 Redis、数据库写入变成一个原子操作。进程在外部发送成功后、结果记录前退出，或 Redis 数据丢失、锁续期失败，仍存在重复投递窗口。发送失败不会新增自动重试任务，沿用原有触发机制。

上线前已重复入队的历史记录不会自动清理。升级当天此前已发出的邮件和站内信没有成功标记，再次触发可能再发一次。反馈状态通知、验证码限流逻辑不在本次修改范围。

## 测试

单元测试：配置映射、Lettuce 共存、锁竞争、异常释放、锁所有权、事务结束释放、发送成功/失败返回值、成功标记和首页卡片提醒业务入口。

集成测试：两个独立 Redisson 客户端模拟多实例；验证 16 路通知发送/飞书入队、晚到请求、不同渠道和日期事件、失败后再次触发、真实 watchdog 续期、重试任务互斥、数据库提交/回滚、旧快照、同一事务重复调用和不同事件并发事务。

CI 的测试任务使用自带的临时 Redis，运行会话键隔离、锁竞争、续期与所有权转移用例。本地通过 `AIO_LOCK_TEST_REDIS_PORT` 指定临时 Redis 端口。通过 `AIO_LOCK_TEST_PG_URL` 指定专用临时 PostgreSQL 数据库（测试账号 postgres，密码 notification_test）。测试会重建 `notification_delivery`，只能指向临时库。未设置对应环境变量时跳过依赖它的测试。不会发送真实邮件或飞书消息。

```bash
mvn -Dtest=DistributedLockExecutorTest,RedissonConfigTest,NotificationSenderResultTest,NotificationSendGuardTest,RedissonNotificationIntegrationTest,FeishuEnqueueLockIntegrationTest,HomeCardReminderTest test
```
