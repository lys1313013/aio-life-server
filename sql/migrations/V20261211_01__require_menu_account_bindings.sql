-- 目的：为 GitHub、LeetCode、CSDN 和微信读书菜单补充账号绑定显示条件。
-- 前置：PostgreSQL 18+，已执行此前的 Flyway 迁移。
-- 影响：仅补充四个未删除菜单的 JSON 元数据及更新时间。
-- 重跑：已有绑定条件的菜单不再匹配，执行失败由 Flyway 回滚。
-- 执行：通过 mvn -f tools/flyway/pom.xml compile flyway:migrate 执行，遇错停止。

UPDATE sys_menu AS menu
SET meta = COALESCE(menu.meta, '{}'::jsonb) ||
    jsonb_build_object('requiredBindingPlatform', binding.platform),
    update_time = CURRENT_TIMESTAMP
FROM (VALUES
    ('/coding/github', 'github'),
    ('/coding/leetcode', 'leetcode'),
    ('/coding/csdn', 'csdn'),
    ('/record/weread', 'weread')
) AS binding(path, platform)
WHERE menu.path = binding.path
  AND menu.is_deleted = 0
  AND NOT COALESCE(menu.meta ? 'requiredBindingPlatform', FALSE);
