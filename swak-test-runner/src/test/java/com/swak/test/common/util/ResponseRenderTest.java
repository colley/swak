package com.swak.test.common.util;

import com.swak.common.dto.Response;
import com.swak.common.enums.BasicErrCode;
import com.swak.common.util.ResponseRender;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@link ResponseRender} 覆盖：文本/JSON/XML 输出、Content-Type 与 UTF-8 编码、
 * Jackson 与 fastjson2 两条写出路径。
 */
@DisplayName("ResponseRender 响应写出")
class ResponseRenderTest {

    private static Response<String> ok() {
        Response<String> response = Response.build(BasicErrCode.SUCCESS);
        response.setData("swak");
        return response;
    }

    @Test
    @DisplayName("renderText：text/plain 且 UTF-8 中文不丢字")
    void renderText() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        ResponseRender.renderText("你好", response);

        assertThat(response.getContentType()).isEqualTo("text/plain;charset=UTF-8");
        assertThat(response.getCharacterEncoding()).isEqualTo("UTF-8");
        assertThat(response.getContentAsString()).isEqualTo("你好");
    }

    @Test
    @DisplayName("renderJson(String)：application/json")
    void renderJsonString() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        ResponseRender.renderJson("{\"a\":1}", response);

        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(response.getContentAsString()).isEqualTo("{\"a\":1}");
    }

    @Test
    @DisplayName("renderXml：text/xml")
    void renderXml() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        ResponseRender.renderXml("<a/>", response);

        assertThat(response.getContentType()).isEqualTo("text/xml;charset=UTF-8");
        assertThat(response.getContentAsString()).isEqualTo("<a/>");
    }

    @Test
    @DisplayName("render：自定义 content type")
    void renderCustomType() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        ResponseRender.render("body", response, "text/html;charset=UTF-8");

        assertThat(response.getContentType()).isEqualTo("text/html;charset=UTF-8");
        assertThat(response.getContentAsString()).isEqualTo("body");
    }

    @Test
    @DisplayName("renderJson(Response)：走 Jackson，Content-Type 是 text/json")
    void renderJsonResponse() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        ResponseRender.renderJson(ok(), response);

        assertThat(response.getContentType()).isEqualTo("text/json;charset=UTF-8");
        assertThat(response.getContentAsString()).contains("\"code\":0").contains("\"data\":\"swak\"");
    }

    @Test
    @DisplayName("renderFastJson(Object)：走 fastjson2 输出流")
    void renderFastJsonObject() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("a", 1);

        ResponseRender.renderFastJson(body, response, "application/json;charset=UTF-8");

        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(response.getContentAsString()).isEqualTo("{\"a\":1}");
    }

    @Test
    @DisplayName("renderFastJson(Response)：默认 text/json")
    void renderFastJsonResponse() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        ResponseRender.renderFastJson(ok(), response);

        assertThat(response.getContentType()).isEqualTo("text/json;charset=UTF-8");
        assertThat(response.getContentAsString()).contains("\"code\":0").contains("swak");
    }

    @Test
    @DisplayName("renderJackson(Object)：显式 content type")
    void renderJacksonObject() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        ResponseRender.renderJackson(ok(), response, "application/json;charset=UTF-8");

        assertThat(response.getContentType()).isEqualTo("application/json;charset=UTF-8");
        assertThat(response.getContentAsString()).contains("\"data\":\"swak\"");
    }
}
