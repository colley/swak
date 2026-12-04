package com.swak.test.common.util;

import com.swak.common.util.ProbabilityUtils;
import com.swak.common.util.ProbabilityUtils.RandomEle;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ProbabilityUtils} 覆盖：
 * <ul>
 *   <li>概率阈值的边界（&lt;=0 必不中，&gt;=1 必中）</li>
 *   <li>带权随机的分片落点</li>
 *   <li>等权/零权回落成均等随机</li>
 * </ul>
 */
@DisplayName("概率与带权随机")
class ProbabilityUtilsTest {

    @Test
    @DisplayName("概率 <= 0 永不命中，>= 1 必然命中")
    void thresholdEdges() {
        assertThat(ProbabilityUtils.hit(0d)).isFalse();
        assertThat(ProbabilityUtils.hit(-0.5d)).isFalse();
        assertThat(ProbabilityUtils.hit(0d, 100)).isFalse();

        assertThat(ProbabilityUtils.hit(1d)).isTrue();
        assertThat(ProbabilityUtils.hit(2d)).isTrue();
        assertThat(ProbabilityUtils.hit(1d, 100)).isTrue();
    }

    @Test
    @DisplayName("0 < 概率 < 1 时两种结果都能出现")
    void middleProbabilityProducesBoth() {
        boolean sawTrue = false;
        boolean sawFalse = false;
        for (int i = 0; i < 2_000 && !(sawTrue && sawFalse); i++) {
            if (ProbabilityUtils.hit(0.5d)) {
                sawTrue = true;
            } else {
                sawFalse = true;
            }
        }
        assertThat(sawTrue).as("0.5 概率应能命中").isTrue();
        assertThat(sawFalse).as("0.5 概率应能不中").isTrue();
    }

    @Test
    @DisplayName("空列表与 null 返回 null")
    void hitEmptyList() {
        assertThat(ProbabilityUtils.hit(Collections.<RandomEle<String>>emptyList(), 1)).isNull();
        assertThat(ProbabilityUtils.hit((List<RandomEle<String>>) null, 1)).isNull();
    }

    @Test
    @DisplayName("只有一个元素时直接返回它，不消耗随机数")
    void hitSingleElement() {
        RandomEle<String> only = new RandomEle<>("a", 5);

        assertThat(ProbabilityUtils.hit(List.of(only), 3)).isSameAs(only);
        // 单元素提前返回，不会写 hitNum
        assertThat(only.getRnd()).isZero();
    }

    @Test
    @DisplayName("权重不同时按累计权重分片落点，并回写命中随机数")
    void hitWeighted() {
        RandomEle<String> light = new RandomEle<>("light", 1);
        RandomEle<String> heavy = new RandomEle<>("heavy", 3);
        List<RandomEle<String>> list = List.of(light, heavy);

        assertThat(ProbabilityUtils.hit(list, 0)).isSameAs(light);
        assertThat(light.getRnd()).isZero();

        assertThat(ProbabilityUtils.hit(list, 1)).isSameAs(heavy);
        assertThat(heavy.getRnd()).isEqualTo(1);

        // 累计边界：0..3 落在 heavy，4 == totalWeight 时已出界
        assertThat(ProbabilityUtils.hit(list, 3)).isSameAs(heavy);
    }

    @Test
    @DisplayName("等价权重时回落成均等随机，结果必在列表内")
    void hitEqualWeights() {
        RandomEle<String> a = new RandomEle<>("a", 2);
        RandomEle<String> b = new RandomEle<>("b", 2);
        List<RandomEle<String>> list = List.of(a, b);

        for (int i = 0; i < 50; i++) {
            assertThat(ProbabilityUtils.hit(list, i)).isIn(a, b);
        }
        // 等权分支不会回写 hitNum
        assertThat(a.getRnd()).isZero();
        assertThat(b.getRnd()).isZero();
    }

    @Test
    @DisplayName("权重全为 0 时也回落成均等随机")
    void hitZeroWeights() {
        RandomEle<String> a = new RandomEle<>("a", 0);
        RandomEle<String> b = new RandomEle<>("b", 0);
        List<RandomEle<String>> list = List.of(a, b);

        assertThat(ProbabilityUtils.hit(list, 0)).isIn(a, b);
    }

    @Test
    @DisplayName("随机数大于总权重时落到均等随机分支，仍在列表内")
    void hitOutOfRange() {
        RandomEle<String> light = new RandomEle<>("light", 1);
        RandomEle<String> heavy = new RandomEle<>("heavy", 3);
        List<RandomEle<String>> list = List.of(light, heavy);

        assertThat(ProbabilityUtils.hit(list, 100)).isIn(light, heavy);
    }

    @Test
    @DisplayName("RandomEle 只是权重的携带者，保留原元素引用")
    void randomEleAccessors() {
        List<String> payload = new ArrayList<>();
        RandomEle<List<String>> ele = new RandomEle<>(payload, 7);

        assertThat(ele.getWeight()).isEqualTo(7);
        assertThat(ele.getHitEle()).isSameAs(payload);
        assertThat(ele.getRnd()).isZero();

        ele.setHitNum(42);
        assertThat(ele.getRnd()).isEqualTo(42);
    }
}
