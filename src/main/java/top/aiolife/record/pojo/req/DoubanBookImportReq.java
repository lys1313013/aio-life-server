package top.aiolife.record.pojo.req;

import lombok.Data;
import lombok.EqualsAndHashCode;
import java.util.List;

@Data
@EqualsAndHashCode(callSuper = true)
public class DoubanBookImportReq extends DoubanImportMetadataReq {
    private List<DoubanBookImportItemReq> records;
}
