package top.aiolife.capture.service;

import java.math.BigDecimal;
import java.net.URI;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ObjectNode;
import top.aiolife.capture.service.PurchaseSourceGuard.Asset;
import top.aiolife.capture.service.PurchaseSourceGuard.SourceUnit;
import top.aiolife.household.pojo.req.HouseholdItemReq;
import top.aiolife.household.service.HouseholdService;
import top.aiolife.household.service.HouseholdService.PurchaseSource;
import top.aiolife.record.enums.AttachmentBizType;
import top.aiolife.record.mapper.IDeviceMapper;
import top.aiolife.record.pojo.entity.DeviceEntity;
import top.aiolife.record.service.RecordImageService;
import top.aiolife.wardrobe.mapper.WardrobeItemMapper;
import top.aiolife.wardrobe.pojo.entity.WardrobeItemEntity;

import static top.aiolife.capture.service.CaptureValues.bad;
import static top.aiolife.capture.service.CaptureValues.choice;
import static top.aiolife.capture.service.CaptureValues.conflict;
import static top.aiolife.capture.service.CaptureValues.date;
import static top.aiolife.capture.service.CaptureValues.fields;
import static top.aiolife.capture.service.CaptureValues.id;
import static top.aiolife.capture.service.CaptureValues.integer;
import static top.aiolife.capture.service.CaptureValues.money;
import static top.aiolife.capture.service.CaptureValues.object;
import static top.aiolife.capture.service.CaptureValues.text;

/** 购物页面只是预填来源；确认后直接写入现有设备、衣橱和生活用品表，不保存订单或支出。 */
@Service
@RequiredArgsConstructor
public class PurchaseCaptureService {
    private final IDeviceMapper devices;
    private final RecordImageService images;
    private final WardrobeItemMapper wardrobe;
    private final CaptureSecurity access;
    private final CaptureRequests requests;
    private final ObjectMapper json;
    private final PurchaseSourceGuard sources;
    private final HouseholdService household;
    private static final Set<String> ASSET_KINDS = Set.of("device", "wardrobe", "household");
    private static final Pattern PRODUCT_URL =
            Pattern.compile("https://(?:item[.]taobao|detail[.]tmall)[.]com/item[.]htm[?]id=([0-9]{1,30})");
    private static final Set<String> ORDER_STATES =
            Set.of("paid", "completed", "unpaid", "refunded", "partial_refund", "presale", "unknown");

    public JsonNode preview(long user, ObjectNode request) {
        ObjectNode draft = normalize(request, false);
        var out = json.createObjectNode();
        out.set("draft", draft);
        var warnings = json.createArrayNode();
        if (PRODUCT_URL.matcher(draft.path("sourceUrl").asString()).matches()) {
            warnings.add("商品页无订单号，重复采集会新增物品");
            out.putArray("existingAssets");
            out.set("warnings", warnings);
            return out;
        }
        if (!draft.hasNonNull("paidAmount")) {
            warnings.add("未识别实付金额，请核对并填写本次物品价格");
        }
        if (!draft.hasNonNull("paidAt") && !draft.hasNonNull("orderedAt")) {
            warnings.add("未识别购买日期，保存后将留空，可在物品详情中补充");
        }
        if (!Set.of("paid", "completed").contains(draft.path("orderStatus").asString())) {
            warnings.add("页面支付状态不明确或涉及退款/预售，请人工确认是否创建物品及其购买价格");
        }
        if (draft.path("items").size() > 1) {
            BigDecimal total = BigDecimal.ZERO;
            boolean complete = true;
            for (var line : draft.path("items")) {
                BigDecimal amount = money(line, "paidAmount", false);
                if (amount == null) {
                    complete = false;
                } else {
                    total = total.add(amount);
                }
            }
            BigDecimal paid = money(draft, "paidAmount", false);
            if (!complete || paid == null || total.compareTo(paid) != 0) {
                warnings.add("请确认商品分摊金额，合计需等于页面实付（包含优惠、运费）");
            }
        }
        if (draft.path("orderNo").asString().isBlank()) {
            warnings.add("未识别订单ID，请补充后保存");
        }
        if (draft.path("items").findValuesAsString("sku").size()
                != draft.path("items").size()) {
            warnings.add("部分商品ID未识别，请补充后保存");
        }
        var existing = out.putArray("existingAssets");
        var matches = sources.find(user, draft, false);
        for (var line : draft.path("items")) {
            for (int unit = 1; unit <= line.path("quantity").asInt(); unit++) {
                var asset = findExistingAsset(
                        matches, line.path("sourceItemId").asString(), unit, text(line, "sku", false, 100));
                if (asset != null) {
                    existing.addObject()
                            .put("sourceItemId", line.path("sourceItemId").asString())
                            .put("unitIndex", unit)
                            .put("kind", asset.kind())
                            .put("id", asset.id());
                }
            }
        }
        out.set("warnings", warnings);
        return out;
    }

    @Transactional(rollbackFor = Exception.class)
    public JsonNode commit(long user, ObjectNode request) {
        fields(request, "idempotencyKey", "order", "amountConfirmed", "assets");
        ObjectNode order = normalize(object(request.path("order"), "order"), true);
        if (!request.path("amountConfirmed").isBoolean()
                || !request.path("amountConfirmed").booleanValue()) {
            throw bad("请明确确认物品购买价格");
        }
        JsonNode assetRequests = request.path("assets");
        if (!assetRequests.isArray() || assetRequests.isEmpty() || assetRequests.size() > 500) {
            throw bad("至少选择一件物品，单次最多500件");
        }
        for (JsonNode asset : assetRequests) {
            choice(asset, "kind", ASSET_KINDS);
        }
        var attempt = requests.begin(user, "purchase-direct", request);
        JsonNode replay = requests.replay(attempt);
        if (replay != null) {
            return replay;
        }
        var matches = sources.find(user, order, true);
        // 显式保留必须指向同一来源件，且删除后不得自动重建。
        Set<String> existingIds = new HashSet<>();
        for (var action : assetRequests) {
            String existingId = text(action, "existingId", false, 30);
            if (existingId != null && (!existingId.matches("[0-9]+") || !existingIds.add(existingId))) {
                throw bad("已保存物品ID无效或重复");
            }
        }
        int createdCount = 0;
        var result = json.createObjectNode();
        var created = result.putArray("assets");
        Set<String> units = new HashSet<>();
        for (JsonNode a : assetRequests) {
            fields(a, "sourceItemId", "unitIndex", "kind", "fields", "existingId");
            String source = text(a, "sourceItemId", true, 128);
            int unit = integer(a, "unitIndex", 1, 100);
            if (!units.add(source + ":" + unit)) {
                throw bad("同一商品件重复提交");
            }
            JsonNode line = null;
            for (JsonNode candidate : order.path("items")) {
                if (source.equals(candidate.path("sourceItemId").asString())) {
                    line = candidate;
                }
            }
            if (line == null || unit > line.path("quantity").intValue()) {
                throw bad("商品件不存在或数量越界");
            }
            String kind = choice(a, "kind", ASSET_KINDS);
            ObjectNode f = a.hasNonNull("fields") ? object(a.get("fields"), "fields") : json.createObjectNode();
            String productId = text(line, "sku", true, 100);
            if (!productId.matches("[0-9A-Za-z_-]+")) {
                throw bad("商品ID格式不正确");
            }
            String existingId = text(a, "existingId", false, 30);
            var existing = findExistingAsset(matches, source, unit, productId);
            if (existingId != null && (existing == null || !existing.id().equals(existingId))) {
                throw conflict("已保存物品已删除或来源变化，请重新采集后核实");
            }
            String id;
            if (existing != null) {
                kind = existing.kind();
                id = existing.id();
            } else {
                id = createAsset(user, kind, f, order, line, unit).toString();
                createdCount++;
            }
            created.addObject()
                    .put("sourceItemId", source)
                    .put("unitIndex", unit)
                    .put("kind", kind)
                    .put("id", id);
        }
        result.put("operation", createdCount == 0 ? "existing" : createdCount == created.size() ? "created" : "mixed");
        result.put("createdCount", createdCount);
        result.put("existingCount", created.size() - createdCount);
        return requests.finish(attempt, result);
    }

    private Asset findExistingAsset(
            Map<SourceUnit, List<Asset>> matches, String itemId, int unitIndex, String productId) {
        var candidates = matches.getOrDefault(new SourceUnit(itemId, unitIndex), List.of());
        if (candidates.size() > 1) {
            throw conflict("同一订单来源件对应多个物品，请核实设备、衣橱和生活用品记录");
        }
        if (candidates.isEmpty()) {
            return null;
        }
        var asset = candidates.get(0);
        if (productId != null && !productId.equals(asset.productId())) {
            throw conflict("商品明细标识对应的商品ID已变化，请重新采集后核实");
        }
        return asset;
    }

    private Long createAsset(long user, String kind, ObjectNode f, JsonNode order, JsonNode line, int unit) {
        AttachmentBizType cover = switch (kind) {
            case "device" -> {
                fields(f, "name", "fileId", "type", "status", "remark");
                yield AttachmentBizType.DEVICE;
            }
            case "wardrobe" -> {
                fields(f, "name", "fileId", "categoryId", "color", "brand", "size", "remark");
                yield AttachmentBizType.WARDROBE_ITEM;
            }
            case "household" -> {
                fields(
                        f,
                        "name",
                        "fileId",
                        "typeId",
                        "brand",
                        "color",
                        "location",
                        "status",
                        "remark",
                        "startDate",
                        "endDate",
                        "expiryDate",
                        "afterOpenMonths",
                        "replacementDays");
                yield AttachmentBizType.HOUSEHOLD_ITEM;
            }
            default -> throw bad("不支持的物品类型");
        };
        String name = f.hasNonNull("name") ? text(f, "name", true, 255) : text(line, "title", true, 255);
        String file = access.fileId(user, f, cover);
        LocalDateTime date = date(order, "paidAt", false);
        if (date == null) {
            date = date(order, "orderedAt", false);
        }
        LocalDate purchaseDate = date == null ? null : date.toLocalDate();
        String orderId = text(order, "orderNo", false, 100);
        BigDecimal amount = money(line, "paidAmount", orderId != null);
        BigDecimal price =
                amount == null ? null : unitPrice(amount, line.path("quantity").intValue(), unit);
        if ("device".equals(kind)) {
            String deviceType = text(f, "type", false, 255);
            if (deviceType != null && !deviceType.isBlank()) {
                access.dictionary(user, "device_type", id(f, "type", true));
            }
            if (f.hasNonNull("status")) {
                choice(f, "status", Set.of("1", "2", "3", "4"));
            }
            var d = new DeviceEntity();
            d.setUserId(user);
            d.setSourcePlatform(order.path("platform").asString());
            d.setSourceOrderId(orderId);
            d.setSourceProductId(line.path("sku").asString());
            d.setSourceItemId(orderId == null ? null : line.path("sourceItemId").asString());
            d.setSourceUnitIndex(orderId == null ? null : unit);
            d.setName(name);
            d.setSpec(text(line, "spec", false, 255));
            d.setType(text(f, "type", false, 255));
            d.setStatus(f.hasNonNull("status") ? text(f, "status", true, 255) : "1");
            d.setRemark(text(f, "remark", false, 255));
            d.setFileId(file);
            d.setPurchaseDate(purchaseDate);
            d.setPurchasePrice(price);
            d.setPurchasePlace(text(order, "shopName", false, 255));
            d.fillCreateCommonField(user);
            devices.insert(d);
            images.replace(user, AttachmentBizType.DEVICE, d.getId(), file);
            return d.getId();
        }
        if ("household".equals(kind)) {
            if (name.length() > 100) {
                throw bad("生活用品名称最多100字，请编辑名称");
            }
            var form = new HouseholdItemReq();
            form.setName(name);
            form.setFileId(file);
            form.setTypeId(id(f, "typeId", false));
            form.setBrand(text(f, "brand", false, 100));
            form.setColor(text(f, "color", false, 50));
            form.setSpec(text(line, "spec", false, 255));
            form.setPurchaseDate(purchaseDate);
            form.setPurchasePrice(price);
            form.setPurchasePlace(text(order, "shopName", false, 255));
            form.setLocation(text(f, "location", false, 100));
            form.setStatus(f.has("status") ? integer(f, "status", 0, 3) : 0);
            form.setStartDate(day(f, "startDate"));
            form.setEndDate(day(f, "endDate"));
            form.setExpiryDate(day(f, "expiryDate"));
            if (f.hasNonNull("afterOpenMonths")) {
                form.setAfterOpenMonths(integer(f, "afterOpenMonths", 1, 1200));
            }
            if (f.hasNonNull("replacementDays")) {
                form.setReplacementDays(integer(f, "replacementDays", 1, 36525));
            }
            form.setRemark(text(f, "remark", false, 500));
            var source = new PurchaseSource(
                    order.path("platform").asString(),
                    orderId,
                    line.path("sku").asString(),
                    orderId == null ? null : line.path("sourceItemId").asString(),
                    orderId == null ? null : unit);
            return household.createCaptured(user, form, source);
        }
        if (name.length() > 100) {
            throw bad("衣物名称最多100字，请编辑名称");
        }
        Long category = id(f, "categoryId", false);
        access.category(user, category);
        var w = new WardrobeItemEntity();
        w.setUserId(user);
        w.setSourcePlatform(order.path("platform").asString());
        w.setSourceOrderId(orderId);
        w.setSourceProductId(line.path("sku").asString());
        w.setSourceItemId(orderId == null ? null : line.path("sourceItemId").asString());
        w.setSourceUnitIndex(orderId == null ? null : unit);
        w.setName(name);
        w.setCategoryId(category);
        w.setColor(text(f, "color", false, 50));
        w.setBrand(text(f, "brand", false, 100));
        w.setSize(text(f, "size", false, 20));
        w.setRemark(text(f, "remark", false, 500));
        w.setFileId(file);
        w.setPurchaseDate(purchaseDate);
        w.setPurchasePrice(price);
        w.fillCreateCommonField(user);
        wardrobe.insert(w);
        images.replace(user, AttachmentBizType.WARDROBE_ITEM, w.getId(), file);
        return w.getId();
    }

    private LocalDate day(JsonNode fields, String key) {
        String value = text(fields, key, false, 10);
        if (value == null) {
            return null;
        }
        try {
            return LocalDate.parse(value);
        } catch (DateTimeParseException e) {
            throw bad(key + "日期格式不正确");
        }
    }

    public static BigDecimal unitPrice(BigDecimal line, int quantity, int unit) {
        long cents = line.movePointRight(2).longValueExact();
        return BigDecimal.valueOf(cents / quantity + (unit <= cents % quantity ? 1 : 0), 2);
    }

    public ObjectNode normalize(ObjectNode input, boolean strict) {
        fields(
                input,
                "platform",
                "orderNo",
                "sourceUrl",
                "shopName",
                "orderStatus",
                "paidAmount",
                "paidAt",
                "orderedAt",
                "freight",
                "discount",
                "items");
        String platform = choice(input, "platform", Set.of("jd", "taobao"));
        String source = text(input, "sourceUrl", true, 2048);
        var productUrl = PRODUCT_URL.matcher(source);
        boolean product = platform.equals("taobao") && productUrl.matches();
        String no = text(input, "orderNo", strict && !product, 100);
        if (product && no != null) {
            throw bad("商品页不能指定订单号");
        }
        if (no != null && !no.isEmpty() && !no.matches("[0-9A-Za-z_-]+")) {
            throw bad("订单号格式不正确");
        }
        ObjectNode out = json.createObjectNode();
        out.put("platform", platform);
        if (no != null && !no.isEmpty()) {
            out.put("orderNo", no);
        }
        try {
            URI uri = URI.create(source);
            String host = uri.getHost();
            boolean valid = "https".equalsIgnoreCase(uri.getScheme())
                    && uri.getUserInfo() == null
                    && uri.getPort() == -1
                    && host != null
                    && ("jd".equals(platform)
                            ? host.equals("jd.com") || host.endsWith(".jd.com")
                            : host.equals("taobao.com")
                                    || host.endsWith(".taobao.com")
                                    || host.equals("tmall.com")
                                    || host.endsWith(".tmall.com"));
            if (!valid) {
                throw bad("订单来源地址不属于所选平台");
            }
            out.put(
                    "sourceUrl",
                    product
                            ? source
                            : new URI(
                                            "https",
                                            null,
                                            host,
                                            -1,
                                            uri.getPath(),
                                            no == null || no.isEmpty()
                                                    ? null
                                                    : ("jd".equals(platform) ? "orderid=" : "biz_order_id=") + no,
                                            null)
                                    .toString());
        } catch (Exception e) {
            throw bad("订单来源地址无效");
        }
        String shop = text(input, "shopName", false, 255);
        if (shop != null) {
            out.put("shopName", shop);
        }
        out.put("orderStatus", choice(input, "orderStatus", ORDER_STATES));
        BigDecimal paid = money(input, "paidAmount", strict && !product);
        if (paid != null) {
            out.put("paidAmount", paid.toPlainString());
        }
        for (String k : List.of("freight", "discount")) {
            BigDecimal v = money(input, k, false);
            if (v != null) {
                out.put(k, v.toPlainString());
            }
        }
        for (String k : List.of("paidAt", "orderedAt")) {
            LocalDateTime v = date(input, k, false);
            if (v != null) {
                out.put(k, text(input, k, true, 19));
            }
        }
        JsonNode lines = input.path("items");
        if (!lines.isArray() || lines.isEmpty() || lines.size() > 100) {
            throw bad("订单须包含1至100条商品");
        }
        if (product && lines.size() != 1) {
            throw bad("商品详情页一次只能录入一件物品");
        }
        boolean multipleLines = lines.size() > 1;
        var result = json.createArrayNode();
        Set<String> ids = new HashSet<>();
        BigDecimal sum = BigDecimal.ZERO;
        for (JsonNode line : lines) {
            object(line, "item");
            fields(line, "sourceItemId", "title", "sku", "spec", "quantity", "paidAmount", "imageUrl");
            var item = json.createObjectNode();
            String id = text(line, "sourceItemId", true, 128);
            if (!ids.add(id)) {
                throw bad("商品行标识重复");
            }
            item.put("sourceItemId", id);
            item.put("title", text(line, "title", true, 255));
            item.put("quantity", integer(line, "quantity", 1, 100));
            for (String k : List.of("sku", "spec", "imageUrl")) {
                String v = text(line, k, false, "imageUrl".equals(k) ? 2048 : "sku".equals(k) ? 100 : 255);
                if (v != null) {
                    item.put(k, v);
                }
            }
            // 单行订单直接采用订单实付，数量只决定每件物品的价格。
            BigDecimal amount = multipleLines || product ? money(line, "paidAmount", strict && multipleLines) : paid;
            if (product) {
                if (!productUrl.group(1).equals(text(line, "sku", true, 30))
                        || item.path("quantity").intValue() != 1) {
                    throw bad("请核对商品页商品ID和数量");
                }
                if ((paid == null) != (amount == null) || (strict && paid != null && paid.compareTo(amount) != 0)) {
                    throw bad("商品实付金额不一致");
                }
            }
            if (amount != null) {
                if (multipleLines) {
                    sum = sum.add(amount);
                }
                item.put("paidAmount", amount.toPlainString());
            }
            result.add(item);
        }
        if (strict && multipleLines && sum.compareTo(paid) != 0) {
            throw bad("商品实付分摊合计必须等于订单实付");
        }
        out.set("items", result);
        return out;
    }
}
