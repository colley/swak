package com.swak.test.common.util;

import com.swak.common.util.MoneyUtil;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link MoneyUtil} 覆盖：元/分互转的六个静态入口。
 */
@DisplayName("MoneyUtil 元分换算")
class MoneyUtilTest {

    @Test
    @DisplayName("getYuanToCent：字符串与 double 两种入参")
    void yuanToCent() {
        assertThat(MoneyUtil.getYuanToCent("12.34")).isEqualTo(1234L);
        assertThat(MoneyUtil.getYuanToCent("0")).isZero();
        assertThat(MoneyUtil.getYuanToCent(12.34d)).isEqualTo(1234L);
    }

    @Test
    @DisplayName("getCentToYuan(long)：去掉尾部多余的零")
    void centToYuanLong() {
        assertThat(MoneyUtil.getCentToYuan(1234L)).isEqualTo("12.34");
        assertThat(MoneyUtil.getCentToYuan(1200L)).isEqualTo("12");
        assertThat(MoneyUtil.getCentToYuan(0L)).isEqualTo("0");
    }

    @Test
    @DisplayName("getCentToYuan(int) 与 getCentToYuan(String) 结果一致")
    void centToYuanOtherTypes() {
        assertThat(MoneyUtil.getCentToYuan(Integer.valueOf(1234))).isEqualTo("12.34");
        assertThat(MoneyUtil.getCentToYuan("1234")).isEqualTo("12.34");
        assertThat(MoneyUtil.getCentToYuan("0")).isEqualTo("0");
    }

    @Test
    @DisplayName("getCentToDecimalYuan：long 与 Integer 两个重载返回元金额")
    void centToDecimalYuan() {
        BigDecimal fromLong = MoneyUtil.getCentToDecimalYuan(1234L);
        BigDecimal fromInteger = MoneyUtil.getCentToDecimalYuan(Integer.valueOf(1234));

        assertThat(fromLong).isEqualByComparingTo("12.34");
        assertThat(fromInteger).isEqualByComparingTo("12.34");
    }
}
