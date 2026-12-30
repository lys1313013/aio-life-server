-- 目的：业务主键和关联 ID 必须为正数，创建人、更新人允许 0 表示系统，登录账号变更必须保存完整明细。
-- 前置：PostgreSQL 18+，已执行至 V20261229_05。在维护窗口停写，避免与长事务争锁。
-- 影响：逐表加锁并校验全部已有行（含逻辑删除），锁持有到事务结束。不改写、补造或删除数据。
-- 重跑：Flyway 只执行一次。异常、锁超时均整笔回滚，按报错核实并处理原始数据后重试。
-- 执行：mvn -f tools/flyway/pom.xml compile flyway:migrate flyway:validate
-- 验证：PostgresqlMigrationIT 验证升级、失败回滚、历史明细与 ID 边界，实体映射测试核对全表覆盖。

SET LOCAL lock_timeout = '5s';

-- 旧版按年度次数迁入的负号记录无法推断账号和时间，禁止静默丢失改名次数。
DO $$
BEGIN
  IF EXISTS (
    SELECT 1 FROM username_change_log
    WHERE id <= 0 OR old_username IS NULL OR new_username IS NULL OR change_time IS NULL
  ) THEN
    RAISE EXCEPTION 'username_change_log 存在非正主键或缺少明细的历史记录，请先核实原始账号变更记录'
      USING ERRCODE = '23514';
  END IF;
END $$;

-- 同一表合并校验。可空列沿用原可空性，正数检查不改变 NULL 的语义。
-- 已有约束覆盖 expense.pay_type_id、sys_menu.parent_id，以及 honor_category.user_id、
-- user_dict_data、time_tracker_category、wardrobe_category 的 user_id 和 parent_id，不重复添加。

ALTER TABLE achievement_day
  ADD CONSTRAINT ck_achievement_day_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_achievement_day_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_achievement_day_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_achievement_day_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_achievement_day_id_positive ON achievement_day IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_achievement_day_user_id_positive ON achievement_day IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_achievement_day_create_user_nonnegative ON achievement_day IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_achievement_day_update_user_nonnegative ON achievement_day IS '更新人ID不得为负，0表示系统';

ALTER TABLE anniversary_record
  ADD CONSTRAINT ck_anniversary_record_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_anniversary_record_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_anniversary_record_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_anniversary_record_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_anniversary_record_id_positive ON anniversary_record IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_anniversary_record_user_id_positive ON anniversary_record IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_anniversary_record_create_user_nonnegative ON anniversary_record IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_anniversary_record_update_user_nonnegative ON anniversary_record IS '更新人ID不得为负，0表示系统';

ALTER TABLE api_key
  ADD CONSTRAINT ck_api_key_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_api_key_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_api_key_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_api_key_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_api_key_id_positive ON api_key IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_api_key_user_id_positive ON api_key IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_api_key_create_user_nonnegative ON api_key IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_api_key_update_user_nonnegative ON api_key IS '更新人ID不得为负，0表示系统';

ALTER TABLE api_key_log
  ADD CONSTRAINT ck_api_key_log_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_api_key_log_api_key_id_positive CHECK (api_key_id > 0);
COMMENT ON CONSTRAINT ck_api_key_log_id_positive ON api_key_log IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_api_key_log_api_key_id_positive ON api_key_log IS '关联ID有值时必须为正数';

ALTER TABLE attachment
  ADD CONSTRAINT ck_attachment_storage_object_id_positive CHECK (storage_object_id > 0),
  ADD CONSTRAINT ck_attachment_biz_id_positive CHECK (biz_id > 0),
  ADD CONSTRAINT ck_attachment_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_attachment_update_user_nonnegative CHECK (update_user >= 0),
  ADD CONSTRAINT ck_attachment_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_attachment_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_attachment_external_resource_id_positive CHECK (external_resource_id > 0);
COMMENT ON CONSTRAINT ck_attachment_storage_object_id_positive ON attachment IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_attachment_biz_id_positive ON attachment IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_attachment_create_user_nonnegative ON attachment IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_attachment_update_user_nonnegative ON attachment IS '更新人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_attachment_id_positive ON attachment IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_attachment_user_id_positive ON attachment IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_attachment_external_resource_id_positive ON attachment IS '关联ID有值时必须为正数';

ALTER TABLE b_video
  ADD CONSTRAINT ck_b_video_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_b_video_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_b_video_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_b_video_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_b_video_id_positive ON b_video IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_b_video_user_id_positive ON b_video IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_b_video_create_user_nonnegative ON b_video IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_b_video_update_user_nonnegative ON b_video IS '更新人ID不得为负，0表示系统';

ALTER TABLE bank_card
  ADD CONSTRAINT ck_bank_card_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_bank_card_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_bank_card_bank_id_positive CHECK (bank_id > 0),
  ADD CONSTRAINT ck_bank_card_cover_template_id_positive CHECK (cover_template_id > 0),
  ADD CONSTRAINT ck_bank_card_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_bank_card_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_bank_card_id_positive ON bank_card IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_bank_card_user_id_positive ON bank_card IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_bank_card_bank_id_positive ON bank_card IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_bank_card_cover_template_id_positive ON bank_card IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_bank_card_create_user_nonnegative ON bank_card IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_bank_card_update_user_nonnegative ON bank_card IS '更新人ID不得为负，0表示系统';

ALTER TABLE bank_card_cover_template
  ADD CONSTRAINT ck_bank_card_cover_template_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_bank_card_cover_template_bank_id_positive CHECK (bank_id > 0),
  ADD CONSTRAINT ck_bank_card_cover_template_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_bank_card_cover_template_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_bank_card_cover_template_id_positive ON bank_card_cover_template IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_bank_card_cover_template_bank_id_positive ON bank_card_cover_template IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_bank_card_cover_template_create_user_nonnegative ON bank_card_cover_template IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_bank_card_cover_template_update_user_nonnegative ON bank_card_cover_template IS '更新人ID不得为负，0表示系统';

ALTER TABLE bank_card_tag_rel
  ADD CONSTRAINT ck_bank_card_tag_rel_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_bank_card_tag_rel_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_bank_card_tag_rel_bank_card_id_positive CHECK (bank_card_id > 0),
  ADD CONSTRAINT ck_bank_card_tag_rel_tag_id_positive CHECK (tag_id > 0),
  ADD CONSTRAINT ck_bank_card_tag_rel_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_bank_card_tag_rel_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_bank_card_tag_rel_id_positive ON bank_card_tag_rel IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_bank_card_tag_rel_user_id_positive ON bank_card_tag_rel IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_bank_card_tag_rel_bank_card_id_positive ON bank_card_tag_rel IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_bank_card_tag_rel_tag_id_positive ON bank_card_tag_rel IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_bank_card_tag_rel_create_user_nonnegative ON bank_card_tag_rel IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_bank_card_tag_rel_update_user_nonnegative ON bank_card_tag_rel IS '更新人ID不得为负，0表示系统';

ALTER TABLE cbti_personality
  ADD CONSTRAINT ck_cbti_personality_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_cbti_personality_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_cbti_personality_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_cbti_personality_id_positive ON cbti_personality IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_cbti_personality_create_user_nonnegative ON cbti_personality IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_cbti_personality_update_user_nonnegative ON cbti_personality IS '更新人ID不得为负，0表示系统';

ALTER TABLE cbti_result
  ADD CONSTRAINT ck_cbti_result_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_cbti_result_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_cbti_result_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_cbti_result_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_cbti_result_id_positive ON cbti_result IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_cbti_result_user_id_positive ON cbti_result IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_cbti_result_create_user_nonnegative ON cbti_result IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_cbti_result_update_user_nonnegative ON cbti_result IS '更新人ID不得为负，0表示系统';

ALTER TABLE creative_work
  ADD CONSTRAINT ck_creative_work_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_creative_work_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_creative_work_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_creative_work_id_positive ON creative_work IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_creative_work_create_user_nonnegative ON creative_work IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_creative_work_update_user_nonnegative ON creative_work IS '更新人ID不得为负，0表示系统';

ALTER TABLE daily_status_option
  ADD CONSTRAINT ck_daily_status_option_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_daily_status_option_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_daily_status_option_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_daily_status_option_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_daily_status_option_id_positive ON daily_status_option IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_daily_status_option_user_id_positive ON daily_status_option IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_daily_status_option_create_user_nonnegative ON daily_status_option IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_daily_status_option_update_user_nonnegative ON daily_status_option IS '更新人ID不得为负，0表示系统';

ALTER TABLE daily_status_record
  ADD CONSTRAINT ck_daily_status_record_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_daily_status_record_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_daily_status_record_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_daily_status_record_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_daily_status_record_id_positive ON daily_status_record IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_daily_status_record_user_id_positive ON daily_status_record IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_daily_status_record_create_user_nonnegative ON daily_status_record IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_daily_status_record_update_user_nonnegative ON daily_status_record IS '更新人ID不得为负，0表示系统';

ALTER TABLE data_export_audit_event
  ADD CONSTRAINT ck_data_export_audit_event_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_data_export_audit_event_job_id_positive CHECK (job_id > 0),
  ADD CONSTRAINT ck_data_export_audit_event_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_data_export_audit_event_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_data_export_audit_event_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_data_export_audit_event_id_positive ON data_export_audit_event IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_data_export_audit_event_job_id_positive ON data_export_audit_event IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_data_export_audit_event_user_id_positive ON data_export_audit_event IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_data_export_audit_event_create_user_nonnegative ON data_export_audit_event IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_data_export_audit_event_update_user_nonnegative ON data_export_audit_event IS '更新人ID不得为负，0表示系统';

ALTER TABLE data_export_coordinator
  ADD CONSTRAINT ck_data_export_coordinator_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_data_export_coordinator_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_data_export_coordinator_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_data_export_coordinator_id_positive ON data_export_coordinator IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_data_export_coordinator_create_user_nonnegative ON data_export_coordinator IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_data_export_coordinator_update_user_nonnegative ON data_export_coordinator IS '更新人ID不得为负，0表示系统';

ALTER TABLE data_export_grant
  ADD CONSTRAINT ck_data_export_grant_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_data_export_grant_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_data_export_grant_job_id_positive CHECK (job_id > 0),
  ADD CONSTRAINT ck_data_export_grant_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_data_export_grant_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_data_export_grant_id_positive ON data_export_grant IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_data_export_grant_user_id_positive ON data_export_grant IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_data_export_grant_job_id_positive ON data_export_grant IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_data_export_grant_create_user_nonnegative ON data_export_grant IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_data_export_grant_update_user_nonnegative ON data_export_grant IS '更新人ID不得为负，0表示系统';

ALTER TABLE data_export_job
  ADD CONSTRAINT ck_data_export_job_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_data_export_job_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_data_export_job_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_data_export_job_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_data_export_job_id_positive ON data_export_job IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_data_export_job_user_id_positive ON data_export_job IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_data_export_job_create_user_nonnegative ON data_export_job IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_data_export_job_update_user_nonnegative ON data_export_job IS '更新人ID不得为负，0表示系统';

ALTER TABLE device
  ADD CONSTRAINT ck_device_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_device_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_device_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_device_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_device_id_positive ON device IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_device_user_id_positive ON device IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_device_create_user_nonnegative ON device IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_device_update_user_nonnegative ON device IS '更新人ID不得为负，0表示系统';

ALTER TABLE device_expense
  ADD CONSTRAINT ck_device_expense_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_device_expense_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_device_expense_device_id_positive CHECK (device_id > 0),
  ADD CONSTRAINT ck_device_expense_expense_id_positive CHECK (expense_id > 0),
  ADD CONSTRAINT ck_device_expense_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_device_expense_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_device_expense_id_positive ON device_expense IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_device_expense_user_id_positive ON device_expense IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_device_expense_device_id_positive ON device_expense IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_device_expense_expense_id_positive ON device_expense IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_device_expense_create_user_nonnegative ON device_expense IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_device_expense_update_user_nonnegative ON device_expense IS '更新人ID不得为负，0表示系统';

ALTER TABLE event_record
  ADD CONSTRAINT ck_event_record_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_event_record_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_event_record_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_event_record_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_event_record_id_positive ON event_record IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_event_record_user_id_positive ON event_record IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_event_record_create_user_nonnegative ON event_record IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_event_record_update_user_nonnegative ON event_record IS '更新人ID不得为负，0表示系统';

ALTER TABLE exercise_record
  ADD CONSTRAINT ck_exercise_record_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_exercise_record_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_exercise_record_exercise_type_id_positive CHECK (exercise_type_id > 0),
  ADD CONSTRAINT ck_exercise_record_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_exercise_record_update_user_nonnegative CHECK (update_user >= 0),
  ADD CONSTRAINT ck_exercise_record_time_record_id_positive CHECK (time_record_id > 0);
COMMENT ON CONSTRAINT ck_exercise_record_id_positive ON exercise_record IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_exercise_record_user_id_positive ON exercise_record IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_exercise_record_exercise_type_id_positive ON exercise_record IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_exercise_record_create_user_nonnegative ON exercise_record IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_exercise_record_update_user_nonnegative ON exercise_record IS '更新人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_exercise_record_time_record_id_positive ON exercise_record IS '关联ID有值时必须为正数';

ALTER TABLE expense
  ADD CONSTRAINT ck_expense_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_expense_expense_type_id_positive CHECK (expense_type_id > 0),
  ADD CONSTRAINT ck_expense_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_expense_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_expense_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_expense_id_positive ON expense IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_expense_expense_type_id_positive ON expense IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_expense_user_id_positive ON expense IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_expense_create_user_nonnegative ON expense IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_expense_update_user_nonnegative ON expense IS '更新人ID不得为负，0表示系统';

ALTER TABLE external_resource
  ADD CONSTRAINT ck_external_resource_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_external_resource_storage_object_id_positive CHECK (storage_object_id > 0),
  ADD CONSTRAINT ck_external_resource_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_external_resource_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_external_resource_id_positive ON external_resource IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_external_resource_storage_object_id_positive ON external_resource IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_external_resource_create_user_nonnegative ON external_resource IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_external_resource_update_user_nonnegative ON external_resource IS '更新人ID不得为负，0表示系统';

ALTER TABLE feedback
  ADD CONSTRAINT ck_feedback_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_feedback_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_feedback_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_feedback_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_feedback_id_positive ON feedback IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_feedback_user_id_positive ON feedback IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_feedback_create_user_nonnegative ON feedback IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_feedback_update_user_nonnegative ON feedback IS '更新人ID不得为负，0表示系统';

ALTER TABLE feedback_comment
  ADD CONSTRAINT ck_feedback_comment_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_feedback_comment_feedback_id_positive CHECK (feedback_id > 0),
  ADD CONSTRAINT ck_feedback_comment_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_feedback_comment_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_feedback_comment_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_feedback_comment_id_positive ON feedback_comment IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_feedback_comment_feedback_id_positive ON feedback_comment IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_feedback_comment_user_id_positive ON feedback_comment IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_feedback_comment_create_user_nonnegative ON feedback_comment IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_feedback_comment_update_user_nonnegative ON feedback_comment IS '更新人ID不得为负，0表示系统';

ALTER TABLE goal
  ADD CONSTRAINT ck_goal_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_goal_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_goal_parent_id_positive CHECK (parent_id > 0),
  ADD CONSTRAINT ck_goal_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_goal_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_goal_id_positive ON goal IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_goal_user_id_positive ON goal IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_goal_parent_id_positive ON goal IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_goal_create_user_nonnegative ON goal IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_goal_update_user_nonnegative ON goal IS '更新人ID不得为负，0表示系统';

ALTER TABLE honor_category
  ADD CONSTRAINT ck_honor_category_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_honor_category_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_honor_category_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_honor_category_id_positive ON honor_category IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_honor_category_create_user_nonnegative ON honor_category IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_honor_category_update_user_nonnegative ON honor_category IS '更新人ID不得为负，0表示系统';

ALTER TABLE honor_record
  ADD CONSTRAINT ck_honor_record_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_honor_record_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_honor_record_category_id_positive CHECK (category_id > 0),
  ADD CONSTRAINT ck_honor_record_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_honor_record_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_honor_record_id_positive ON honor_record IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_honor_record_user_id_positive ON honor_record IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_honor_record_category_id_positive ON honor_record IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_honor_record_create_user_nonnegative ON honor_record IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_honor_record_update_user_nonnegative ON honor_record IS '更新人ID不得为负，0表示系统';

ALTER TABLE household_item
  ADD CONSTRAINT ck_household_item_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_household_item_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_household_item_type_id_positive CHECK (type_id > 0),
  ADD CONSTRAINT ck_household_item_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_household_item_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_household_item_id_positive ON household_item IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_household_item_user_id_positive ON household_item IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_household_item_type_id_positive ON household_item IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_household_item_create_user_nonnegative ON household_item IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_household_item_update_user_nonnegative ON household_item IS '更新人ID不得为负，0表示系统';

ALTER TABLE import_job
  ADD CONSTRAINT ck_import_job_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_import_job_biz_id_positive CHECK (biz_id > 0),
  ADD CONSTRAINT ck_import_job_external_resource_id_positive CHECK (external_resource_id > 0),
  ADD CONSTRAINT ck_import_job_result_attachment_id_positive CHECK (result_attachment_id > 0),
  ADD CONSTRAINT ck_import_job_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_import_job_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_import_job_id_positive ON import_job IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_import_job_biz_id_positive ON import_job IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_import_job_external_resource_id_positive ON import_job IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_import_job_result_attachment_id_positive ON import_job IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_import_job_create_user_nonnegative ON import_job IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_import_job_update_user_nonnegative ON import_job IS '更新人ID不得为负，0表示系统';

ALTER TABLE income
  ADD CONSTRAINT ck_income_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_income_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_income_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_income_update_user_nonnegative CHECK (update_user >= 0),
  ADD CONSTRAINT ck_income_income_type_id_positive CHECK (income_type_id > 0);
COMMENT ON CONSTRAINT ck_income_id_positive ON income IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_income_user_id_positive ON income IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_income_create_user_nonnegative ON income IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_income_update_user_nonnegative ON income IS '更新人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_income_income_type_id_positive ON income IS '关联ID有值时必须为正数';

ALTER TABLE life_footprint
  ADD CONSTRAINT ck_life_footprint_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_life_footprint_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_life_footprint_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_life_footprint_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_life_footprint_id_positive ON life_footprint IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_life_footprint_user_id_positive ON life_footprint IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_life_footprint_create_user_nonnegative ON life_footprint IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_life_footprint_update_user_nonnegative ON life_footprint IS '更新人ID不得为负，0表示系统';

ALTER TABLE login_log
  ADD CONSTRAINT ck_login_log_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_login_log_user_id_positive CHECK (user_id > 0);
COMMENT ON CONSTRAINT ck_login_log_id_positive ON login_log IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_login_log_user_id_positive ON login_log IS '关联ID有值时必须为正数';

ALTER TABLE mail_log
  ADD CONSTRAINT ck_mail_log_id_positive CHECK (id > 0);
COMMENT ON CONSTRAINT ck_mail_log_id_positive ON mail_log IS '主键ID必须为正数';

ALTER TABLE mbti_result
  ADD CONSTRAINT ck_mbti_result_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_mbti_result_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_mbti_result_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_mbti_result_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_mbti_result_id_positive ON mbti_result IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_mbti_result_user_id_positive ON mbti_result IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_mbti_result_create_user_nonnegative ON mbti_result IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_mbti_result_update_user_nonnegative ON mbti_result IS '更新人ID不得为负，0表示系统';

ALTER TABLE membership_provider
  ADD CONSTRAINT ck_membership_provider_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_membership_provider_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_membership_provider_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_membership_provider_id_positive ON membership_provider IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_membership_provider_create_user_nonnegative ON membership_provider IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_membership_provider_update_user_nonnegative ON membership_provider IS '更新人ID不得为负，0表示系统';

ALTER TABLE membership_record
  ADD CONSTRAINT ck_membership_record_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_membership_record_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_membership_record_provider_id_positive CHECK (provider_id > 0),
  ADD CONSTRAINT ck_membership_record_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_membership_record_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_membership_record_id_positive ON membership_record IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_membership_record_user_id_positive ON membership_record IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_membership_record_provider_id_positive ON membership_record IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_membership_record_create_user_nonnegative ON membership_record IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_membership_record_update_user_nonnegative ON membership_record IS '更新人ID不得为负，0表示系统';

ALTER TABLE memo
  ADD CONSTRAINT ck_memo_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_memo_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_memo_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_memo_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_memo_id_positive ON memo IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_memo_user_id_positive ON memo IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_memo_create_user_nonnegative ON memo IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_memo_update_user_nonnegative ON memo IS '更新人ID不得为负，0表示系统';

ALTER TABLE message
  ADD CONSTRAINT ck_message_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_message_sender_id_positive CHECK (sender_id > 0),
  ADD CONSTRAINT ck_message_receiver_id_positive CHECK (receiver_id > 0),
  ADD CONSTRAINT ck_message_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_message_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_message_id_positive ON message IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_message_sender_id_positive ON message IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_message_receiver_id_positive ON message IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_message_create_user_nonnegative ON message IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_message_update_user_nonnegative ON message IS '更新人ID不得为负，0表示系统';

ALTER TABLE milestone
  ADD CONSTRAINT ck_milestone_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_milestone_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_milestone_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_milestone_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_milestone_id_positive ON milestone IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_milestone_user_id_positive ON milestone IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_milestone_create_user_nonnegative ON milestone IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_milestone_update_user_nonnegative ON milestone IS '更新人ID不得为负，0表示系统';

ALTER TABLE movie
  ADD CONSTRAINT ck_movie_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_movie_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_movie_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_movie_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_movie_id_positive ON movie IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_movie_user_id_positive ON movie IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_movie_create_user_nonnegative ON movie IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_movie_update_user_nonnegative ON movie IS '更新人ID不得为负，0表示系统';

ALTER TABLE notification_delivery
  ADD CONSTRAINT ck_notification_delivery_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_notification_delivery_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_notification_delivery_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_notification_delivery_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_notification_delivery_id_positive ON notification_delivery IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_notification_delivery_user_id_positive ON notification_delivery IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_notification_delivery_create_user_nonnegative ON notification_delivery IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_notification_delivery_update_user_nonnegative ON notification_delivery IS '更新人ID不得为负，0表示系统';

ALTER TABLE notification_preference
  ADD CONSTRAINT ck_notification_preference_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_notification_preference_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_notification_preference_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_notification_preference_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_notification_preference_id_positive ON notification_preference IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_notification_preference_user_id_positive ON notification_preference IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_notification_preference_create_user_nonnegative ON notification_preference IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_notification_preference_update_user_nonnegative ON notification_preference IS '更新人ID不得为负，0表示系统';

ALTER TABLE password_vault
  ADD CONSTRAINT ck_password_vault_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_password_vault_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_password_vault_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_password_vault_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_password_vault_id_positive ON password_vault IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_password_vault_user_id_positive ON password_vault IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_password_vault_create_user_nonnegative ON password_vault IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_password_vault_update_user_nonnegative ON password_vault IS '更新人ID不得为负，0表示系统';

ALTER TABLE password_vault_key
  ADD CONSTRAINT ck_password_vault_key_user_id_positive CHECK (user_id > 0);
COMMENT ON CONSTRAINT ck_password_vault_key_user_id_positive ON password_vault_key IS '主键用户ID必须为正数';

ALTER TABLE query_schema_relation
  ADD CONSTRAINT ck_query_schema_relation_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_query_schema_relation_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_query_schema_relation_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_query_schema_relation_id_positive ON query_schema_relation IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_query_schema_relation_create_user_nonnegative ON query_schema_relation IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_query_schema_relation_update_user_nonnegative ON query_schema_relation IS '更新人ID不得为负，0表示系统';

ALTER TABLE ranking_list
  ADD CONSTRAINT ck_ranking_list_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_ranking_list_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_ranking_list_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_ranking_list_id_positive ON ranking_list IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_ranking_list_create_user_nonnegative ON ranking_list IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_ranking_list_update_user_nonnegative ON ranking_list IS '更新人ID不得为负，0表示系统';

ALTER TABLE ranking_list_item
  ADD CONSTRAINT ck_ranking_list_item_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_ranking_list_item_ranking_list_id_positive CHECK (ranking_list_id > 0),
  ADD CONSTRAINT ck_ranking_list_item_creative_work_id_positive CHECK (creative_work_id > 0),
  ADD CONSTRAINT ck_ranking_list_item_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_ranking_list_item_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_ranking_list_item_id_positive ON ranking_list_item IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_ranking_list_item_ranking_list_id_positive ON ranking_list_item IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_ranking_list_item_creative_work_id_positive ON ranking_list_item IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_ranking_list_item_create_user_nonnegative ON ranking_list_item IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_ranking_list_item_update_user_nonnegative ON ranking_list_item IS '更新人ID不得为负，0表示系统';

ALTER TABLE read_record
  ADD CONSTRAINT ck_read_record_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_read_record_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_read_record_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_read_record_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_read_record_id_positive ON read_record IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_read_record_user_id_positive ON read_record IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_read_record_create_user_nonnegative ON read_record IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_read_record_update_user_nonnegative ON read_record IS '更新人ID不得为负，0表示系统';

ALTER TABLE statistic_view
  ADD CONSTRAINT ck_statistic_view_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_statistic_view_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_statistic_view_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_statistic_view_id_positive ON statistic_view IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_statistic_view_create_user_nonnegative ON statistic_view IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_statistic_view_update_user_nonnegative ON statistic_view IS '更新人ID不得为负，0表示系统';

ALTER TABLE storage_object
  ADD CONSTRAINT ck_storage_object_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_storage_object_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_storage_object_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_storage_object_id_positive ON storage_object IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_storage_object_create_user_nonnegative ON storage_object IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_storage_object_update_user_nonnegative ON storage_object IS '更新人ID不得为负，0表示系统';

ALTER TABLE sys_activity_log
  ADD CONSTRAINT ck_sys_activity_log_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_sys_activity_log_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_sys_activity_log_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_sys_activity_log_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_sys_activity_log_id_positive ON sys_activity_log IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_sys_activity_log_user_id_positive ON sys_activity_log IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_sys_activity_log_create_user_nonnegative ON sys_activity_log IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_sys_activity_log_update_user_nonnegative ON sys_activity_log IS '更新人ID不得为负，0表示系统';

ALTER TABLE sys_config
  ADD CONSTRAINT ck_sys_config_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_sys_config_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_sys_config_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_sys_config_id_positive ON sys_config IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_sys_config_create_user_nonnegative ON sys_config IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_sys_config_update_user_nonnegative ON sys_config IS '更新人ID不得为负，0表示系统';

ALTER TABLE sys_dict_data
  ADD CONSTRAINT ck_sys_dict_data_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_sys_dict_data_dict_type_id_positive CHECK (dict_type_id > 0),
  ADD CONSTRAINT ck_sys_dict_data_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_sys_dict_data_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_sys_dict_data_id_positive ON sys_dict_data IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_sys_dict_data_dict_type_id_positive ON sys_dict_data IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_sys_dict_data_create_user_nonnegative ON sys_dict_data IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_sys_dict_data_update_user_nonnegative ON sys_dict_data IS '更新人ID不得为负，0表示系统';

ALTER TABLE sys_dict_type
  ADD CONSTRAINT ck_sys_dict_type_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_sys_dict_type_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_sys_dict_type_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_sys_dict_type_id_positive ON sys_dict_type IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_sys_dict_type_create_user_nonnegative ON sys_dict_type IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_sys_dict_type_update_user_nonnegative ON sys_dict_type IS '更新人ID不得为负，0表示系统';

ALTER TABLE sys_menu
  ADD CONSTRAINT ck_sys_menu_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_sys_menu_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_sys_menu_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_sys_menu_id_positive ON sys_menu IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_sys_menu_create_user_nonnegative ON sys_menu IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_sys_menu_update_user_nonnegative ON sys_menu IS '更新人ID不得为负，0表示系统';

ALTER TABLE sys_region
  ADD CONSTRAINT ck_sys_region_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_sys_region_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_sys_region_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_sys_region_id_positive ON sys_region IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_sys_region_create_user_nonnegative ON sys_region IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_sys_region_update_user_nonnegative ON sys_region IS '更新人ID不得为负，0表示系统';

ALTER TABLE sys_scheduled_job
  ADD CONSTRAINT ck_sys_scheduled_job_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_sys_scheduled_job_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_sys_scheduled_job_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_sys_scheduled_job_id_positive ON sys_scheduled_job IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_sys_scheduled_job_create_user_nonnegative ON sys_scheduled_job IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_sys_scheduled_job_update_user_nonnegative ON sys_scheduled_job IS '更新人ID不得为负，0表示系统';

ALTER TABLE sys_scheduled_job_log
  ADD CONSTRAINT ck_sys_scheduled_job_log_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_sys_scheduled_job_log_job_id_positive CHECK (job_id > 0),
  ADD CONSTRAINT ck_sys_scheduled_job_log_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_sys_scheduled_job_log_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_sys_scheduled_job_log_id_positive ON sys_scheduled_job_log IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_sys_scheduled_job_log_job_id_positive ON sys_scheduled_job_log IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_sys_scheduled_job_log_create_user_nonnegative ON sys_scheduled_job_log IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_sys_scheduled_job_log_update_user_nonnegative ON sys_scheduled_job_log IS '更新人ID不得为负，0表示系统';

ALTER TABLE sys_user
  ADD CONSTRAINT ck_sys_user_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_sys_user_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_sys_user_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_sys_user_id_positive ON sys_user IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_sys_user_create_user_nonnegative ON sys_user IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_sys_user_update_user_nonnegative ON sys_user IS '更新人ID不得为负，0表示系统';

ALTER TABLE task
  ADD CONSTRAINT ck_task_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_task_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_task_project_id_positive CHECK (project_id > 0),
  ADD CONSTRAINT ck_task_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_task_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_task_id_positive ON task IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_task_user_id_positive ON task IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_task_project_id_positive ON task IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_task_create_user_nonnegative ON task IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_task_update_user_nonnegative ON task IS '更新人ID不得为负，0表示系统';

ALTER TABLE task_project
  ADD CONSTRAINT ck_task_project_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_task_project_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_task_project_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_task_project_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_task_project_id_positive ON task_project IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_task_project_user_id_positive ON task_project IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_task_project_create_user_nonnegative ON task_project IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_task_project_update_user_nonnegative ON task_project IS '更新人ID不得为负，0表示系统';

ALTER TABLE task_step
  ADD CONSTRAINT ck_task_step_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_task_step_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_task_step_task_id_positive CHECK (task_id > 0),
  ADD CONSTRAINT ck_task_step_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_task_step_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_task_step_id_positive ON task_step IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_task_step_user_id_positive ON task_step IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_task_step_task_id_positive ON task_step IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_task_step_create_user_nonnegative ON task_step IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_task_step_update_user_nonnegative ON task_step IS '更新人ID不得为负，0表示系统';

ALTER TABLE thought
  ADD CONSTRAINT ck_thought_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_thought_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_thought_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_thought_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_thought_id_positive ON thought IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_thought_user_id_positive ON thought IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_thought_create_user_nonnegative ON thought IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_thought_update_user_nonnegative ON thought IS '更新人ID不得为负，0表示系统';

ALTER TABLE time_record
  ADD CONSTRAINT ck_time_record_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_time_record_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_time_record_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_time_record_category_id_positive CHECK (category_id > 0),
  ADD CONSTRAINT ck_time_record_update_user_nonnegative CHECK (update_user >= 0),
  ADD CONSTRAINT ck_time_record_relate_id_positive CHECK (relate_id > 0);
COMMENT ON CONSTRAINT ck_time_record_id_positive ON time_record IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_time_record_user_id_positive ON time_record IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_time_record_create_user_nonnegative ON time_record IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_time_record_category_id_positive ON time_record IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_time_record_update_user_nonnegative ON time_record IS '更新人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_time_record_relate_id_positive ON time_record IS '关联ID有值时必须为正数';

ALTER TABLE time_tracker_category
  ADD CONSTRAINT ck_time_tracker_category_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_time_tracker_category_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_time_tracker_category_update_user_nonnegative CHECK (update_user >= 0),
  ADD CONSTRAINT ck_time_tracker_category_template_id_positive CHECK (template_id > 0);
COMMENT ON CONSTRAINT ck_time_tracker_category_id_positive ON time_tracker_category IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_time_tracker_category_create_user_nonnegative ON time_tracker_category IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_time_tracker_category_update_user_nonnegative ON time_tracker_category IS '更新人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_time_tracker_category_template_id_positive ON time_tracker_category IS '关联ID有值时必须为正数';

ALTER TABLE university
  ADD CONSTRAINT ck_university_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_university_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_university_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_university_id_positive ON university IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_university_create_user_nonnegative ON university IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_university_update_user_nonnegative ON university IS '更新人ID不得为负，0表示系统';

ALTER TABLE user_achievement
  ADD CONSTRAINT ck_user_achievement_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_user_achievement_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_user_achievement_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_user_achievement_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_user_achievement_id_positive ON user_achievement IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_user_achievement_user_id_positive ON user_achievement IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_user_achievement_create_user_nonnegative ON user_achievement IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_user_achievement_update_user_nonnegative ON user_achievement IS '更新人ID不得为负，0表示系统';

ALTER TABLE user_body_profile
  ADD CONSTRAINT ck_user_body_profile_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_user_body_profile_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_user_body_profile_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_user_body_profile_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_user_body_profile_id_positive ON user_body_profile IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_user_body_profile_user_id_positive ON user_body_profile IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_user_body_profile_create_user_nonnegative ON user_body_profile IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_user_body_profile_update_user_nonnegative ON user_body_profile IS '更新人ID不得为负，0表示系统';

ALTER TABLE user_dict_data
  ADD CONSTRAINT ck_user_dict_data_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_user_dict_data_template_id_positive CHECK (template_id > 0),
  ADD CONSTRAINT ck_user_dict_data_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_user_dict_data_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_user_dict_data_id_positive ON user_dict_data IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_user_dict_data_template_id_positive ON user_dict_data IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_user_dict_data_create_user_nonnegative ON user_dict_data IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_user_dict_data_update_user_nonnegative ON user_dict_data IS '更新人ID不得为负，0表示系统';

ALTER TABLE user_home_card_preference
  ADD CONSTRAINT ck_user_home_card_preference_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_user_home_card_preference_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_user_home_card_preference_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_user_home_card_preference_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_user_home_card_preference_id_positive ON user_home_card_preference IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_user_home_card_preference_user_id_positive ON user_home_card_preference IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_user_home_card_preference_create_user_nonnegative ON user_home_card_preference IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_user_home_card_preference_update_user_nonnegative ON user_home_card_preference IS '更新人ID不得为负，0表示系统';

ALTER TABLE user_menu_hidden
  ADD CONSTRAINT ck_user_menu_hidden_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_user_menu_hidden_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_user_menu_hidden_menu_id_positive CHECK (menu_id > 0),
  ADD CONSTRAINT ck_user_menu_hidden_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_user_menu_hidden_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_user_menu_hidden_id_positive ON user_menu_hidden IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_user_menu_hidden_user_id_positive ON user_menu_hidden IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_user_menu_hidden_menu_id_positive ON user_menu_hidden IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_user_menu_hidden_create_user_nonnegative ON user_menu_hidden IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_user_menu_hidden_update_user_nonnegative ON user_menu_hidden IS '更新人ID不得为负，0表示系统';

ALTER TABLE user_quick_nav
  ADD CONSTRAINT ck_user_quick_nav_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_user_quick_nav_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_user_quick_nav_menu_id_positive CHECK (menu_id > 0),
  ADD CONSTRAINT ck_user_quick_nav_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_user_quick_nav_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_user_quick_nav_id_positive ON user_quick_nav IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_user_quick_nav_user_id_positive ON user_quick_nav IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_user_quick_nav_menu_id_positive ON user_quick_nav IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_user_quick_nav_create_user_nonnegative ON user_quick_nav IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_user_quick_nav_update_user_nonnegative ON user_quick_nav IS '更新人ID不得为负，0表示系统';

ALTER TABLE user_secondary_lock_menu
  ADD CONSTRAINT ck_user_secondary_lock_menu_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_user_secondary_lock_menu_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_user_secondary_lock_menu_menu_id_positive CHECK (menu_id > 0),
  ADD CONSTRAINT ck_user_secondary_lock_menu_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_user_secondary_lock_menu_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_user_secondary_lock_menu_id_positive ON user_secondary_lock_menu IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_user_secondary_lock_menu_user_id_positive ON user_secondary_lock_menu IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_user_secondary_lock_menu_menu_id_positive ON user_secondary_lock_menu IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_user_secondary_lock_menu_create_user_nonnegative ON user_secondary_lock_menu IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_user_secondary_lock_menu_update_user_nonnegative ON user_secondary_lock_menu IS '更新人ID不得为负，0表示系统';

ALTER TABLE user_tag
  ADD CONSTRAINT ck_user_tag_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_user_tag_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_user_tag_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_user_tag_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_user_tag_id_positive ON user_tag IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_user_tag_user_id_positive ON user_tag IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_user_tag_create_user_nonnegative ON user_tag IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_user_tag_update_user_nonnegative ON user_tag IS '更新人ID不得为负，0表示系统';

ALTER TABLE user_third_party_account
  ADD CONSTRAINT ck_user_third_party_account_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_user_third_party_account_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_user_third_party_account_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_user_third_party_account_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_user_third_party_account_id_positive ON user_third_party_account IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_user_third_party_account_user_id_positive ON user_third_party_account IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_user_third_party_account_create_user_nonnegative ON user_third_party_account IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_user_third_party_account_update_user_nonnegative ON user_third_party_account IS '更新人ID不得为负，0表示系统';

ALTER TABLE username_change_log
  DROP CONSTRAINT ck_username_change_log_details,
  ALTER COLUMN old_username SET NOT NULL,
  ALTER COLUMN new_username SET NOT NULL,
  ALTER COLUMN change_time SET NOT NULL,
  ADD CONSTRAINT ck_username_change_log_details CHECK (
    old_username <> new_username AND change_year = EXTRACT(YEAR FROM change_time)
  ),
  ADD CONSTRAINT ck_username_change_log_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_username_change_log_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_username_change_log_create_user_nonnegative CHECK (create_user >= 0);
COMMENT ON CONSTRAINT ck_username_change_log_details ON username_change_log IS '前后登录账号必须不同，变更年份须与北京时间一致';
COMMENT ON COLUMN username_change_log.id IS '账号变更记录ID，由应用生成雪花ID';
COMMENT ON COLUMN username_change_log.old_username IS '变更前的登录账号';
COMMENT ON COLUMN username_change_log.new_username IS '变更后的登录账号';
COMMENT ON COLUMN username_change_log.change_time IS '变更时间，北京时间，精确到微秒';
COMMENT ON CONSTRAINT ck_username_change_log_id_positive ON username_change_log IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_username_change_log_user_id_positive ON username_change_log IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_username_change_log_create_user_nonnegative ON username_change_log IS '创建人ID不得为负，0表示系统';

ALTER TABLE wardrobe_category
  ADD CONSTRAINT ck_wardrobe_category_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_wardrobe_category_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_wardrobe_category_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_wardrobe_category_id_positive ON wardrobe_category IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_wardrobe_category_create_user_nonnegative ON wardrobe_category IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_wardrobe_category_update_user_nonnegative ON wardrobe_category IS '更新人ID不得为负，0表示系统';

ALTER TABLE wardrobe_item
  ADD CONSTRAINT ck_wardrobe_item_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_wardrobe_item_category_id_positive CHECK (category_id > 0),
  ADD CONSTRAINT ck_wardrobe_item_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_wardrobe_item_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_wardrobe_item_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_wardrobe_item_id_positive ON wardrobe_item IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_wardrobe_item_category_id_positive ON wardrobe_item IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_wardrobe_item_user_id_positive ON wardrobe_item IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_wardrobe_item_create_user_nonnegative ON wardrobe_item IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_wardrobe_item_update_user_nonnegative ON wardrobe_item IS '更新人ID不得为负，0表示系统';

ALTER TABLE wardrobe_outfit
  ADD CONSTRAINT ck_wardrobe_outfit_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_wardrobe_outfit_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_wardrobe_outfit_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_wardrobe_outfit_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_wardrobe_outfit_id_positive ON wardrobe_outfit IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_user_id_positive ON wardrobe_outfit IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_create_user_nonnegative ON wardrobe_outfit IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_update_user_nonnegative ON wardrobe_outfit IS '更新人ID不得为负，0表示系统';

ALTER TABLE wardrobe_outfit_item
  ADD CONSTRAINT ck_wardrobe_outfit_item_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_wardrobe_outfit_item_user_id_positive CHECK (user_id > 0),
  ADD CONSTRAINT ck_wardrobe_outfit_item_outfit_id_positive CHECK (outfit_id > 0),
  ADD CONSTRAINT ck_wardrobe_outfit_item_item_id_positive CHECK (item_id > 0),
  ADD CONSTRAINT ck_wardrobe_outfit_item_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_wardrobe_outfit_item_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_wardrobe_outfit_item_id_positive ON wardrobe_outfit_item IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_item_user_id_positive ON wardrobe_outfit_item IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_item_outfit_id_positive ON wardrobe_outfit_item IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_item_item_id_positive ON wardrobe_outfit_item IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_item_create_user_nonnegative ON wardrobe_outfit_item IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_wardrobe_outfit_item_update_user_nonnegative ON wardrobe_outfit_item IS '更新人ID不得为负，0表示系统';

ALTER TABLE wechat_bill_rule
  ADD CONSTRAINT ck_wechat_bill_rule_id_positive CHECK (id > 0),
  ADD CONSTRAINT ck_wechat_bill_rule_expense_type_id_positive CHECK (expense_type_id > 0),
  ADD CONSTRAINT ck_wechat_bill_rule_create_user_nonnegative CHECK (create_user >= 0),
  ADD CONSTRAINT ck_wechat_bill_rule_update_user_nonnegative CHECK (update_user >= 0);
COMMENT ON CONSTRAINT ck_wechat_bill_rule_id_positive ON wechat_bill_rule IS '主键ID必须为正数';
COMMENT ON CONSTRAINT ck_wechat_bill_rule_expense_type_id_positive ON wechat_bill_rule IS '关联ID有值时必须为正数';
COMMENT ON CONSTRAINT ck_wechat_bill_rule_create_user_nonnegative ON wechat_bill_rule IS '创建人ID不得为负，0表示系统';
COMMENT ON CONSTRAINT ck_wechat_bill_rule_update_user_nonnegative ON wechat_bill_rule IS '更新人ID不得为负，0表示系统';
