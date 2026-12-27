package top.aiolife.feedback.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import top.aiolife.feedback.pojo.entity.FeedbackEntity;
import top.aiolife.sso.pojo.entity.UserEntity;

/**
 * 反馈 Mapper
 *
 * @author Ethan
 * @date 2026/07/19
 */
public interface FeedbackMapper extends BaseMapper<FeedbackEntity> {
    /** 与登录角色一致，按逗号分隔后的完整角色判断。投递时只锁定指定账号。 */
    @Select("""
            <script>
            SELECT id, username, nickname FROM sys_user
            WHERE is_deleted = 0 AND erasure_requested_at IS NULL
              AND 'admin' = ANY(string_to_array(role, ','))
            <if test="ids != null">
              AND id IN <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </if>
            ORDER BY id
            <if test="ids != null">FOR SHARE</if>
            </script>
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<UserEntity> selectFeedbackAdmins(@Param("ids") List<Long> ids);

    /** 反馈写入事务提交前，名单与收件账号的角色都不能被并发修改。 */
    @Select("SELECT config_value FROM sys_config WHERE config_key = #{key} AND is_deleted = 0 FOR SHARE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    String lockRecipientConfig(@Param("key") String key);
}
