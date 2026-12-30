package top.aiolife.record.pojo.req;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class DoubanMovieImportReq extends DoubanImportMetadataReq {
    private List<DoubanMovieImportItemReq> records;
}
