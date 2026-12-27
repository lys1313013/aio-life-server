# HTTP 查询与动作接口约定

普通查询使用 GET，分页和筛选字段通过 URL 参数传递，不发送 GET 请求体。有副作用的操作使用 POST、PUT 或 DELETE。复杂试算、导入预览等按实际 Controller 契约提交请求体。跨端字段、响应及上传规则见[API 参数规范](../../docs/API参数规范.md)。

## 任务看板（2026-12-19）

项目、任务和步骤以 [TaskController](../src/main/java/top/aiolife/record/api/TaskController.java) 为准。列表与项目分别分页，步骤按任务批量返回，独立任务的项目 ID 可空。写入沿用[任务版本与删除契约](../../docs/API参数规范.md#分页与筛选)。

## 微信编程页面数据（2026-10-21）

微信端仅请求 AIO API，由后端访问第三方，避免真机合法域名限制。以下接口要求登录并沿用 GitHub / LeetCode 菜单锁；平台账号和 Token 只从当前用户绑定读取，不接受客户端账号、Token、URL 或 GraphQL 文本：

- `GET /github/calendar`：贡献日历，返回 GitHub GraphQL 包装结构，需要已绑定 GitHub Token。
- `GET /github/repos?page=1`：本人仓库，每页 100 条；页码为 1–100，短页结束。
- `GET /github/repository/{section}?name=repo-name`：本人仓库详情；section 仅支持 `info`、`contributors`，后者最多 100 人。
- `GET /leetcode/data/{section}`：section 仅支持 `profile`、`contest`、`calendar`、`daily`、`recent`，返回对应 GraphQL 的 data 内容。

响应保留 `{ code, message, data }`。第三方 ID 输出字符串，计数保留数字；上游失败返回业务错误供页面重试，不回传上游正文或凭证。CSDN 继续使用 `/csdn/stats`、`/csdn/articles`，抓取失败不再伪装成全零或空列表。先部署后端，再上传小程序；编译通过不能代替目标服务器外网连通性和微信真机验证。

## 查询参数与动作

- Web 的 [getQuery](../../aio-life-front/apps/web-antd/src/api/query.ts) 将 `condition` 中的字段和分页参数合并为 URL 参数。移动端通过 [request](../../aio-life-mobile/src/services/api.ts) 和生成的参数白名单发送请求。数组使用重复参数，如 `statuses=in_progress&statuses=on_hold`。
- ID 保留字符串，省略无值的筛选条件，保留 `false` 和 `0`。参数按接口声明的类型、日期格式和枚举编码绑定。业务写入对省略和显式 `null` 有不同语义，见[更新规则](../../docs/API参数规范.md#业务更新字段语义)。
- 邮件验证码使用 `POST /auth/sendEmailCode`、`POST /auth/sendResetPasswordCode`，JSON 请求体为 `{"email":"user@example.com"}`。限流见[认证说明](../README.md#认证限流与可信代理)。
- 豆瓣导入预览通过 POST 提交整批记录。观影和阅读导入使用文件中的非空标题，重复记录选择覆盖时使用本次导入的标题。

## 时迹单日查询（2026-10-04）

`GET /timeRecord/query?date=YYYY-MM-DD` 仅接受单日日期，日期缺失或格式错误返回 HTTP 400。
返回 `data: TimeRecordListVO[]`，当天没有记录时返回 `[]`，不再分页或返回 `items/total`。
Web 首页、日视图和日统计，以及独立移动端已同步适配；前后端须协调发布。

单日结果以登录用户 ID 和日期为缓存键，使用 Redis `timeRecordDay:v1` 缓存，TTL 为 1 小时，空列表也缓存。
`GET /timeRecord/recommendNext` 复用同一份单日记录，每次重新计算推荐时段。分类推荐复用工作日历的同类日、时迹分类和参考日的 Redis 缓存，按本次请求的分钟和可见分类筛选唯一有效记录。
新增、修改、单条删除、整日删除在数据库事务成功提交后清理受影响日期；修改日期清理新旧两天。
事务内查询绕过共享缓存，缓存读写故障时查询回源；失效故障记录日志并由 TTL 兜底。
普通注解缓存允许极小概率的并发旧值回填，不保证强一致性。周/月范围查询不增加缓存。

尚未实测目标环境历史单日最大条数和响应体大小；发布前应在目标数据库只读测量。
契约回归使用 151 条模拟记录，验证超过旧分页上限时完整返回，不据此声称真实数据量上限。

## 用户字典缓存

`GET /userDictType/getByDictType` 使用 [UserDictDataCache](../src/main/java/top/aiolife/record/service/UserDictDataCache.java) 分开缓存原始记录。公共字典的键为 `preset:{dictType}`，个人字典为 `{userId}:{dictType}`，读取后合并。缓存名取类中的 `CACHE_NAME`，TTL 为 60 分钟。空列表也缓存。新增、修改、删除字典后清除对应缓存，有事务时在提交后清除；事务内查询和 `bank_card_tag` 不使用此缓存。Redis 读写故障回源数据库。直接 SQL 修改不触发失效；并发慢查询可能在失效后回填旧值，TTL 不构成强一致性保证。

## 时迹分类缓存（2026-10-28）

`GET /timeTrackerCategory/list` 和 `/timeTrackerCategory/all` 共用 Redis 原始分类缓存：
[TimeTrackerCategoryCache](../src/main/java/top/aiolife/record/service/TimeTrackerCategoryCache.java) 用 `preset` 表示公共分类，用用户 ID 表示个人分类及覆盖记录。缓存名取该类的 `CACHE_NAME`，数据库的公共记录使用 `user_id IS NULL`。
TTL 为 5 分钟，空列表也缓存；每次请求重新合并公共配置、个人覆盖与父级启停状态，不缓存跨用户共享的合并结果。

读取通过独立缓存 Bean 的 `@Cacheable`，显式使用 Redis `cacheManager`；TTL 和类型化 JSON 序列化集中在 [RedisConfig](../src/main/java/top/aiolife/config/RedisConfig.java)。个人新增、修改、删除、隐藏/恢复和排序发布变更事件，由 `@TransactionalEventListener(AFTER_COMMIT)` 配合 `@CacheEvict` 在事务提交后清理本人缓存；公共分类变更清理共享的公共缓存，使所有用户后续读取重新加载公共数据。账号注销也清理个人缓存。回滚不失效，无事务时立即失效，写事务中的查询绕过缓存。

采用标准 Spring Cache 注解，不使用自定义 Lua 回填令牌；并发慢查询仍可能在缓存清理后回填旧值，不保证强一致性，陈旧值由回填后的 5 分钟 TTL 兜底。缓存读取/写入故障时回源数据库，失效故障记录日志；直接 SQL 修改不触发失效，需要同步删除对应缓存键。

## 衣橱分类缓存

`GET /wardrobe/categories` 在 Redis 中按用户缓存完整分类树，包含系统预设和本人分类。空列表也缓存，写入后 5 分钟过期。事务内读取直接查库，不回填缓存。

- 个人分类增删改和账号注销清理在事务提交后删除本人的 `{wardrobeCategory:v1}:user:<userId>`。
- 系统预设增删改在事务提交后删除共享版本键 `{wardrobeCategory:v1}:preset`，所有用户的旧树立即失效，下一次读取时按需重建。旧数据由覆盖或过期清理，无需扫描用户键。
- 事务回滚保留缓存。回填前原子核对用户回源令牌和预设版本，防止并发慢查询在失效后写回旧树。Redis 读取失败时查库，写入或失效失败时记录日志。直接执行 SQL 不触发失效，需手动删除对应键或等待过期。

## 客户端重试

[Web GET 传输层](../../aio-life-front/packages/effects/request/src/request-client/get-retry.ts)在网络错误、无响应超时或 HTTP 5xx 时最多重试 3 次，间隔 300、600、1200 毫秒。[移动端请求层](../../aio-life-mobile/src/services/api.ts)仅对 GET 非超时网络故障或 HTTP 5xx 最多重试 5 次，间隔 1、2、4、8、16 秒，超时即停止。两端均不对写操作、取消、4xx 或业务失败做通用故障重试。
