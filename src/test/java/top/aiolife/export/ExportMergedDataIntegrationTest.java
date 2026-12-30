package top.aiolife.export;

import java.nio.file.Path;
import java.util.List;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import top.aiolife.config.JsonConfig;
import top.aiolife.export.config.ExportProperties;
import top.aiolife.export.dataset.ExportDatasetRegistry;
import top.aiolife.export.mapper.ExportDatasetMapper;
import top.aiolife.export.pojo.entity.ExportJobEntity;
import top.aiolife.export.service.ExportJobService;
import top.aiolife.export.service.ExportScope;
import top.aiolife.export.service.ExportSnapshotService;
import top.aiolife.export.storage.ExportWorkspace;
import top.aiolife.export.writer.ExcelExportWriter;
import top.aiolife.export.writer.ExportPoiTemporaryFiles;
import top.aiolife.support.AttachmentDatabaseFixture;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.mockito.Mockito.mock;

class ExportMergedDataIntegrationTest extends AttachmentDatabaseFixture {
    @Test
    void testExport_合并关联列不重复主记录且只读取本人有效数据(@TempDir Path directory) {
        transaction.executeWithoutResult(status -> {
            status.setRollbackOnly();
            assertDoesNotThrow(() -> verifyWorkbook(directory));
        });
    }

    private void verifyWorkbook(Path directory) throws Exception {
        if (!session.getConfiguration().hasMapper(ExportDatasetMapper.class)) {
            session.getConfiguration().addMapper(ExportDatasetMapper.class);
        }
        jdbc.execute("""
                TRUNCATE time_tracker_category, time_record, honor_category, honor_record, wardrobe_category,
                         wardrobe_item, wardrobe_outfit, wardrobe_outfit_item, bank_card, bank_card_tag_rel, user_dict_data, device, device_expense,
                         income, expense, exercise_record;
                INSERT INTO time_tracker_category(id,user_id,name) VALUES (1,42,'学习'), (2,43,'他人分类');
                INSERT INTO time_record(id,user_id,category_id,date,start_minute,end_minute,duration_minutes)
                    VALUES (1,42,1,current_date,0,9,10), (2,42,2,current_date,10,19,10);
                INSERT INTO honor_category(id,user_id,name) VALUES (1,NULL,'比赛');
                INSERT INTO honor_record(id,user_id,title,honor_date,category_id,custom_category)
                    VALUES (1,42,'奖牌',current_date,1,NULL), (2,42,'证书',current_date,NULL,'自定义');
                INSERT INTO wardrobe_category(id,user_id,name) VALUES (1,42,'外套');
                INSERT INTO wardrobe_item(id,user_id,name,category_id) VALUES (1,42,'风衣',1);
                INSERT INTO wardrobe_item(id,user_id,name) VALUES (2,43,'他人衣物'), (3,42,'未选衣物');
                INSERT INTO wardrobe_outfit(id,user_id,name) VALUES (1,42,'秋日'), (2,43,'他人的搭配');
                INSERT INTO wardrobe_outfit_item(id,user_id,outfit_id,item_id,sort_order,flat_layout,wear_layout,is_deleted)
                    SELECT w.id,42,1,w.id,0,p.layout,p.layout,CASE WHEN w.id=3 THEN 1 ELSE 0 END
                    FROM wardrobe_item w CROSS JOIN (
                      SELECT '{"x":50,"y":50,"w":40,"h":40,"r":0,"z":1,"manual":false}'::jsonb AS layout
                    ) p;
                INSERT INTO bank_card(id,user_id,custom_bank_name,card_type,create_user,update_user)
                    VALUES (1,42,'测试银行','debit',42,42);
                INSERT INTO user_dict_data(id,user_id,dict_type,dict_label,dict_value,sort_order,is_deleted)
                    VALUES (1,42,'bank_card_tag','备用','a',2,0), (2,42,'bank_card_tag','常用','b',1,0),
                           (3,43,'bank_card_tag','他人','c',3,0), (4,42,'bank_card_tag','删除','d',4,1),
                           (5,42,'other','非标签','e',5,0);
                INSERT INTO bank_card_tag_rel(id,user_id,bank_card_id,tag_id,create_user,update_user)
                    SELECT id,42,1,id,42,42 FROM user_dict_data;
                INSERT INTO user_dict_data(id,user_id,template_id,dict_type,dict_label,is_readonly,is_enabled,is_deleted)
                    VALUES (10,NULL,NULL,'income_type','工资',0,1,0),
                           (11,42,10,'income_type','薪资',0,0,0),
                           (12,43,10,'income_type','他人的覆盖',0,1,0),
                           (13,42,NULL,'exp_type','午餐',0,1,0),
                           (14,NULL,NULL,'pay_type','现金',1,1,0),
                           (15,42,14,'pay_type','不可覆盖',0,1,0),
                           (16,43,NULL,'exp_type','他人的分类',0,1,0),
                           (17,42,NULL,'exercise_type','跑步',0,0,0),
                           (18,42,NULL,'exercise_type','已删除',0,1,1),
                           (9007199254740993,NULL,NULL,'device_type','数码',0,1,0);
                INSERT INTO device(id,user_id,name,status,type)
                    VALUES (1,42,'手机','1','9007199254740993'), (2,42,'电脑','1',NULL);
                INSERT INTO income(id,user_id,gross_amount,income_type_id,income_date)
                    VALUES (1,42,100,10,current_date);
                INSERT INTO exercise_record(id,user_id,exercise_type_id,exercise_date)
                    VALUES (1,42,17,current_date), (2,42,18,current_date);
                INSERT INTO expense(id,user_id,bookkeeping_amount,expense_type_id,pay_type_id,expense_date,expense_time,is_deleted)
                    VALUES (9007199254740993,42,1,13,14,'2026-12-31','12:34:56',0), (2,42,1,13,14,'2026-12-01',NULL,0),
                           (3,43,1,16,14,current_date,NULL,0), (4,42,1,13,14,current_date,NULL,1), (5,42,1,16,13,'2026-12-02','00:00:00',0);
                INSERT INTO user_tag(id,user_id,name,scope,biz_types,is_enabled,create_user,update_user)
                    VALUES (720,42,'出差','GLOBAL','[]',0,42,42), (721,43,'其他用户','GLOBAL','[]',1,43,43);
                UPDATE expense SET tag_ids='["720","721"]' WHERE id=2;
                INSERT INTO device_expense(id,user_id,device_id,expense_id,is_deleted)
                    SELECT id,42,1,id,CASE WHEN id=5 THEN 1 ELSE 0 END FROM expense;
                """);
        var json = JsonConfig.apiMapper();
        var registry = new ExportDatasetRegistry(json, mapper(ExportDatasetMapper.class), List.of());
        var scope = new ExportScope(registry, json);
        var properties = new ExportProperties();
        properties.setTemporaryDirectory(directory.toString());
        properties.setBatchSize(1);
        var job = new ExportJobEntity();
        job.setId(123L);
        job.setUserId(42L);
        job.setScopeJson(scope.encode(registry.resolve(List.of(
                "time_record",
                "honor_record",
                "wardrobe_item",
                "wardrobe_outfit",
                "bank_card",
                "device",
                "income",
                "expense",
                "exercise_record"))));
        var snapshots = new ExportSnapshotService(scope, mock(ExportJobService.class), properties, json);
        var writer = new ExcelExportWriter(json, properties, scope, new ExportPoiTemporaryFiles());
        try (var workspace = new ExportWorkspace(properties)) {
            var data = snapshots.capture(job, workspace);
            assertEquals(9, data.size());
            var artifact = writer.write(job, data, workspace, () -> {});
            assertEquals(16, artifact.rows());
            try (var book = new XSSFWorkbook(artifact.path().toFile())) {
                assertNull(book.getSheet("个人字典值_1"));
                assertEquals("薪资", cell(book.getSheet("收入_1"), 1, "income_type_name"));
                assertEquals("出差", cell(book.getSheet("支出_1"), 1, "tag_names"));
                assertEquals("2026-12-01", cell(book.getSheet("支出_1"), 1, "expense_date"));
                assertEquals("", cell(book.getSheet("支出_1"), 1, "expense_time"));
                assertEquals("00:00:00", cell(book.getSheet("支出_1"), 2, "expense_time"));
                assertEquals("12:34:56", cell(book.getSheet("支出_1"), 3, "expense_time"));
                assertEquals("午餐", cell(book.getSheet("支出_1"), 1, "expense_type_name"));
                assertEquals("现金", cell(book.getSheet("支出_1"), 1, "pay_type_name"));
                assertEquals("", cell(book.getSheet("支出_1"), 2, "expense_type_name"));
                assertEquals("", cell(book.getSheet("支出_1"), 2, "pay_type_name"));
                assertEquals("跑步", cell(book.getSheet("运动_1"), 1, "exercise_type_name"));
                assertEquals("", cell(book.getSheet("运动_1"), 2, "exercise_type_name"));
                assertEquals("数码", cell(book.getSheet("设备_1"), 1, "device_type_name"));
                assertEquals("学习", cell(book.getSheet("时迹_1"), 1, "category_name"));
                assertEquals("", cell(book.getSheet("时迹_1"), 2, "category_name"));
                assertEquals("比赛", cell(book.getSheet("荣誉_1"), 1, "category_name"));
                assertEquals("自定义", cell(book.getSheet("荣誉_1"), 2, "category_name"));
                assertEquals("外套", cell(book.getSheet("衣物_1"), 1, "category_name"));
                var outfitItems = json.readTree(cell(book.getSheet("衣橱搭配_1"), 1, "items"));
                assertEquals(1, outfitItems.size());
                assertEquals("风衣", outfitItems.get(0).get("name").asString());
                assertEquals("1", outfitItems.get(0).get("itemId").asString());
                assertEquals(40, outfitItems.get(0).get("wearLayout").get("w").asInt());
                assertEquals("常用、备用", cell(book.getSheet("银行卡_1"), 1, "tag_names"));
                assertEquals("2、9007199254740993", cell(book.getSheet("设备_1"), 1, "expense_ids"));
                assertEquals("", cell(book.getSheet("设备_1"), 2, "expense_ids"));
            }
        }
    }

    private String cell(Sheet sheet, int row, String key) {
        for (var header : sheet.getRow(0)) {
            if (header.getStringCellValue().endsWith("[" + key + "]")) {
                return sheet.getRow(row).getCell(header.getColumnIndex()).getStringCellValue();
            }
        }
        throw new AssertionError("缺少导出列 " + key);
    }
}
