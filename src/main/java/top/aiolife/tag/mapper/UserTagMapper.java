package top.aiolife.tag.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Result;
import org.apache.ibatis.annotations.Results;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import top.aiolife.core.mybatis.StringListJsonTypeHandler;
import top.aiolife.tag.pojo.entity.UserTagEntity;

public interface UserTagMapper extends BaseMapper<UserTagEntity> {
    /** 在行锁前串行化同一用户的目录写入，空目录也能保护首次新增和同名检查。 */
    @Select("SELECT 1 FROM pg_advisory_xact_lock(hashtextextended('user_tag:' || CAST(#{uid} AS text), 0))")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    int lockCatalog(@Param("uid") long userId);

    @Select("SELECT COALESCE(MAX(sort_order), -1) + 1 FROM user_tag WHERE user_id = #{uid} AND is_deleted = 0")
    int nextOrder(@Param("uid") long userId);

    /** 只在当前业务范围内读写。绑定和管理按同一主键顺序加锁。 */
    @Select("""
            <script>
            SELECT * FROM user_tag WHERE user_id = #{uid} AND is_deleted = 0
              AND (scope = 'GLOBAL' OR jsonb_exists(biz_types, CAST(#{biz} AS text)))
            <if test="ids != null">
              AND id IN <foreach collection="ids" item="id" open="(" separator="," close=")">#{id}</foreach>
            </if>
            <choose>
              <when test="lock">ORDER BY id FOR UPDATE</when>
              <otherwise>ORDER BY sort_order, id</otherwise>
            </choose>
            </script>
            """)
    @Results(@Result(column = "biz_types", property = "bizTypes", typeHandler = StringListJsonTypeHandler.class))
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    List<UserTagEntity> scoped(
            @Param("uid") long userId,
            @Param("biz") String biz,
            @Param("ids") List<Long> ids,
            @Param("lock") boolean lock);

    /** 基于加锁后的完整记录写入，可空列允许清空。 */
    @Update("""
            UPDATE user_tag SET name = #{name}, color = #{color}, icon = #{icon}, remark = #{remark},
              scope = #{scope}, biz_types = #{bizTypes,typeHandler=top.aiolife.core.mybatis.StringListJsonTypeHandler},
              is_enabled = #{isEnabled}, sort_order = #{sortOrder}, update_user = #{updateUser}, update_time = #{updateTime}
            WHERE user_id = #{userId} AND id = #{id} AND is_deleted = 0
            """)
    int saveLocked(UserTagEntity tag);

    @Update("""
            UPDATE user_tag SET is_deleted = 1, update_time = CURRENT_TIMESTAMP, update_user = #{uid}
            WHERE id = #{id} AND user_id = #{uid} AND is_deleted = 0
            """)
    int removeLocked(@Param("uid") long userId, @Param("id") long id);
}
