# 数据库脚本入口

仅支持 PostgreSQL 18+。执行方式见[数据库初始化与验证](../docs/数据库初始化与验证.md)，编写规则见[SQL 脚本规范](../docs/SQL脚本规范.md)。

## 当前执行链

[建表脚本](migrations/V20261110_01__postgresql_schema.sql)按业务模块定义截至 `20261120.01` 的 74 张表及其约束、索引和注释。新库按 Flyway 版本依次执行建表和以下公共种子。

| 种子 | 版本 |
| --- | --- |
| CBTI 人格 | [20261110.02.001](migrations/V20261110_02_001__cbti_personalities.sql) |
| 数据导出协调记录 | [20261110.02.002](migrations/V20261110_02_002__data_export_coordinator.sql) |
| 荣誉分类 | [20261110.02.003](migrations/V20261110_02_003__honor_categories.sql) |
| 会员平台 | [20261110.02.004](migrations/V20261110_02_004__membership_providers.sql) |
| 银行字典 | [20261110.02.005](migrations/V20261110_02_005__bank_dictionary.sql) |
| 系统菜单 | [20261110.02.006](migrations/V20261110_02_006__menus.sql) |
| 工作日历 | [20261110.02.007](migrations/V20261110_02_007__work_calendar_2026.sql) |
| 系统配置 | [20261110.02.008](migrations/V20261110_02_008__sys_config.sql) |
| 行政区划 | [20261110.02.009](migrations/V20261110_02_009__regions.sql) |
| 公共支付方式 | [20261110.02.010](migrations/V20261110_02_010__payment_methods.sql) |
| 衣橱分类 | [20261110.02.011](migrations/V20261110_02_011__wardrobe_categories.sql) |
| 数据库图谱关系 | [20261118.12](migrations/V20261118_12__query_schema_relation.sql) |
| 豆瓣电影和读书 Top 250 | [20261118.14](migrations/V20261118_14__douban_top250.sql) |
| 高校目录 | [20261119.04](migrations/V20261119_04__seed_universities.sql) |

上述种子之后继续执行 [migrations](migrations/) 中的适用增量。已登记数据库使用自身的 Flyway 历史确定待执行版本。合并前的库及无历史的非空库先看[已有库升级与登记](../docs/数据库初始化与验证.md#已有库升级与登记)。日常新增 `V` 必须高于仓库已有的最高版本，不能以历史合并日期作为起点。

## 升级前重点核对

以下按影响分类，实际执行顺序及待执行版本以 Flyway 为准。查阅各待执行文件的前置条件，不从本文挑选脚本单独执行。

### 数据转换与约束

**[20261219.01](migrations/V20261219_01__rebuild_task_board.sql) 会删除全部旧任务数据。** 先停用旧版任务读写和导出，确认可以丢弃历史任务。脚本在同一事务内删除 `task_detail`、`task`、`task_column`，新建空的 `task_project`、`task`、`task_step`，并替换相关图谱关系。失败时回滚，成功后切换到配套的新版本，不可手动重跑。

- [闪念备注](migrations/V20261129_02__thought_remark.sql)把未删除的关联事件按创建时间、ID 升序合并到备注并删除旧关联表。[移除豆瓣标题补全队列](migrations/V20261202_01__remove_douban_title_fetch.sql)会删除队列字段。先确认旧实例已停止依赖相应结构。
- [20261217.01](migrations/V20261217_01__add_user_extra_data.sql) 之后执行 [20261218.01](migrations/V20261218_01__username_change_log.sql)。停用旧版账号写入后，迁移将已有年度自助改名次数逐条写入 `username_change_log`，未知的前后账号和具体时间留空，再从 `sys_user.extra_data` 中删除 `usernameChange`，保留其他扩展属性。改名计数无效时整笔回滚，须先核实数据。
- [20261230.01 业务 ID 范围约束](migrations/V20261230_01__positive_business_ids.sql) 在 20261229.05 后执行。请在维护窗口停写，迁移逐表检查存量记录（含逻辑删除）并持锁至事务结束，单次等锁上限为 5 秒。主键和关联 ID 必须为正数，创建人和更新人允许为 0，可空关联仍可留空。若旧版迁入的改名次数仍缺明细或使用负数 ID，迁移会拒绝升级。需从可信记录核实前后账号、时间及正数主键，保留本人年度次数，不自动删除或伪造明细。处理报错数据后重新执行 Flyway。
- [支出支付方式必填](migrations/V20261223_02__require_expense_payment.sql)要求包括逻辑删除行在内的全部支出均有正数支付方式 ID。缺失或非正数会使迁移失败，脚本不自动补值。
- [密码库密钥封装](migrations/V20261223_07__password_vault_key.sql)只创建封装表和更新注释，不会转换已有记录。部署前核实已有记录的账号具备对应封装。当前[密钥服务](../src/main/java/top/aiolife/record/service/VaultKeyService.java)会阻止有记录但缺少封装的账号重新初始化。业务规则见[密码库](../../docs/密码库.md)。
- [衣橱搭配](migrations/V20261223_06__wardrobe_outfits.sql)后续支持[名称留空](migrations/V20261225_01__optional_wardrobe_outfit_name.sql)和[多场景](migrations/V20261225_02__wardrobe_outfit_scenes.sql)。场景由单值转为数组，会锁表并重写已有数据，需核对发布窗口和各版本读写能力。

### 服务与客户端配套

- [周期目标](migrations/V20261223_03__goal_cycles.sql)、[统计视图](migrations/V20261223_04__statistic_views.sql)和[一次性目标视图](migrations/V20261223_05__goal_single_view.sql)配套上线。保留原手动及 GraphQL 目标，核对管理员入口及已发布视图。
- [生活用品采购来源](migrations/V20261224_01__household_purchase_source.sql)与[浏览器采集](../docs/浏览器采集接口.md)配套。[定时任务间隔](migrations/V20261225_03__scheduled_job_intervals.sql)保留既有 Cron 和启停状态，后续间隔与下次触发时间由[调度服务](../docs/定时任务管理.md)维护。
- [二级运动分类](migrations/V20261226_01__exercise_types.sql)将原项目就地归组，保留 ID。计量、筛选和目标口径见[运动分类说明](../../docs/需求/运动类型与时迹时长联动.md)。
- [支出日期与时刻拆分](migrations/V20261229_04__split_expense_date_time.sql)会锁表并重建明细索引。停用旧版读写和导出，迁移后同步部署后端、Web 和移动端。已有支出保留原时刻，无法区分旧版默认零点与实际零点。已有统计视图的支出日期字段同步改为 `expenseDate`。
- [支付宝退款单号](migrations/V20261226_02__expense_alipay_refund_ids.sql)需先迁移再部署后端与两端导入器。只新增可空列，不回填历史批次或修改金额。

### 菜单、资源与公共预设

[20270101.01 运动分类图标](migrations/V20270101_01__exercise_category_icons.sql) 在 20261231.05 后执行。先发布包含 `svg:exercise-*` 和 `mdi:billiards` 的 Web 和移动端，再更新 5 个公共分组和 37 个运动项目的图标。按分组、层级、名称和原图标匹配，跳过同组重名、已删除、自定义图标及个人配置。[升级测试](../tools/flyway/src/test/java/top/aiolife/migration/ExerciseCategoryIconMigrationIT.java)

[20261231.05 七个功能改为固定入口](migrations/V20261231_05__remove_fixed_entry_menus.sql) 在 20261231.04 后执行。暂停菜单、锁、偏好写入，同步更新服务端、Web 和移动端。按路径、路由名和组件核实七条菜单，按实际 ID 物理删除对应菜单及其快捷项、隐藏偏好和所有独立锁，保留个人分类管理和系统管理的分组锁。原 AI 接入分组保留查询功能，默认标题改为数据查询。身份、子菜单或其他重定向冲突时回滚。执行前备份四张表，执行后核实七项及其引用均已清理。

[20261231.04 密码菜单图标](migrations/V20261231_04__refresh_password_menu_icon.sql) 在 20261231.03 后执行。先发布已包含 `tabler:lock-password` 的 Web 和移动端。只替换有效密码菜单的初始钥匙和旧挂锁，保留原色与其他自定义图标。

[20261231.03 字典菜单并入系统管理](migrations/V20261231_03__move_dictionary_menus_to_system.sql) 在 20261231.02 后执行。暂停菜单和个人菜单配置写入。将字典类型、字典数据移至系统配置之后，保留原 ID、路径、独立锁及个人偏好，并继承系统管理目录锁。删除配置管理目录 1800 和该目录的快捷导航、隐藏偏好及已失效的锁关联。目录授权不符、子项异常、重定向或有效目录锁会触发回滚，先核实并处理冲突再重试。

[20261231.02 移除会员平台独立菜单](migrations/V20261231_02__remove_membership_provider_menu.sql) 在 20261231.01 后执行。暂停菜单与个人菜单配置写入，同步更新后端、Web 和移动端。脚本物理删除菜单 1911 及对应快捷导航和隐藏偏好，保留平台与订阅。发现单独限制的授权、子菜单、重定向或有效独立二级锁时回滚，先核实并处理对应配置再重试。新入口继承系统管理目录的授权和二级锁。

[20261230.02 移除用户字典管理菜单](migrations/V20261230_02__remove_user_dict_admin_menu.sql) 在 20261230.01 后执行。六项公共分类改用系统管理目录授权。升级时配套更新 Web、移动端和后端，旧客户端依赖菜单 1903。迁移前暂停菜单配置写入，确认 1903 未单独限制角色、展示端或账号绑定，且无子菜单、重定向、二级锁、快捷导航或隐藏偏好关联。发现冲突时迁移回滚，须先核实处理，不能直接清除用户配置。

[20261219.03](migrations/V20261219_03__household_items.sql) 为用户字典增加可选父级，建立生活用品表、单图约束、双端菜单和 14 个公共一级分类、67 个二级分类。

[20261219.04](migrations/V20261219_04__expand_wardrobe_categories.sql) 补齐衣橱公共预设。标准目录共 13 个一级分类、140 个二级分类。已有库按公共 ID 和同级名称补缺，保留管理员调整、软删除记录、个人分类与衣物引用。同名公共父级有多个有效候选时跳过该组，个人分类不作为公共父级。[迁移测试](../tools/flyway/src/test/java/top/aiolife/migration/WardrobeCategoryMigrationIT.java)

- [20261219.02](migrations/V20261219_02__wardrobe_category_admin_menu.sql) 增加系统管理下的衣橱分类菜单，仅管理员可见，Web 和移动端共用。不会改写已有分类和衣物。 [公共分类入口调整](migrations/V20261224_02__profile_admin_categories.sql)后，从个人中心的「分类管理（管理员）」进入。
- [20261220.02](migrations/V20261220_02__achievement_album.sql) 新增个人成就和平台逐日统计表，并新增双端「成就图鉴」菜单。先执行增量再启用新版应用，历史成就由应用回算，迁移不读取外部平台。 [20261220.07](migrations/V20261220_07__profile_achievement_and_honor_icon.sql) 将成就图鉴移至移动端「我」和 Web「个人中心」，路径改为 `/profile/achievement`，保留菜单 ID 和独立菜单锁。默认图标改为双色星标，荣誉改用双色奖杯。与新版服务端和两端入口一同更新。 [佩戴状态](migrations/V20261220_08__achievement_wear.sql)保存在服务端。
- [20261220.03](migrations/V20261220_03__expense_refund_amount.sql) 为支出新增累计退款金额，保留历史记账金额和备注，旧记录退款金额为空。先执行增量再启用新版应用。
- 客户端应先具备对应资源，再启用变更后的菜单图标。设备相关调整包括[平板](migrations/V20261124_01__refresh_tablet_device_icon.sql)、[电子设备](migrations/V20261124_02__refresh_electronic_device_icons.sql)、[VR / AR](migrations/V20261124_03__refresh_vr_headset_device_icon.sql)、[设备菜单](migrations/V20261219_06__refresh_device_menu_icon.sql)和[主题色](migrations/V20261219_07__use_theme_color_for_device_menu.sql)。
- 同步检查[运动](migrations/V20261218_02__refresh_exercise_menu_icon.sql)、[生活用品](migrations/V20261219_05__refresh_household_menu_icon.sql)、[财务](migrations/V20261220_01__refresh_finance_menu_icons.sql)及[记录菜单](migrations/V20261220_09__refresh_record_menu_icons.sql)。跨端来源见[图标与颜色统一规则](../../docs/图标与颜色统一规则.md)。

## 公共来源与后续维护

`reference/banks/` 等目录保存公共来源快照与许可，不是可执行脚本。生成器只输出待审阅草稿，不覆盖已执行迁移。后续 SQL 按同类合并、异类分开维护，并遵守 Flyway 版本不可改写的约定。

### 衣橱分类

参考 [Google 中文商品分类](https://www.google.com/basepages/producttype/taxonomy-with-ids.zh-CN.txt) 的服饰与配饰、[优衣库中国商品导航](https://www.uniqlo.cn/c/4221230005.html) 和 [Shopify 产品分类与属性说明](https://help.shopify.com/zh-CN/manual/products/details/product-category)，按个人衣橱的两级结构整理。品牌、颜色、尺码、季节沿用衣物字段。同一件衣物优先选具体品类，例如单件西装外套归入外套，整套西装归入套装。下装中的裙子对应半身裙，连衣裙沿用已有的套装分组。

## 高校目录

[高校目录种子](migrations/V20261119_04__seed_universities.sql) 导入教育部《全国高等学校名单》截至 2026-06-17 的完整中国大陆名录，共 3,196 所。教育部于 2026-06-18 发布名单，范围覆盖普通高校 2,952 所（本科 1,412 所、高职专科 1,540 所）及成人高校 244 所。[教育部公告](https://www.moe.gov.cn/jyb_xxgk/s5743/s5744/202606/t20260618_1441074.html)

| 原始附件 | SHA-256 |
| --- | --- |
| [全国普通高等学校名单 XLS](https://hudong.moe.gov.cn/jyb_xxgk/s5743/s5744/202606/W020260618416094865984.xls) | `29c40f083b639888e429cf40b68f9a75782d1ce81131c99aabca65b65b36eaea` |
| [全国成人高等学校名单 XLS](https://hudong.moe.gov.cn/jyb_xxgk/s5743/s5744/202606/W020260618307096079727.xls) | `34765edba0ceda935ca7d4455bc2eb105b94eee8d8d4d7c9150fba327cf11bbf` |

种子保留附件中的学校名称及备注，按附件的省级分组名称匹配 `sys_region` 的省级编码，覆盖 31 个省级地区。种子 ID 按两份附件的行序预分配，后续更新名单时应保留现有高校 ID。迁移使用仓库内固定数据，可离线执行，若有省级编码无法关联则整份种子迁移回滚。

## 豆瓣榜单

[豆瓣榜单种子](migrations/V20261118_14__douban_top250.sql)各导入 250 个电影和读书条目。观影和阅读的外部系统编码及条目 ID 由当前表生成列从 URL 提取。普通页面只读本地榜单和图片缓存。

在后端仓库根目录运行以下命令，路径参数使用下一个尚未占用的 Flyway 版本。Python 环境需安装 `beautifulsoup4`。生成器只读取官方榜单分页，校验成功后创建新文件。审阅名次变化后按项目的独立 Flyway 入口执行迁移。

```bash
python3 sql/reference/refresh_douban_rankings.py sql/migrations/VYYYYMMDD_NN__refresh_douban_rankings.sql
```
