package com.swak.test.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.swak.common.exception.ArgumentException;
import com.swak.excel.ExcelWriteHandler;
import com.swak.excel.IncludeFieldWriteHandler;
import com.swak.excel.metadata.BaseRow;
import com.swak.excel.builder.SwakExcelWriterBuilder;
import com.swak.excel.metadata.ExcelWriteData;
import com.swak.excel.metadata.ExcelWriteDynamicData;
import com.swak.excel.metadata.IncludeField;
import com.swak.excel.metadata.WriteExcelParams;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 导出侧的统一入口 {@link ExcelWriteHandler}：单 sheet、多 sheet、动态表头。
 */
class ExcelWriteHandlerTest {

    public static class PersonRow extends BaseRow {

        @ExcelProperty("姓名")
        private String name;

        @ExcelProperty("年龄")
        private Integer age;

        public PersonRow() {
        }

        public PersonRow(String name, Integer age) {
            this.name = name;
            this.age = age;
        }

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }

        public Integer getAge() {
            return age;
        }

        public void setAge(Integer age) {
            this.age = age;
        }
    }

    public static class DynamicHeadRow extends BaseRow {

        @ExcelProperty("${title}")
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    private static List<PersonRow> rows() {
        return Arrays.asList(new PersonRow("alice", 18), new PersonRow("bob", 22));
    }

    @Test
    @DisplayName("单 sheet 导出走 query 回调，sheet 名取参数默认值")
    void writeSingleSheet() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        WriteExcelParams params = new WriteExcelParams().setSheetName("默认页").setUseI18n(false);

        ExcelWriteHandler.write(out, PersonRow.class)
                .writeExcelParams(params)
                .doWrite(() -> ExcelWriteData.newWriteData(rows(), PersonRow.class));

        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            assertThat(workbook.getSheetName(0)).isEqualTo("默认页");
            assertThat(workbook.getSheetAt(0).getLastRowNum()).isEqualTo(2);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("多 sheet 导出：按 includeColumnFieldNames 只保留指定列")
    void writeMultiSheetWithIncludeColumns() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        WriteExcelParams params = new WriteExcelParams().setUseI18n(false);

        ExcelWriteData<PersonRow> onlyName = ExcelWriteData.newWriteData(rows(), PersonRow.class, "只有姓名",
                Collections.singletonList("name"));
        ExcelWriteData<PersonRow> both = ExcelWriteData.newWriteData(rows(), PersonRow.class, "全量");

        List<ExcelWriteData<?>> sheets = new ArrayList<>();
        sheets.add(onlyName);
        sheets.add(both);

        ExcelWriteHandler.write(out).writeExcelParams(params).doWrite(sheets);

        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            assertThat(workbook.getNumberOfSheets()).isEqualTo(2);
            Row head = workbook.getSheetAt(0).getRow(0);
            assertThat(head.getPhysicalNumberOfCells()).isEqualTo(1);
            assertThat(head.getCell(0).getStringCellValue()).isEqualTo("姓名");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("单 sheet 导出也支持 includeColumnFieldNames")
    void writeSingleSheetIncludeColumns() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        WriteExcelParams params = new WriteExcelParams().setUseI18n(false);
        ExcelWriteData<PersonRow> data = ExcelWriteData.newWriteData(rows(), PersonRow.class, "只有年龄",
                Collections.singletonList("age"));

        ExcelWriteHandler.write(out, PersonRow.class).writeExcelParams(params).doWrite(data);

        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            Row head = workbook.getSheetAt(0).getRow(0);
            assertThat(head.getPhysicalNumberOfCells()).isEqualTo(1);
            assertThat(head.getCell(0).getStringCellValue()).isEqualTo("年龄");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("动态表头：占位符按传入值替换")
    void dynamicTitleHeader() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        WriteExcelParams params = new WriteExcelParams().setSheetName("动态").setUseI18n(false);
        Map<String, String> header = new HashMap<>();
        header.put("title", "替代标题");

        ExcelWriteHandler.write(out, DynamicHeadRow.class)
                .writeExcelParams(params)
                .dynamicTitleHeader(header)
                .doWrite(() -> ExcelWriteData.newWriteData(
                        Collections.singletonList(new DynamicHeadRow()), DynamicHeadRow.class));

        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = workbook.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("替代标题");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("IncludeFieldWriteHandler 按 index 重排列顺序，空配置不干预")
    void includeFieldWriteHandler() {
        ByteArrayOutputStream reordered = new ByteArrayOutputStream();
        SwakExcelWriterBuilder.write(reordered, PersonRow.class)
                .registerWriteHandler(new IncludeFieldWriteHandler(Arrays.asList(
                        new IncludeField().setFieldName("age").setIndex(0),
                        new IncludeField().setFieldName("name").setIndex(1))))
                .sheet("s")
                .doWrite(rows());

        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(reordered.toByteArray()))) {
            Row head = workbook.getSheetAt(0).getRow(0);
            assertThat(head.getCell(0).getStringCellValue()).isEqualTo("年龄");
            assertThat(head.getCell(1).getStringCellValue()).isEqualTo("姓名");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }

        ByteArrayOutputStream untouched = new ByteArrayOutputStream();
        SwakExcelWriterBuilder.write(untouched, PersonRow.class)
                .registerWriteHandler(new IncludeFieldWriteHandler(Collections.emptyList()))
                .sheet("s")
                .doWrite(rows());

        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(untouched.toByteArray()))) {
            Row head = workbook.getSheetAt(0).getRow(0);
            assertThat(head.getCell(0).getStringCellValue()).isEqualTo("姓名");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("未设置导出参数就配动态表头会被断言拦下")
    void dynamicTitleHeaderRequiresParams() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        ExcelWriteHandler handler = ExcelWriteHandler.write(out, PersonRow.class);

        assertThatThrownBy(() -> handler.dynamicTitleHeader(Collections.singletonMap("title", "x")))
                .isInstanceOf(ArgumentException.class)
                .hasMessageContaining("writeExcelParams");
    }

    @Test
    @DisplayName("动态列导出：表头与数据都由调用方给")
    void dynamicWrite() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        WriteExcelParams params = new WriteExcelParams().setSheetName("动态列").setUseI18n(false);

        ExcelWriteDynamicData dynamicData = new ExcelWriteDynamicData();
        dynamicData.setSheetName("动态列");
        dynamicData.head("列一", "列二");
        List<List<Object>> data = new ArrayList<>();
        data.add(Arrays.asList("a", 1));
        data.add(Arrays.asList("b", 2));
        dynamicData.setData(data);

        ExcelWriteHandler.write(out).writeExcelParams(params).doDynamicWrite(() -> dynamicData);

        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            Sheet sheet = workbook.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("列一");
            assertThat(sheet.getRow(1).getCell(0).getStringCellValue()).isEqualTo("a");
            assertThat(sheet.getRow(2).getCell(1).getNumericCellValue()).isEqualTo(2d);
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    @Test
    @DisplayName("多 sheet 动态导出：query 返回 null 时按空列表处理")
    void dynamicWriteMultiSheetWithNullQuery() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        WriteExcelParams params = new WriteExcelParams().setUseI18n(false);

        ExcelWriteHandler handler = ExcelWriteHandler.write(out).writeExcelParams(params);
        handler.doDynamicWrite((com.swak.excel.MultiQueryDataHandler<ExcelWriteDynamicData>) () -> null);
        handler.doWrite((com.swak.excel.MultiQueryDataHandler<ExcelWriteData<?>>) () -> null);

        assertThat(out.size()).isPositive();
    }
}
