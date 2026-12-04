package com.swak.test.excel;

import com.alibaba.excel.EasyExcel;
import com.alibaba.excel.ExcelWriter;
import com.alibaba.excel.annotation.ExcelProperty;
import com.swak.common.exception.ExcelException;
import com.swak.common.validation.ValidationResult;
import com.swak.excel.ExcelReadHandler;
import com.swak.excel.builder.SwakExcelReadBuilder;
import com.swak.excel.builder.SwakExcelWriterBuilder;
import com.swak.excel.metadata.BaseRow;
import com.swak.excel.metadata.ExcelSheetData;
import com.swak.excel.metadata.ExcelWriteData;
import com.swak.excel.metadata.ReadExcelParams;
import com.swak.excel.metadata.WriteExcelParams;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockMultipartFile;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Excel 读写：写出去的文件再读回来，串起 builder、监听器与校验器。
 */
class ExcelReadWriteTest {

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

    @Test
    @DisplayName("写出的文件能按表头模型读回，行号与 sheet 名一并回填")
    void writeThenRead() {
        byte[] bytes = writeOneSheet("sheet1", rows());

        List<PersonRow> read = SwakExcelReadBuilder.read(new ByteArrayInputStream(bytes), PersonRow.class)
                .defaultReadHandler()
                .doRead();

        assertThat(read).hasSize(2);
        assertThat(read.get(0).getName()).isEqualTo("alice");
        assertThat(read.get(0).getAge()).isEqualTo(18);
        assertThat(read.get(0).getSheetName()).isEqualTo("sheet1");
        assertThat(read.get(0).getRowIndex()).isEqualTo(1);
        assertThat(read.get(0).getRowHead()).containsKey(0);
    }

    @Test
    @DisplayName("doRead 支持自带转换函数")
    void readWithFunction() {
        byte[] bytes = writeOneSheet("sheet1", rows());

        Integer total = SwakExcelReadBuilder.read(new ByteArrayInputStream(bytes), PersonRow.class)
                .defaultReadHandler()
                .doRead((List<PersonRow> data) -> data.stream().mapToInt(PersonRow::getAge).sum());

        assertThat(total).isEqualTo(40);
    }

    @Test
    @DisplayName("行级校验失败时报出 sheet、行号、列号")
    void rowValidatorFails() {
        byte[] bytes = writeOneSheet("sheet1", rows());

        SwakExcelReadBuilder builder = SwakExcelReadBuilder.read(new ByteArrayInputStream(bytes), PersonRow.class)
                .defaultReadHandler()
                .addDataValidator(data -> {
                    ValidationResult result = new ValidationResult(false);
                    result.setRowIndex(data.getRowIndex());
                    result.addErrorMessage(ValidationResult.ErrorMessage.neErrMessage("name", "不能为空"));
                    return result;
                });

        assertThatThrownBy(builder::doRead)
                .isInstanceOf(ExcelException.class)
                .hasMessageContaining("sheet1")
                .hasMessageContaining("第2行");
    }

    @Test
    @DisplayName("addFirstValidator 插到队首，先于已注册的校验器执行")
    void firstValidatorRunsFirst() {
        byte[] bytes = writeOneSheet("sheet1", rows());
        List<String> order = new ArrayList<>();

        SwakExcelReadBuilder.read(new ByteArrayInputStream(bytes), PersonRow.class)
                .defaultReadHandler()
                .addDataValidator(data -> {
                    order.add("second");
                    return new ValidationResult(true);
                })
                .addFirstValidator(data -> {
                    order.add("first");
                    return new ValidationResult(true);
                })
                .doRead();

        assertThat(order).containsExactly("first", "second", "first", "second");
    }

    @Test
    @DisplayName("整体业务校验失败时抛 ExcelException")
    void bizValidatorFails() {
        byte[] bytes = writeOneSheet("sheet1", rows());

        SwakExcelReadBuilder builder = SwakExcelReadBuilder.read(new ByteArrayInputStream(bytes), PersonRow.class)
                .defaultReadHandler()
                .addBizValidator(dataList -> {
                    ValidationResult result = new ValidationResult(false);
                    result.setRowIndex(0);
                    result.addErrorMessage(ValidationResult.ErrorMessage.neErrMessage("age", "年龄合计超限"));
                    return result;
                });

        assertThatThrownBy(builder::doRead)
                .isInstanceOf(ExcelException.class)
                .hasMessageContaining("年龄合计超限");
    }

    @Test
    @DisplayName("多 sheet 一次读完，按表头模型归类")
    void readAllSheets() {
        byte[] bytes = writeTwoSheets();

        ExcelSheetData sheetData = SwakExcelReadBuilder.read(new ByteArrayInputStream(bytes))
                .multiHead(PersonRow.class, PersonRow.class)
                .doReadAllSheet(ReadExcelParams.newReadParams());

        List<PersonRow> first = sheetData.getSheetRows(PersonRow.class);
        assertThat(first).isNotEmpty();
        // 未登记的模型返回空列表
        assertThat(sheetData.getSheetRows(String.class)).isEmpty();
    }

    @Test
    @DisplayName("文件名决定 ExcelType，非法后缀直接拒绝")
    void multipartFileRead() {
        byte[] bytes = writeOneSheet("sheet1", rows());

        MockMultipartFile xlsx = new MockMultipartFile("file", "demo.xlsx",
                "application/vnd.ms-excel", bytes);
        assertThat(SwakExcelReadBuilder.read(xlsx, PersonRow.class).defaultReadHandler().doRead()).hasSize(2);

        MockMultipartFile csv = new MockMultipartFile("file", "demo.csv", "text/csv",
                "姓名,年龄\nalice,18\n".getBytes(StandardCharsets.UTF_8));
        assertThat(SwakExcelReadBuilder.read(csv, PersonRow.class).defaultReadHandler().doRead()).hasSize(1);

        MockMultipartFile invalid = new MockMultipartFile("file", "demo.txt", "text/plain",
                "hello".getBytes(StandardCharsets.UTF_8));
        assertThatThrownBy(() -> SwakExcelReadBuilder.read(invalid))
                .isInstanceOf(ExcelException.class)
                .hasMessageContaining("xlsx");
    }

    @Test
    @DisplayName("写构建器默认处理器：自动列宽 + 下拉校验 + 转换器都装上")
    void writeWithDefaultHandlers() {
        WriteExcelParams params = new WriteExcelParams().setSheetName("report").setUseI18n(false);
        ExcelWriteData<PersonRow> writeData = ExcelWriteData.newWriteData(rows(), PersonRow.class, "report");
        writeData.addValidSelect("姓名", Arrays.asList("alice", "bob"));

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SwakExcelWriterBuilder.write(out, PersonRow.class)
                .defaultWriteHandler(params, writeData)
                .sheet("report")
                .doWrite(rows());

        List<PersonRow> read = SwakExcelReadBuilder.read(new ByteArrayInputStream(out.toByteArray()), PersonRow.class)
                .defaultReadHandler()
                .doRead();
        assertThat(read).extracting(PersonRow::getName).containsExactly("alice", "bob");
    }

    @Test
    @DisplayName("ExcelReadHandler 默认带 Bean 校验，支持自定义结果转换")
    void readHandlerWithValidation() {
        byte[] bytes = writeOneSheet("sheet1", rows());

        List<PersonRow> read = ExcelReadHandler.<PersonRow>read(new ByteArrayInputStream(bytes), PersonRow.class)
                .doRead();
        assertThat(read).hasSize(2);

        Integer total = ExcelReadHandler.<PersonRow>read(new ByteArrayInputStream(bytes), PersonRow.class)
                .doRead((List<PersonRow> data) -> data.stream().mapToInt(PersonRow::getAge).sum());
        assertThat(total).isEqualTo(40);
    }

    @Test
    @DisplayName("ExcelReadHandler 支持一次读多个 sheet")
    void readHandlerMultiSheet() {
        byte[] bytes = writeTwoSheets();

        ExcelSheetData sheetData = ExcelReadHandler.<PersonRow>read(new ByteArrayInputStream(bytes))
                .multiHead(PersonRow.class, PersonRow.class)
                .doReadAll();
        assertThat(sheetData.getSheetRows(PersonRow.class)).isNotEmpty();

        Integer sheetCount = ExcelReadHandler.<PersonRow>read(new ByteArrayInputStream(bytes))
                .multiHead(PersonRow.class, PersonRow.class)
                .doReadAll(data -> data.getSheetRows(PersonRow.class).size());
        assertThat(sheetCount).isEqualTo(2);
    }

    @Test
    @DisplayName("ExcelReadHandler 也能直接从上传文件读")
    void readHandlerFromMultipart() {
        MockMultipartFile file = new MockMultipartFile("file", "demo.xlsx", "application/octet-stream",
                writeOneSheet("sheet1", rows()));

        assertThat(ExcelReadHandler.<PersonRow>read(file, PersonRow.class).doRead()).hasSize(2);
        assertThat(ExcelReadHandler.<PersonRow>read(file).head(PersonRow.class).doRead()).hasSize(2);
    }

    @Test
    @DisplayName("下拉选项超过 200 项时另建隐藏数据页")
    void largeDropDownUsesExtraSheet() {
        WriteExcelParams params = new WriteExcelParams().setSheetName("report").setUseI18n(false);
        ExcelWriteData<PersonRow> writeData = ExcelWriteData.newWriteData(rows(), PersonRow.class, "report");
        List<String> manyOptions = IntStream.rangeClosed(1, 250).mapToObj(i -> "opt" + i)
                .collect(Collectors.toList());
        writeData.addValidSelect("name", manyOptions);

        ByteArrayOutputStream out = new ByteArrayOutputStream();
        SwakExcelWriterBuilder.write(out, PersonRow.class)
                .defaultWriteHandler(params, writeData)
                .sheet("report")
                .doWrite(rows());

        try (Workbook workbook = new XSSFWorkbook(new ByteArrayInputStream(out.toByteArray()))) {
            assertThat(workbook.getNumberOfSheets()).isGreaterThanOrEqualTo(2);
            assertThat(workbook.getSheetAt(0).getSheetName()).isEqualTo("report");
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    private static List<PersonRow> rows() {
        return Arrays.asList(new PersonRow("alice", 18), new PersonRow("bob", 22));
    }

    private static byte[] writeOneSheet(String sheetName, List<PersonRow> data) {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        EasyExcel.write(out, PersonRow.class).sheet(sheetName).doWrite(data);
        return out.toByteArray();
    }

    private static byte[] writeTwoSheets() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (ExcelWriter writer = EasyExcel.write(out).head(PersonRow.class).build()) {
            writer.write(rows(), EasyExcel.writerSheet(0, "s1").head(PersonRow.class).build());
            writer.write(rows(), EasyExcel.writerSheet(1, "s2").head(PersonRow.class).build());
        }
        return out.toByteArray();
    }
}
