package top.aiolife.tag.service;

/** 每个接入标签的业务登记编码及本人有效引用查询。 */
public interface TagUsage {
    String business();

    boolean inUse(long userId, long tagId);
}
