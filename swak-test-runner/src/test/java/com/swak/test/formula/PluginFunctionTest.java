package com.swak.test.formula;

import com.swak.formula.plugin.CircularFunctionPlugin;
import com.swak.formula.plugin.MathFunctionPlugin;
import com.swak.formula.plugin.StringFunctionPlugin;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;

import java.math.BigInteger;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 内置函数插件：直接实例化调用，不经过 Groovy，纯粹验证数值/字符串语义与空值分支。
 */
class PluginFunctionTest {

    @Nested
    @DisplayName("MathFunctionPlugin")
    class MathFunctions {

        private final MathFunctionPlugin plugin = new MathFunctionPlugin();

        @Test
        @DisplayName("基础统计函数")
        void statistics() {
            assertThat(plugin.abs(-2.35d)).isEqualTo(2.35d);
            assertThat(plugin.avg(1, 2, 3)).isEqualTo(2.0d);
            assertThat(plugin.max(1, 5, 3)).isEqualTo(5.0d);
            assertThat(plugin.min(4, 5, 6)).isEqualTo(4.0d);
            assertThat(plugin.prod(2, 3, 4)).isEqualTo(24.0d);
        }

        @Test
        @DisplayName("幂、对数、取余、开方、四舍五入")
        void arithmetic() {
            assertThat(plugin.mod(10.0d, 3.0d)).isEqualTo(1.0d);
            assertThat(plugin.sqrt(9.0d)).isEqualTo(3.0d);
            assertThat(plugin.round(2.6d)).isEqualTo(3.0d);
            assertThat(plugin.log(Math.E)).isEqualTo(1.0d);
            assertThat(plugin.pow(2, 10)).isEqualTo(1024.0d);
            assertThat(plugin.exp(0)).isEqualTo(1.0d);
            assertThat(plugin.log10(100)).isEqualTo(2.0d);
        }

        @Test
        @DisplayName("类型转换")
        void casting() {
            assertThat(plugin.castToInt(3.9d)).isEqualTo(3);
            assertThat(plugin.castToLong(3.9d)).isEqualTo(3L);
            assertThat(plugin.convertNumToStr(5)).isEqualTo("5");
            assertThat(plugin.convertNumToStr(null)).isNull();
            assertThat(plugin.convertStrToNum("42")).isEqualTo(42);
            assertThat(plugin.convertStrToNum("not-a-number")).isNull();
        }

        @Test
        @DisplayName("十六进制转换：带 0x 前缀与不带前缀都能解析")
        void hexToDec() {
            assertThat(plugin.convertHexToDec("0xFF")).isEqualTo(new BigInteger("FF", 16).intValue());
            assertThat(plugin.convertHexToDec("FF")).isEqualTo(255);
        }

        @Test
        @DisplayName("数值判定")
        void numericCheck() {
            assertThat(plugin.isNumeric("12.5")).isTrue();
            assertThat(plugin.isNumeric("abc")).isFalse();
        }

        @Test
        @DisplayName("大小写转换，null 原样返回 null")
        void caseConvert() {
            assertThat(plugin.convertToUpper("ab")).isEqualTo("AB");
            assertThat(plugin.convertToUpper(null)).isNull();
            assertThat(plugin.convertToLower("AB")).isEqualTo("ab");
            assertThat(plugin.convertToLower(null)).isNull();
        }

        @Test
        @DisplayName("ceil / floor / neg / rnd 对 null 一律返回 null")
        void nullTolerant() {
            assertThat(plugin.ceiling(1.2d)).isEqualTo(2.0d);
            assertThat(plugin.ceiling(null)).isNull();
            assertThat(plugin.floor(1.8d)).isEqualTo(1.0d);
            assertThat(plugin.floor(null)).isNull();
            assertThat(plugin.log10(null)).isNull();
            assertThat(plugin.neg(3)).isEqualTo(-3.0d);
            assertThat(plugin.neg(null)).isNull();
            assertThat(plugin.rnd(null)).isNull();
        }

        @Test
        @DisplayName("rnd(n) 落在 [0, n) 区间")
        void random() {
            for (int i = 0; i < 20; i++) {
                Number rnd = plugin.rnd(10);
                assertThat(rnd.intValue()).isBetween(0, 9);
            }
            // nextInt(1) 只能是 0
            assertThat(plugin.rnd(1).intValue()).isZero();
        }
    }

    @Nested
    @DisplayName("StringFunctionPlugin")
    class Strings {

        private final StringFunctionPlugin plugin = new StringFunctionPlugin();

        @Test
        @DisplayName("concat 任意一侧为 null 时返回另一侧")
        void concat() {
            assertThat(plugin.concat("a", "b")).isEqualTo("ab");
            assertThat(plugin.concat(null, "b")).isEqualTo("b");
            assertThat(plugin.concat("a", null)).isEqualTo("a");
            assertThat(plugin.concat(null, null)).isNull();
        }

        @Test
        @DisplayName("前后缀判定，null 参与时返回 false")
        void prefixSuffix() {
            assertThat(plugin.startsWith("abc", "ab")).isTrue();
            assertThat(plugin.startsWith("abc", "bc")).isFalse();
            assertThat(plugin.startsWith(null, "a")).isFalse();
            assertThat(plugin.startsWith("a", null)).isFalse();
            assertThat(plugin.endsWith("abc", "bc")).isTrue();
            assertThat(plugin.endsWith("abc", "ab")).isFalse();
            assertThat(plugin.endsWith(null, "a")).isFalse();
            assertThat(plugin.endsWith("a", null)).isFalse();
        }

        @Test
        @DisplayName("substring 对越界索引做夹取，非法区间返回空串")
        void substring() {
            assertThat(plugin.substring("abcdef", 1, 3)).isEqualTo("bc");
            assertThat(plugin.substring(null, 0, 1)).isNull();
            // beginIndex 负数被夹到 0
            assertThat(plugin.substring("abcdef", -2, 2)).isEqualTo("ab");
            // endIndex 超出长度被夹到 length
            assertThat(plugin.substring("abcdef", 4, 100)).isEqualTo("ef");
            // endIndex <= 0
            assertThat(plugin.substring("abcdef", 0, 0)).isEmpty();
            // beginIndex >= endIndex
            assertThat(plugin.substring("abcdef", 3, 3)).isEmpty();
            assertThat(plugin.substring("abcdef", 4, 2)).isEmpty();
        }

        @Test
        @DisplayName("当前时间与时间戳")
        void currentTime() {
            assertThat(plugin.getCurrentTime("yyyy")).matches("\\d{4}");
            assertThat(plugin.getCurrentTimestamp()).isPositive();
        }

        @Test
        @DisplayName("包含判定与定位")
        void locate() {
            assertThat(plugin.pos("abcdef", "cd")).isTrue();
            assertThat(plugin.pos("abcdef", "zz")).isFalse();
            assertThat(plugin.pos(null, "a")).isFalse();
            assertThat(plugin.pos("a", null)).isFalse();

            assertThat(plugin.indexOf("abcdef", "cd")).isEqualTo(2);
            assertThat(plugin.indexOf(null, "cd")).isEqualTo(-1);
            assertThat(plugin.indexOf("abcdef", null)).isEqualTo(-1);

            assertThat(plugin.lastIndexOf("abcabc", "bc")).isEqualTo(4);
            assertThat(plugin.lastIndexOf(null, "bc")).isEqualTo(-1);
            assertThat(plugin.lastIndexOf("abc", null)).isEqualTo(-1);
        }

        @Test
        @DisplayName("length 对 null / 空串返回 0")
        void length() {
            assertThat(plugin.length("abc")).isEqualTo(3);
            assertThat(plugin.length("")).isZero();
            assertThat(plugin.length(null)).isZero();
        }

        @Test
        @DisplayName("replaceAll 任一参数为 null 时返回 null")
        void replaceAll() {
            assertThat(plugin.replaceAll("a1b2", "\\d", "X")).isEqualTo("aXbX");
            assertThat(plugin.replaceAll(null, "a", "b")).isNull();
            assertThat(plugin.replaceAll("abc", null, "b")).isNull();
            assertThat(plugin.replaceAll("abc", "a", null)).isNull();
        }
    }

    @Nested
    @DisplayName("CircularFunctionPlugin")
    class Circular {

        private final CircularFunctionPlugin plugin = new CircularFunctionPlugin();

        @Test
        @DisplayName("三角函数与反三角函数")
        void trigonometry() {
            assertThat(plugin.sin(0)).isEqualTo(0.0d);
            assertThat(plugin.cos(0)).isEqualTo(1.0d);
            assertThat(plugin.tan(0)).isEqualTo(0.0d);
            assertThat(plugin.asin(1)).isEqualTo(Math.PI / 2);
            assertThat(plugin.acos(1)).isEqualTo(0.0d);
            assertThat(plugin.atan(1)).isEqualTo(Math.PI / 4);
        }

        @Test
        @DisplayName("余切与反余切互为倒数关系")
        void cotangent() {
            assertThat(plugin.cot(1)).isCloseTo(1.0d / Math.tan(1.0d), org.assertj.core.data.Offset.offset(1e-9));
            assertThat(plugin.acot(1)).isEqualTo(Math.PI / 4);
        }

        @Test
        @DisplayName("角度与弧度互转")
        void degreeRadian() {
            assertThat(plugin.degToRad(180)).isEqualTo(Math.PI);
            assertThat(plugin.radToDeg(Math.PI)).isEqualTo(180.0d);
        }
    }
}
