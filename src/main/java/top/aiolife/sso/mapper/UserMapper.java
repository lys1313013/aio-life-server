package top.aiolife.sso.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.time.LocalDateTime;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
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

    /** 只更新验证过的登录密码，其他会话已改密时拒绝覆盖。 */
    @Update("""
            UPDATE sys_user SET password = #{replacement}, update_user = #{id}, update_time = #{now}
            WHERE id = #{id} AND is_deleted = 0 AND password = #{expected}
            """)
    int replacePassword(
            @Param("id") long id,
            @Param("expected") String expected,
            @Param("replacement") String replacement,
            @Param("now") LocalDateTime now);

    /** 首次设置时旧值可为 NULL，同一账号并发设置只能成功一次。 */
    @Update("""
            UPDATE sys_user SET secondary_password = #{replacement}, update_user = #{id}, update_time = #{now}
            WHERE id = #{id} AND is_deleted = 0 AND secondary_password IS NOT DISTINCT FROM #{expected}
            """)
    int replaceSecondaryPassword(
            @Param("id") long id,
            @Param("expected") String expected,
            @Param("replacement") String replacement,
            @Param("now") LocalDateTime now);

    /** 只锁定有效用户并取改名前的真实账号。 */
    @Select("SELECT username FROM sys_user WHERE id = #{id} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    String lockUsername(@Param("id") long id);

    record UsernameState(String username, int changeCount) {}

    /** 在同一快照内读取当前账号和年度自助修改次数。写入方先单独锁定用户行。 */
    @Select("""
            SELECT u.username, (
                SELECT COUNT(*) FROM username_change_log l
                WHERE l.user_id = u.id AND l.create_user = u.id AND l.change_year = #{year}
            ) AS change_count
            FROM sys_user u WHERE u.id = #{id} AND u.is_deleted = 0
            """)
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    UsernameState usernameState(@Param("id") long id, @Param("year") int year);

    @Update("""
            UPDATE sys_user
            SET username = #{username}, update_user = #{id}, update_time = #{now}
            WHERE id = #{id} AND is_deleted = 0
            """)
    int changeUsername(@Param("id") long id, @Param("username") String username, @Param("now") LocalDateTime now);
}
