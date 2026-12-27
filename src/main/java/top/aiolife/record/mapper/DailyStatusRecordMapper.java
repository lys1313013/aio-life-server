package top.aiolife.record.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import java.util.List;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import top.aiolife.record.pojo.entity.DailyStatusRecordEntity;

@Mapper
public interface DailyStatusRecordMapper extends BaseMapper<DailyStatusRecordEntity> {
    /** 用局部唯一索引原子判断空白日，防止预览之后另一端写入的内容被覆盖。 */
    @Insert("""
            <script>
            INSERT INTO daily_status_record
                (id, user_id, status_date, status_text, sticker_key, create_user, create_time, update_user, update_time)
            VALUES
            <foreach collection="rows" item="r" separator=",">
                (#{r.id}, #{r.userId}, #{r.statusDate}, #{r.statusText}, #{r.stickerKey},
                 #{r.createUser}, #{r.createTime}, #{r.updateUser}, #{r.updateTime})
            </foreach>
            ON CONFLICT (user_id, status_date) WHERE is_deleted = 0 DO NOTHING
            </script>
            """)
    int fillBlankDates(@Param("rows") List<DailyStatusRecordEntity> rows);
}
