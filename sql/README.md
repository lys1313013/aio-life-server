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

[20261217.01](migrations/V20261217_01__add_user_extra_data.sql) 之后执行 [20261218.01](migrations/V20261218_01__username_change_log.sql)。停用旧版账号写入后，迁移将已有年度自助改名次数逐条写入 `username_change_log`，未知的前后账号和具体时间留空，再从 `sys_user.extra_data` 中删除 `usernameChange`，保留其他扩展属性。改名计数无效时整笔回滚，须先核实数据。

[20261218.02](migrations/V20261218_02__refresh_exercise_menu_icon.sql) 在 Web 和移动端包含 `tabler:run` 后执行。运动记录菜单的原图标 `mdi:run-fast` 更新为 `tabler:run`，空颜色补为 `#4D9470`，保留自定义图标和颜色。

**[20261219.01](migrations/V20261219_01__rebuild_task_board.sql) 会删除全部旧任务数据。** 先停用旧版任务读写和导出，确认可以丢弃历史任务。脚本在同一事务内删除 `task_detail`、`task`、`task_column`，新建空的 `task_project`、`task`、`task_step`，并替换相关图谱关系。失败时回滚，成功后切换到配套的新版本，不可手动重跑。

[20261219.02](migrations/V20261219_02__wardrobe_category_admin_menu.sql) 增加系统管理下的衣橱分类菜单，仅管理员可见，Web 和移动端共用。不会改写已有分类和衣物。

[20261219.03](migrations/V20261219_03__household_items.sql) 为用户字典增加可选父级，建立生活用品表、单图约束、双端菜单和 14 个公共一级分类、67 个二级分类。

[20261219.04](migrations/V20261219_04__expand_wardrobe_categories.sql) 补齐衣橱公共预设。标准目录共 13 个一级分类、140 个二级分类。已有库按公共 ID 和同级名称补缺，保留管理员调整、软删除记录、个人分类与衣物引用。同名公共父级有多个有效候选时跳过该组，个人分类不作为公共父级。[迁移测试](../tools/flyway/src/test/java/top/aiolife/migration/WardrobeCategoryMigrationIT.java)

[20261219.05](migrations/V20261219_05__refresh_household_menu_icon.sql) 将生活用品的默认购物袋换为洗护套装，未设置颜色时使用蓝紫色 `#687BD1`。先发布包含 `svg:household` 的 Web 和移动端，再升级菜单。

[20261219.06](migrations/V20261219_06__refresh_device_menu_icon.sql) 将设备菜单的默认图标换为电脑与手机，保留已有颜色。先发布包含 `svg:device-desktop-phone` 的 Web 和移动端，再升级菜单。

[20261219.07](migrations/V20261219_07__use_theme_color_for_device_menu.sql) 清空设备菜单中电脑与手机图标的固定颜色，让菜单、首页卡片和快捷导航跟随客户端主题。

[20261220.01](migrations/V20261220_01__refresh_finance_menu_icons.sql) 更新财务概览、收入、支出和账单导入的默认图标与颜色。两端需包含圆环图、加减钱袋和账单箭头资源。银行卡及自定义图标不受影响。

[20261220.02](migrations/V20261220_02__achievement_album.sql) 新增个人成就和平台逐日统计表，并新增双端「成就图鉴」菜单。先执行增量再启用新版应用，历史成就由应用回算，迁移不读取外部平台。

[20261220.03](migrations/V20261220_03__expense_refund_amount.sql) 为支出新增累计退款金额，保留历史记账金额和备注，旧记录退款金额为空。先执行增量再启用新版应用。

[20261220.07](migrations/V20261220_07__profile_achievement_and_honor_icon.sql) 将成就图鉴移至移动端「我」和 Web「个人中心」，路径改为 `/profile/achievement`，保留菜单 ID 和独立菜单锁。默认图标改为双色星标，荣誉改用双色奖杯。与新版服务端和两端入口一同更新。

已有数据库按[合并前版本升级与登记](../docs/数据库初始化与验证.md#已有库升级与登记)执行。后续增量使用高于 `20261120.01` 的新版本。

[20261124.01](migrations/V20261124_01__refresh_tablet_device_icon.sql) 将原平板预设替换为 `svg:ipad`，客户端需包含新资产。
[20261124.02](migrations/V20261124_02__refresh_electronic_device_icons.sql) 同步手机、电脑和显示器的描边图标预设。
[20261124.03](migrations/V20261124_03__refresh_vr_headset_device_icon.sql) 将 VR / AR 设备预设替换为实心头显图标。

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
