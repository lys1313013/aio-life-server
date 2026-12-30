package top.aiolife.record.pojo.req;

import java.util.List;
import lombok.Data;
import lombok.EqualsAndHashCode;

@Data
@EqualsAndHashCode(callSuper = true)
public class DoubanBookImportReq extends DoubanImportMetadataReq {
    private List<DoubanBookImportItemReq> records;
}
