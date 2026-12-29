-- PostgreSQL 18+，接 V20261229_01，适用于 sys_menu 尚无 search_keywords 的库。
-- 为有效的内置功能按路径填充搜索词，其他菜单默认无别名。不改变名称、展示端、角色或个人偏好。
-- 由 Flyway 在单一事务内执行一次，失败回滚后排障重试。验证见 MenuSearchKeywordsMigrationIT。
ALTER TABLE sys_menu
  ADD COLUMN search_keywords jsonb NOT NULL DEFAULT '[]'::jsonb,
  ADD CONSTRAINT ck_sys_menu_search_keywords CHECK (
    jsonb_typeof(search_keywords) = 'array'
    AND NOT jsonb_path_exists(search_keywords, '$[*] ? (@.type() != "string")')
  );

COMMENT ON COLUMN sys_menu.search_keywords IS '功能搜索关键词，字符串数组，空数组表示未配置别名';

UPDATE sys_menu AS m
SET search_keywords = to_jsonb(seed.words)
FROM (VALUES
  ('/finance/expense', ARRAY['记账','记一笔','记支出','花钱','消费','花销','开销','付款']),
  ('/finance/income', ARRAY['记账','记收入','工资','薪水','赚钱','进账','入账']),
  ('/finance/import', ARRAY['记账','微信账单','支付宝账单','导入账单','导入流水']),
  ('/finance/bank-cards', ARRAY['信用卡','借记卡','储蓄卡','卡包']),
  ('/finance/dashboard', ARRAY['收支统计','财务报表','账本']),
  ('/time/time-tracker', ARRAY['时间记录','记录时间','时间管理','计时','时间轴']),
  ('/time/dashboard', ARRAY['时间统计','时间分析','时间分配']),
  ('/record/movie', ARRAY['看电影','电影','追剧','电视剧','影视','影片']),
  ('/membership', ARRAY['订阅','续费','VIP','自动续费']),
  ('/record/read', ARRAY['看书','读书','书籍','书单']),
  ('/record/weread', ARRAY['看书','微信阅读','WeRead']),
  ('/record/exercise', ARRAY['跑步','健身','锻炼','记运动','骑行']),
  ('/record/think', ARRAY['灵感','想法','随手记','记灵感']),
  ('/record/memo', ARRAY['写笔记','备忘录','记事本']),
  ('/record/anniversary', ARRAY['生日','纪念日期','倒数日','倒计时']),
  ('/record/password', ARRAY['账号密码','密码管理','密码本']),
  ('/record/daily-status', ARRAY['打卡','每日打卡','每日记录']),
  ('/record/life-footprints', ARRAY['旅行','足迹地图','去过的地方']),
  ('/record/body-profile', ARRAY['身高','体重','身体数据']),
  ('/record/videoWatch', ARRAY['看视频','视频记录']),
  ('/record/event-records', ARRAY['活动记录','事件记录']),
  ('/record/milestone', ARRAY['人生大事','重要事件']),
  ('/task/todo', ARRAY['任务','提醒','待办事项','清单']),
  ('/task/goal', ARRAY['计划','愿望','年度目标']),
  ('/wardrobe', ARRAY['衣服','衣橱','穿搭','服装']),
  ('/household', ARRAY['日用品','家居用品','物品管理']),
  ('/my-hub/device', ARRAY['数码','电子产品','设备管理']),
  ('/relationship/graph', ARRAY['人脉','关系网','人物关系']),
  ('/my-hub/feedback', ARRAY['意见反馈','提建议','问题反馈'])
) AS seed(path, words)
WHERE m.path = seed.path AND m.is_deleted = 0;
