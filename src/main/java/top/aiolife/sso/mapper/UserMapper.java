package top.aiolife.sso.mapper;

import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import top.aiolife.sso.pojo.entity.UserEntity;

/**
 * 类功能描述
 *
 * @author Lys
 * @date 2025/04/04 12:42
 */
public interface UserMapper extends BaseMapper<UserEntity> {
    /** 绑定及首次设密时锁定账号，避免并发覆盖已有凭证。 */
    @Select("SELECT * FROM sys_user WHERE id = #{id} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    UserEntity selectForAuthUpdate(@Param("id") long id);

    record UsernameState(String username, Integer changeYear, Integer changeCount) {}

    /** 仅取账号修改节点。写请求串行读取最新状态，不能复用之前的查询缓存。 */
    @Select("""
            <script>
            SELECT username,
                   CAST(extra_data -> 'usernameChange' ->> 'year' AS INTEGER) AS change_year,
                   CAST(extra_data -> 'usernameChange' ->> 'count' AS INTEGER) AS change_count
            FROM sys_user WHERE id = #{id} AND is_deleted = 0
            <if test="lock">FOR UPDATE</if>
            </script>
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    UsernameState usernameState(@Param("id") long id, @Param("lock") boolean lock);

    /** 同一条语句修改登录账号和计数，保留其他扩展属性。 */
    @Update("""
            UPDATE sys_user
            SET username = #{username},
                extra_data = jsonb_set(extra_data, '{usernameChange}',
                    jsonb_build_object('year', #{year}, 'count', #{count})),
                update_user = #{id}, update_time = LOCALTIMESTAMP
            WHERE id = #{id} AND is_deleted = 0
            """)
    int changeUsername(@Param("id") long id, @Param("username") String username,
                       @Param("year") int year, @Param("count") int count);
}
