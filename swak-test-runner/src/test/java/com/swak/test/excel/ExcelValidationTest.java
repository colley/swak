package com.swak.test.excel;

import com.alibaba.excel.annotation.ExcelProperty;
import com.swak.common.exception.ExcelException;
import com.swak.common.validation.ValidationResult;
import com.swak.excel.metadata.BaseRow;
import com.swak.excel.validation.BeanDataValidator;
import com.swak.excel.validation.BizRowDataValidator;
import com.swak.excel.validation.RowDataValidator;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 行级 / 整体校验器：错误消息要能带出 sheet、行号、列号。
 */
class ExcelValidationTest {

    public static class ValidatedRow extends BaseRow {

        @NotBlank(message = "姓名不能为空")
        @ExcelProperty("姓名")
        private String name;

        public String getName() {
            return name;
        }

        public void setName(String name) {
            this.name = name;
        }
    }

    @Test
    @DisplayName("Bean 校验：字段非法时返回失败结果并带出字段名")
    void beanValidator() {
        // 工厂方法返回的是 BeanDataValidator<ExcelRow>，这里按行校验器使用
        RowDataValidator validator = BeanDataValidator.newDataValidator(new Class<?>[0]);

        ValidatedRow ok = new ValidatedRow();
        ok.setName("alice");
        assertThat(validator.validate(ok).isSuccess()).isTrue();

        ValidatedRow blank = new ValidatedRow();
        ValidationResult result = validator.validate(blank);
        assertThat(result.isSuccess()).isFalse();
        assertThat(result.getErrorMessages()).extracting(ValidationResult.ErrorMessage::getPropertyName)
                .containsExactly("name");
    }

    @Test
    @DisplayName("行级校验：成功时原样返回 true")
    void rowValidatorSuccess() {
        ValidatedRow row = new ValidatedRow();
        assertThat(RowDataValidator.defaultValidator().validate(row, Collections.emptyMap())).isTrue();
    }

    @Test
    @DisplayName("行级校验：能定位列时消息带 sheet、行号、列号和表头名")
    void rowValidatorWithColumnAndSheet() {
        ValidatedRow row = new ValidatedRow();
        row.setRowIndex(2);
        row.setSheetName("员工表");
        row.setRowHead(Map.of(0, Collections.singletonList("姓名")));

        Map<String, Integer> cellMap = new HashMap<>();
        cellMap.put("name", 0);

        assertThatThrownBy(() -> failingRowValidator().validate(row, cellMap))
                .isInstanceOf(ExcelException.class)
                .hasMessageContaining("员工表")
                .hasMessageContaining("姓名")
                .hasMessageContaining("第3行第1列");
    }

    @Test
    @DisplayName("行级校验：列对不上时退化成整行消息")
    void rowValidatorWithoutColumn() {
        ValidatedRow row = new ValidatedRow();
        row.setRowIndex(0);
        row.setSheetName("员工表");

        assertThatThrownBy(() -> failingRowValidator().validate(row, Collections.emptyMap()))
                .isInstanceOf(ExcelException.class)
                .hasMessageContaining("员工表")
                .hasMessageContaining("第1行数据");
    }

    @Test
    @DisplayName("行级校验：没有 sheet 名时消息不带 sheet 前缀")
    void rowValidatorWithoutSheet() {
        ValidatedRow row = new ValidatedRow();
        row.setRowIndex(4);

        assertThatThrownBy(() -> failingRowValidator().validate(row, Collections.emptyMap()))
                .isInstanceOf(ExcelException.class)
                .hasMessageContaining("第5行数据")
                .hasMessageNotContaining("员工表");
    }

    @Test
    @DisplayName("整体校验：成功与失败两条路径，失败时区分是否定位到列")
    void bizValidator() {
        BizRowDataValidator<ValidatedRow> ok = dataList -> new ValidationResult(true);
        assertThat(ok.validate(List.of(new ValidatedRow()), Collections.emptyMap())).isTrue();

        BizRowDataValidator<ValidatedRow> fail = dataList -> {
            ValidationResult result = new ValidationResult(false);
            result.setRowIndex(1);
            result.addErrorMessage(ValidationResult.ErrorMessage.neErrMessage("name", "重名"));
            return result;
        };

        Map<String, Integer> cellMap = new HashMap<>();
        cellMap.put("name", 1);
        assertThatThrownBy(() -> fail.validate(List.of(new ValidatedRow()), cellMap))
                .isInstanceOf(ExcelException.class)
                .hasMessageContaining("第2行第2列");

        assertThatThrownBy(() -> fail.validate(List.of(new ValidatedRow()), Collections.emptyMap()))
                .isInstanceOf(ExcelException.class)
                .hasMessageContaining("第2行数据");
    }

    private static RowDataValidator<ValidatedRow> failingRowValidator() {
        return data -> {
            ValidationResult result = new ValidationResult(false);
            result.addErrorMessage(ValidationResult.ErrorMessage.neErrMessage("name", "不能为空"));
            return result;
        };
    }
}
