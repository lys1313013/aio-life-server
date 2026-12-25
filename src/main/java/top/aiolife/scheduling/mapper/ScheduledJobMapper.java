package top.aiolife.scheduling.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Update;
import top.aiolife.scheduling.pojo.entity.ScheduledJobEntity;

@Mapper
public interface ScheduledJobMapper extends BaseMapper<ScheduledJobEntity> {
    /** 冲突时保留原记录，不让 PostgreSQL 的重复键异常中止外层事务。 */
    @Insert("""
        INSERT INTO sys_scheduled_job (id, job_code, name, schedule_type, interval_ms, initial_delay_ms,
            cron, is_enabled, revision, is_deleted, create_user, create_time, update_user, update_time)
        VALUES (#{id}, #{jobCode}, #{name}, #{scheduleType}, #{intervalMs}, #{initialDelayMs},
            #{cron}, #{isEnabled}, #{revision}, #{isDeleted}, #{createUser}, #{createTime}, #{updateUser}, #{updateTime})
        ON CONFLICT (job_code) WHERE is_deleted = 0 DO NOTHING
        """)
    int insertIfAbsent(ScheduledJobEntity entity);

    /** 执行进度不修改管理员审计字段，旧回调不能覆盖新排期。 */
    @Update("""
        UPDATE sys_scheduled_job SET next_trigger_time = #{next}
        WHERE id = #{id} AND revision = #{revision} AND is_enabled = 1 AND is_deleted = 0
        """)
    int advance(@Param("id") Long id, @Param("revision") int revision, @Param("next") LocalDateTime next);
}
