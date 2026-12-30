package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import top.aiolife.record.pojo.entity.DailyStatusOptionEntity;

@Mapper
public interface DailyStatusOptionMapper extends BaseMapper<DailyStatusOptionEntity> {
    /** 同一文字最后保存的贴纸可以为空。并发更新时按实际写入时间排序。 */
    @Insert("""
            INSERT INTO daily_status_option
                (id, user_id, status_text, sticker_key, last_used_time, create_user, create_time, update_user, update_time)
            VALUES (#{id}, #{userId}, #{text}, #{sticker}, clock_timestamp(), #{userId}, clock_timestamp(),
                    #{userId}, clock_timestamp())
            ON CONFLICT (user_id, status_text) WHERE is_deleted = 0 DO UPDATE
                SET sticker_key = EXCLUDED.sticker_key, last_used_time = clock_timestamp(),
                    update_user = EXCLUDED.update_user, update_time = clock_timestamp()
            """)
    int remember(
            @Param("id") long id,
            @Param("userId") long userId,
            @Param("text") String text,
            @Param("sticker") String sticker);
}
