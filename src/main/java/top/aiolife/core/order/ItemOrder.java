package top.aiolife.core.order;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import top.aiolife.core.pojo.req.ItemMoveReq;

/** 在用户完整列表中按目标 ID 插入。调用方在同一事务中按主键锁行，按列表顺序传入。 */
public final class ItemOrder {
    public record Row(long id, int isPinned, int sortOrder) {}
    public record Change(long id, int sortOrder) {}

    private ItemOrder() {}

    public static List<String> move(List<Row> rows, ItemMoveReq move, ToIntFunction<List<Change>> write) {
        if (move.id().equals(move.targetId())) throw new IllegalArgumentException("请选择不同的目标记录");
        var source = find(rows, move.id());
        var target = find(rows, move.targetId());
        if (source.isPinned() != target.isPinned()) {
            throw new IllegalArgumentException("已固定和未固定的记录只能在各自组内排序");
        }
        var ordered = new ArrayList<>(rows);
        ordered.remove(source);
        ordered.add(ordered.indexOf(target) + (move.after() ? 1 : 0), source);

        // 首次拖动固定完整顺序。保留 0 给后续新增记录，之后仅批量更新受影响的行。
        var changes = new ArrayList<Change>();
        for (int i = 0; i < ordered.size(); i++) {
            var row = ordered.get(i);
            if (row.sortOrder() != i + 1) changes.add(new Change(row.id(), i + 1));
        }
        for (int start = 0; start < changes.size(); start += 500) {
            var batch = changes.subList(start, Math.min(start + 500, changes.size()));
            if (write.applyAsInt(batch) != batch.size()) throw new IllegalStateException("排序保存失败，请重试");
        }
        return ordered.stream().map(row -> Long.toString(row.id())).toList();
    }

    private static Row find(List<Row> rows, long id) {
        return rows.stream().filter(row -> row.id() == id).findFirst()
                .orElseThrow(() -> new IllegalArgumentException("记录不存在或无权操作，请刷新列表"));
    }
}
