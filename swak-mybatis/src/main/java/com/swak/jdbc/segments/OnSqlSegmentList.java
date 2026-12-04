package com.swak.jdbc.segments;

import com.swak.jdbc.toolkit.JdbcRestrictions;
import com.swak.jdbc.ParamNameValuePairs;
import com.swak.jdbc.enums.SqlKeyword;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;

public class OnSqlSegmentList extends ArrayList<SqlSegment> implements SqlSegment {
    private final List<SqlSegment> onSqlSegmentList = new ArrayList<>();

    @Override
    public String getSqlSegment(ParamNameValuePairs valuePairs) {
        // AND 关键字自身不带空格，直接用它做分隔符会拼出 "a.dept_id=d.idANDb.id=c.id"。
        String separator = " " + getSqlKeyword().getSqlSegment(valuePairs).trim() + " ";
        List<String> stringList = onSqlSegmentList.stream()
                .map(onSqlSegment -> onSqlSegment.getSqlSegment(valuePairs)).collect(Collectors.toList());
        return StringUtils.join(stringList, separator);
    }

    public OnSqlSegmentList on(String firstAlias,String firstProperty,String secondAlias,String secondProperty){
        // 渲染只读 onSqlSegmentList，之前错加到 ArrayList 本体，导致 on() 之后仍然输出空串。
        this.onSqlSegmentList.add(OnSqlSegment.on(firstAlias,firstProperty,secondAlias,secondProperty));
        return this;
    }

    public OnSqlSegmentList on(String firstProperty,String secondProperty){
        this.onSqlSegmentList.add(JdbcRestrictions.eqProperty(firstProperty,secondProperty));
        return this;
    }

    @Override
    public SqlKeyword getSqlKeyword() {
        return SqlKeyword.AND;
    }
}
