package com.swak.test.common.enums;

import com.swak.common.dto.SelectDataVo;
import com.swak.common.enums.LocalTypeRepository;
import com.swak.common.i18n.I18nDict;
import io.gitee.swak.fixture.enums.DemoCategoryEnum;
import io.gitee.swak.fixture.enums.DemoStatusEnum;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link LocalTypeRepository} 的注册与查询回归。
 * <p>
 * 仓库是静态 Map，注册键是「类 simpleName 小写」，查询侧会把下划线去掉再查，
 * 所以 `DemoStatusEnum`、`demo_status_enum` 两种写法都要能命中。
 */
@DisplayName("LocalTypeRepository 本地枚举字典仓库")
class LocalTypeRepositoryTest {

    private static final String CAMEL = DemoStatusEnum.class.getSimpleName();

    private static final String SNAKE = "demo_status_enum";

    private static final String CATEGORY = DemoCategoryEnum.class.getSimpleName();

    @BeforeEach
    void setUp() {
        I18nDict.setMessageSource(null);
        LocalTypeRepository.doRegistration(CAMEL, DemoStatusEnum.class);
    }

    @Test
    @DisplayName("注册后按类名查询：隐藏项被过滤，按 order 升序")
    void findTypeCodeSortedAndFiltered() {
        List<SelectDataVo> items = LocalTypeRepository.findLocalEnumTypeCode(CAMEL);

        assertThat(items).extracting(SelectDataVo::getValue).containsExactly("0", "1", "8");
        assertThat(items).extracting(SelectDataVo::getSortOrder).containsExactly(1, 2, 3);
        assertThat(items).extracting(SelectDataVo::getName).containsExactly("停用", "启用", "");
        assertThat(items).allSatisfy(item -> {
            assertThat(item.getLabel()).isEqualTo(item.getName());
            assertThat(item.getCategory()).isEqualTo("sys");
        });
    }

    @Test
    @DisplayName("下划线写法与类名写法等价")
    void snakeCaseAlias() {
        assertThat(LocalTypeRepository.findLocalEnumTypeCode(SNAKE))
                .extracting(SelectDataVo::getValue)
                .containsExactly("0", "1", "8");
    }

    @Test
    @DisplayName("带 category 参数时回填 categoryName（按 category 枚举的 value 匹配）")
    void withCategory() {
        LocalTypeRepository.doRegistration(CATEGORY, DemoCategoryEnum.class);

        List<SelectDataVo> items = LocalTypeRepository.findLocalEnumTypeCode(CAMEL, CATEGORY);

        assertThat(items).hasSize(3);
        assertThat(items).extracting(SelectDataVo::getCategoryName).containsOnly("系统");
    }

    @Test
    @DisplayName("category 未注册时 categoryName 为 null，不抛异常")
    void unknownCategory() {
        List<SelectDataVo> items = LocalTypeRepository.findLocalEnumTypeCode(CAMEL, "not_registered");

        assertThat(items).hasSize(3);
        assertThat(items).extracting(SelectDataVo::getCategoryName).containsOnlyNulls();
    }

    @Test
    @DisplayName("未注册/空/null 的枚举名都返回空列表")
    void unknownTypeCode() {
        assertThat(LocalTypeRepository.findLocalEnumTypeCode("not_registered")).isEmpty();
        assertThat(LocalTypeRepository.findLocalEnumTypeCode("")).isEmpty();
        assertThat(LocalTypeRepository.findLocalEnumTypeCode(null)).isEmpty();
    }

    @Test
    @DisplayName("分类字典：null/空/未注册返回空 Map，注册项过滤隐藏常量")
    void findCategory() {
        assertThat(LocalTypeRepository.findLocalEnumCategory(null)).isEmpty();
        assertThat(LocalTypeRepository.findLocalEnumCategory("")).isEmpty();
        assertThat(LocalTypeRepository.findLocalEnumCategory("not_registered")).isEmpty();

        Map<String, String> category = LocalTypeRepository.findLocalEnumCategory(SNAKE);
        assertThat(category).containsEntry("1", "启用").containsEntry("0", "停用").containsEntry("8", "");
        assertThat(category).doesNotContainKey("9");
    }
}
