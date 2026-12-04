package com.swak.test.autoconfigure;

import com.swak.autoconfigure.controller.LocalDictController;
import com.swak.autoconfigure.handle.DictionaryHandler;
import com.swak.autoconfigure.handle.DictionaryHandlerFactory;
import com.swak.autoconfigure.service.LocalDictionaryService;
import com.swak.autoconfigure.service.impl.LocalDictionaryServiceImpl;
import com.swak.common.dto.Response;
import com.swak.common.dto.SelectDataVo;
import com.swak.common.enums.LocalTypeRepository;
import io.gitee.swak.fixture.enums.DemoStatusEnum;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

/**
 * 本地枚举字典链路：{@code 枚举仓库 → 过滤 name 为空 → 交给 DictionaryHandler 过滤排序}`，
 * 以及暴露给前端的两个字典接口。
 */
class StarterDictionaryTest {

    private static final String CATEGORY = DemoStatusEnum.class.getSimpleName();

    @BeforeAll
    static void register() {
        LocalTypeRepository.doRegistration(CATEGORY, DemoStatusEnum.class);
    }

    // ---------------------------------------------------------------- handler 工厂

    private static SelectDataVo item(String value) {
        SelectDataVo vo = new SelectDataVo();
        vo.setValue(value);
        return vo;
    }

    @Test
    @DisplayName("空来源直接返回，不去找 handler")
    void commenceWithEmptySources() {
        DictionaryHandlerFactory factory = new DictionaryHandlerFactory();

        assertThat(factory.commence(Collections.emptyList(), CATEGORY)).isEmpty();
        assertThat(factory.commence(null, CATEGORY)).isNull();
    }

    @Test
    @DisplayName("没有匹配 handler 时原样返回")
    void commenceWithoutHandler() {
        DictionaryHandlerFactory factory = new DictionaryHandlerFactory();
        List<SelectDataVo> sources = Collections.singletonList(item("1"));

        assertThat(factory.commence(sources, CATEGORY)).isSameAs(sources);
    }

    @Test
    @DisplayName("按分类命中 handler，先 onFilter 再 onSorted")
    @SuppressWarnings("unchecked")
    void commenceUsesHandler() {
        List<String> calls = new ArrayList<>();
        DictionaryHandler handler = new DictionaryHandler() {
            @Override
            public List<SelectDataVo> onSorted(List<SelectDataVo> enumTypeDict, String categoryType) {
                calls.add("sorted:" + categoryType);
                return Collections.singletonList(item("sorted"));
            }

            @Override
            public List<SelectDataVo> onFilter(List<SelectDataVo> enumTypeDict, String categoryType) {
                calls.add("filter:" + categoryType);
                return Collections.singletonList(item("filtered"));
            }

            @Override
            public Set<String> supportType() {
                return Collections.singleton(CATEGORY);
            }
        };
        DictionaryHandlerFactory factory = new DictionaryHandlerFactory();
        Map<String, DictionaryHandler> handlers =
                (Map<String, DictionaryHandler>) ReflectionTestUtils.getField(factory, "enumTypeDictHandlerMap");
        handlers.put(CATEGORY, handler);

        List<SelectDataVo> result = factory.commence(Collections.singletonList(item("raw")), CATEGORY);

        assertThat(result).extracting(SelectDataVo::getValue).containsExactly("sorted");
        assertThat(calls).containsExactly("filter:" + CATEGORY, "sorted:" + CATEGORY);
    }

    @Test
    @DisplayName("未知分类回落到默认 handler")
    void fallbackToDefaultHandler() {
        DictionaryHandler handler = new DictionaryHandler() {
            @Override
            public List<SelectDataVo> onSorted(List<SelectDataVo> enumTypeDict, String categoryType) {
                return enumTypeDict;
            }

            @Override
            public List<SelectDataVo> onFilter(List<SelectDataVo> enumTypeDict, String categoryType) {
                return enumTypeDict;
            }
        };
        DictionaryHandlerFactory factory = new DictionaryHandlerFactory();
        ReflectionTestUtils.setField(factory, "defaultDictionaryHandler", handler);

        assertThat(factory.getDictionaryHandler("unknown")).isSameAs(handler);
        assertThat(factory.commence(Collections.singletonList(item("1")), "unknown"))
                .extracting(SelectDataVo::getValue).containsExactly("1");
    }

    // ---------------------------------------------------------------- 本地字典服务

    private static LocalDictionaryServiceImpl service() {
        LocalDictionaryServiceImpl service = new LocalDictionaryServiceImpl();
        ReflectionTestUtils.setField(service, "dictionaryHandlerFactory", new DictionaryHandlerFactory());
        return service;
    }

    @Test
    @DisplayName("按枚举类型取字典：过滤空名称与隐藏项，按 order 升序")
    void localDictCode() {
        List<SelectDataVo> codes = service().getLocalDictCode(CATEGORY, null);

        assertThat(codes).extracting(SelectDataVo::getValue).containsExactly("0", "1");
        assertThat(codes).extracting(SelectDataVo::getSortOrder).containsExactly(1, 2);
    }

    @Test
    @DisplayName("枚举类型不存在时返回空列表")
    void localDictCodeForUnknownType() {
        assertThat(service().getLocalDictCode("notExists", null)).isEmpty();
    }

    @Test
    @DisplayName("批量取字典：存在的类型给明细，不存在的给空集合")
    void batchDictCode() {
        Map<String, Collection<SelectDataVo>> result =
                service().getBathDictCode(Set.of(CATEGORY, "notExists"));

        assertThat(result).containsKeys(CATEGORY, "notExists");
        assertThat(result.get(CATEGORY)).hasSize(2);
        assertThat(result.get("notExists")).isEmpty();
    }

    // ---------------------------------------------------------------- 字典接口

    @Test
    @DisplayName("GET /dictionary/localDict 返回枚举明细")
    void localDictEndpoint() {
        LocalDictionaryService localService = mock(LocalDictionaryService.class);
        List<SelectDataVo> data = Arrays.asList(item("0"), item("1"));
        org.mockito.Mockito.when(localService.getLocalDictCode(CATEGORY, "rel")).thenReturn(data);
        LocalDictController controller = new LocalDictController();
        ReflectionTestUtils.setField(controller, "localDictionaryService", localService);

        Response<List<SelectDataVo>> response = controller.getLocalDict(CATEGORY, "rel");

        assertThat(response.isSuccess()).isTrue();
        assertThat(response.getData()).isSameAs(data);
    }

    @Test
    @DisplayName("POST /dictionary/localDict/batch 按逗号拆分后批量查询")
    void batchDictEndpoint() {
        LocalDictionaryService localService = mock(LocalDictionaryService.class);
        Map<String, Collection<SelectDataVo>> data = Map.of(CATEGORY, Collections.emptyList());
        org.mockito.Mockito.when(localService.getBathDictCode(Set.of(CATEGORY, "other"))).thenReturn(data);
        LocalDictController controller = new LocalDictController();
        ReflectionTestUtils.setField(controller, "localDictionaryService", localService);

        Response<Map<String, Collection<SelectDataVo>>> response = controller.getBatchLocalDict(CATEGORY + ",other");

        assertThat(response.isSuccess()).isTrue();
        assertThat(response.getData()).isSameAs(data);
    }
}
