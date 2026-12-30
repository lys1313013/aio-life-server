package top.aiolife.core.order;

import java.util.ArrayList;
import java.util.List;
import java.util.function.ToIntFunction;
import top.aiolife.core.pojo.req.ItemMoveReq;

/** 在用户完整列表中按目标 ID 插入。调用方在同一事务中按主键锁行，按列表顺序传入。 */
public final class ItemOrder {
    public record Row(long id, int isPinned, int sortOrder) {}

    public record Change(long id, int sortOrder, int isPinned) {}

    private ItemOrder() {}

    public static List<String> move(List<Row> rows, ItemMoveReq move, ToIntFunction<List<Change>> write) {
        if (move.id().equals(move.targetId())) {
            throw new IllegalArgumentException("请选择不同的目标记录");
        }
        var source = find(rows, move.id());
        var target = move.targetId() == null ? null : find(rows, move.targetId());
        if (target == null && move.isPinned() == null) {
            throw new IllegalArgumentException("请选择目标记录或固定分组");
        }
        int pinned = target == null ? move.isPinned() : target.isPinned();
        if (move.isPinned() != null && move.isPinned() != pinned) {
            throw new IllegalArgumentException("目标的固定状态已改变，请刷新列表后重试");
        }
        var ordered = new ArrayList<>(rows);
        ordered.remove(source);
        int index;
        if (target != null) {
            index = ordered.indexOf(target) + (move.after() ? 1 : 0);
        } else {
            // 当前筛选下看不到目标组的记录时，仍须在全量列表中找到组边界。
            int boundary = 0;
            while (boundary < ordered.size() && ordered.get(boundary).isPinned() == 1) {
                boundary++;
            }
            if (pinned == 1) {
                index = move.after() ? boundary : 0;
            } else {
                index = move.after() ? ordered.size() : boundary;
            }
        }
        ordered.add(index, new Row(source.id(), pinned, source.sortOrder()));

        // 首次拖动固定完整顺序。保留 0 给后续新增记录，之后仅批量更新受影响的行。
        var changes = new ArrayList<Change>();
        for (int i = 0; i < ordered.size(); i++) {
            var row = ordered.get(i);
            // 在分组交界处切换固定状态，绝对位置可能不变。
            if (row.sortOrder() != i + 1 || (i == index && source.isPinned() != pinned)) {
                changes.add(new Change(row.id(), i + 1, row.isPinned()));
            }
        }
        for (int start = 0; start < changes.size(); start += 500) {
            var batch = changes.subList(start, Math.min(start + 500, changes.size()));
            if (write.applyAsInt(batch) != batch.size()) {
                throw new IllegalStateException("排序保存失败，请重试");
            }
        }
        return ordered.stream().map(row -> Long.toString(row.id())).toList();
    }

    private static Row find(List<Row> rows, long id) {
        return rows.stream()
                .filter(row -> row.id() == id)
                .findFirst()
                .orElseThrow(() -> new IllegalArgumentException("记录不存在或无权操作，请刷新列表"));
    }
}
