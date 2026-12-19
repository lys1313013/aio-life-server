package top.aiolife.household.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import top.aiolife.household.pojo.entity.HouseholdItemEntity;

@Mapper
public interface HouseholdItemMapper extends BaseMapper<HouseholdItemEntity> {
    @Select("SELECT * FROM household_item WHERE id = #{id} AND user_id = #{user} AND is_deleted = 0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    HouseholdItemEntity lockOwned(long user, long id);
}
