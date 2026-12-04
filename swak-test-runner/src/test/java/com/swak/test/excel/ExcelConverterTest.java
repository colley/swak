package com.swak.test.excel;

import com.alibaba.excel.metadata.data.ReadCellData;
import com.alibaba.excel.metadata.data.WriteCellData;
import com.swak.common.enums.Married;
import com.swak.excel.converter.BooleanStrConverter;
import com.swak.excel.converter.LocalDataTimeConverter;
import com.swak.excel.converter.MarriedConverter;
import com.swak.excel.enums.ExcelErrCode;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.text.SimpleDateFormat;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Excel 单元格转换器：读写两条路径都要走通，尤其是 null 值。
 */
class ExcelConverterTest {

    @Test
    @DisplayName("Boolean 写成 Yes/No，null 写成空串")
    void booleanWrite() throws Exception {
        BooleanStrConverter converter = BooleanStrConverter.getConverter();
        assertThat(converter.supportJavaTypeKey()).isEqualTo(Boolean.class);

        WriteCellData<?> yes = converter.convertToExcelData(true, null, null);
        assertThat(yes.getStringValue()).isEqualTo("Yes");

        WriteCellData<?> no = converter.convertToExcelData(false, null, null);
        assertThat(no.getStringValue()).isEqualTo("No");

        // 曾经这里丢掉返回值后继续 value.booleanValue()，null 直接 NPE
        WriteCellData<?> empty = converter.convertToExcelData(null, null, null);
        assertThat(empty.getStringValue()).isEmpty();
    }

    @Test
    @DisplayName("Boolean 读取识别 Yes/No，其它与空串按 false 处理")
    void booleanRead() throws Exception {
        BooleanStrConverter converter = BooleanStrConverter.getConverter();
        assertThat(converter.convertToJavaData(new ReadCellData<>("Yes"), null, null)).isTrue();
        assertThat(converter.convertToJavaData(new ReadCellData<>("No"), null, null)).isFalse();
        assertThat(converter.convertToJavaData(new ReadCellData<>("maybe"), null, null)).isFalse();
        assertThat(converter.convertToJavaData(new ReadCellData<>(""), null, null)).isFalse();
    }

    @Test
    @DisplayName("Married 按 Integer 注册，1/0 与 Yes/No 双向转换")
    void marriedConverter() throws Exception {
        MarriedConverter converter = MarriedConverter.getConverter();
        // 声明的是 Converter<Integer>，supportJavaTypeKey 不能是 Boolean
        assertThat(converter.supportJavaTypeKey()).isEqualTo(Integer.class);

        assertThat(converter.convertToExcelData(Married.YES.getValue(), null, null).getStringValue()).isEqualTo("Yes");
        assertThat(converter.convertToExcelData(Married.NO.getValue(), null, null).getStringValue()).isEqualTo("No");
        assertThat(converter.convertToExcelData(null, null, null).getStringValue()).isEmpty();
        // 未映射的取值兜底 No
        assertThat(converter.convertToExcelData(9, null, null).getStringValue()).isEqualTo("No");

        assertThat(converter.convertToJavaData(new ReadCellData<>("YES"), null, null)).isEqualTo(Married.YES.getValue());
        assertThat(converter.convertToJavaData(new ReadCellData<>("no"), null, null)).isEqualTo(Married.NO.getValue());
        assertThat(converter.convertToJavaData(new ReadCellData<>(""), null, null)).isEqualTo(Married.NO.getValue());
        assertThat(converter.convertToJavaData(new ReadCellData<>("other"), null, null))
                .isEqualTo(Married.NO.getValue());
    }

    @Test
    @DisplayName("日期按 yyyy-MM-dd HH:mm:ss 双向转换")
    void dateTimeConverter() throws Exception {
        LocalDataTimeConverter converter = new LocalDataTimeConverter();
        assertThat(converter.supportJavaTypeKey()).isEqualTo(java.util.Date.class);

        SimpleDateFormat format = new SimpleDateFormat("yyyy-MM-dd HH:mm:ss");
        java.util.Date source = format.parse("2026-11-25 08:30:00");

        WriteCellData<?> cell = converter.convertToExcelData(source, null, null);
        assertThat(cell.getStringValue()).isEqualTo("2026-11-25 08:30:00");
        assertThat(converter.convertToJavaData(new ReadCellData<>("2026-11-25 08:30:00"), null, null))
                .isEqualTo(source);
    }

    @Test
    @DisplayName("错误码文案")
    void errCodes() {
        assertThat(ExcelErrCode.EXCEL_INVALID_TYPE.getCode()).isEqualTo(1107);
        assertThat(ExcelErrCode.EXCEL_INVALID_TYPE.getMsg()).contains("xls");
        assertThat(ExcelErrCode.EXCEL_READ_ERROR.getCode()).isEqualTo(1108);
        assertThat(ExcelErrCode.DATA_ROW_COL_ERROR.getMsg()).contains("第{1}行");
    }
}
