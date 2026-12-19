package top.aiolife.system.mapper;

import top.aiolife.system.pojo.entity.HomeCardPreferenceEntity;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

@Mapper
public interface HomeCardPreferenceMapper extends BaseMapper<HomeCardPreferenceEntity> {
    @Select("SELECT id FROM sys_user WHERE id = #{userId} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    Long lockUser(@Param("userId") long userId);

    @Select("""
            SELECT DISTINCT user_id FROM user_home_card_preference
            WHERE is_reminder_enabled = 1 AND is_enabled = 1 AND is_deleted = 0 AND user_id > #{cursor}
            ORDER BY user_id LIMIT 100
            """)
    List<Long> reminderRecipients(@Param("cursor") long cursor);

    /** Preferences use physical reset so the unique key remains reusable. */
    @Delete("DELETE FROM user_home_card_preference WHERE user_id = #{userId}")
    int reset(@Param("userId") long userId);
}
