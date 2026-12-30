package top.aiolife.system.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Select;
import top.aiolife.system.pojo.entity.StorageObjectEntity;

@Mapper
public interface StorageObjectMapper extends BaseMapper<StorageObjectEntity> {
    @Select("SELECT COUNT(*) FROM storage_object WHERE bucket=#{bucket} AND object_key=#{key}")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    long countStoredObject(String bucket, String key);

    @Select("SELECT * FROM storage_object WHERE id=#{id} AND is_deleted=0 FOR UPDATE")
    @Options(useCache = false, flushCache = Options.FlushCachePolicy.TRUE)
    StorageObjectEntity lockPresent(long id);
}
