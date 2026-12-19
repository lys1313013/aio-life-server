package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import java.util.List;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.aiolife.record.pojo.entity.TaskEntity;

public interface ITaskMapper extends BaseMapper<TaskEntity> {

    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    @Select("""
            SELECT * FROM task
            WHERE user_id = #{userId} AND id = #{id} AND is_deleted = 0 FOR UPDATE
            """)
    TaskEntity lock(@Param("userId") Long userId, @Param("id") Long id);

    /** 调用前已锁定项目，保留任务及其步骤，旧编辑草稿必须重新校验。 */
    @Update("""
            UPDATE task SET project_id = NULL, version = version + 1,
                update_user = #{userId}, update_time = #{now}
            WHERE user_id = #{userId} AND project_id = #{projectId} AND is_deleted = 0
            """)
    int detachProject(@Param("userId") Long userId, @Param("projectId") Long projectId,
                      @Param("now") LocalDateTime now);

    record Progress(Long projectId, Long total, Long completed) {}

    @Select("""
            <script>
            SELECT project_id, COUNT(*) AS total, COUNT(*) FILTER (WHERE status = 2) AS completed
            FROM task WHERE user_id = #{userId} AND is_deleted = 0 AND project_id IN
            <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            GROUP BY project_id
            </script>
            """)
    List<Progress> progress(@Param("userId") Long userId, @Param("ids") List<Long> ids);
}
