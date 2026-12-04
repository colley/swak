package com.swak.jdbc.segments;

import com.swak.jdbc.ParamNameValuePairTranslator;
import com.swak.jdbc.ParamNameValuePairs;
import com.swak.jdbc.common.Constants;
import com.swak.jdbc.common.IbsStringHelper;
import com.swak.jdbc.enums.SqlKeyword;
import lombok.Getter;
import org.apache.commons.lang3.ArrayUtils;

public class StringSqlSegment implements SqlSegment {



    @Getter
    private String sqlStr;

    private final Object[] params;

    public StringSqlSegment(String sqlStr) {
        this(sqlStr,null);
    }

    public StringSqlSegment(String sqlStr,Object[] params) {
        this.sqlStr = sqlStr;
        this.params = params;
    }

    public static SqlSegment apply(String sqlStr) {
        return new StringSqlSegment(sqlStr);
    }

    public static SqlSegment apply(String sqlStr,Object[] params) {
        return new StringSqlSegment(sqlStr,params);
    }

    @Override
    public String getSqlSegment(ParamNameValuePairs valuePairs) {
        // 不要就地改写 sqlStr：分页 count 会用新的 valuePairs 二次渲染同一片段，
        // 改写后占位符已变成上一轮的参数名，第二次渲染就会引用不存在的参数。
        String sql = sqlStr;
        if (ArrayUtils.isNotEmpty(params)) {
            for (int i = 0; i < params.length; ++i) {
                String genParamName = valuePairs.addParameter(Constants.WRAPPER_PARAM, params[i]);
                sql = sql.replace(String.format("{%s}", i),
                        IbsStringHelper.repeatParamFormat(genParamName));
            }
        }
        return sql;
    }

    @Override
    public SqlKeyword getSqlKeyword() {
        return SqlKeyword.APPLY;
    }

    /**
     * 供 {@code StringUtils.join} / {@code String.format} 这类走 toString 的拼接使用，
     * 否则会把对象引用（{@code com.swak.jdbc.segments.StringSqlSegment@1a2b}）拼进 SQL。
     */
    @Override
    public String toString() {
        return sqlStr;
    }
}