package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.record.pojo.entity.TaskProjectEntity;

public interface ITaskProjectMapper extends BaseMapper<TaskProjectEntity> {

    /** 所有项目归属写操作共用此锁，必须先锁项目再锁任务。 */
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("""
            SELECT * FROM task_project
            WHERE user_id = #{userId} AND id = #{id} AND is_deleted = 0 FOR UPDATE
            """)
    TaskProjectEntity lock(@Param("userId") Long userId, @Param("id") Long id);
}
