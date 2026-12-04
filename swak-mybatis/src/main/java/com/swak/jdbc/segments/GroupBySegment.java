
package com.swak.jdbc.segments;

import com.swak.common.util.StringPool;
import com.swak.jdbc.ParamNameValuePairs;
import com.swak.jdbc.enums.SqlKeyword;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.ArrayUtils;
import org.apache.commons.lang3.StringUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.stream.Collectors;


/**
 * group by name,age
 * @author colley.ma
 * @since 2.3.3
 **/
public class GroupBySegment extends AbstractSqlSegment {
    private final List<SqlSegment> groupByColumnList = new ArrayList<>();
    private final List<SqlSegment> having = new ArrayList<>();

    public GroupBySegment() {
        super(SqlKeyword.GROUP_BY);
    }

    public GroupBySegment(String... groupColumn) {
       this();
        groupBy(groupColumn);
    }

    public GroupBySegment having(SqlSegment sqlSegment) {
        if (sqlSegment != null) {
            having.add(sqlSegment);
        }
        return this;
    }

    public GroupBySegment having(List<SqlSegment> sqlSegments) {
        if (sqlSegments != null) {
            having.addAll(sqlSegments);
        }
        return this;
    }

    public  GroupBySegment groupBy(String... groupColumn) {
        if (ArrayUtils.isNotEmpty(groupColumn)) {
            for (String columnName : groupColumn) {
                if (StringUtils.isNotEmpty(columnName)) {
                    this.groupByColumnList.add(StringSqlSegment.apply(columnName));
                }
            }
        }
        return this;
    }

    public  GroupBySegment groupBy(List<SqlSegment> sqlSegments) {
        if (CollectionUtils.isNotEmpty(sqlSegments)) {
            this.groupByColumnList.addAll(sqlSegments);
        }
        return this;
    }

    @Override
    public String toString() {
        return getSqlKeyword().getKeyword() + " " + StringUtils.join(groupByColumnList, ",") +
                (CollectionUtils.isNotEmpty(having) ? SqlKeyword.HAVING.getKeyword() + having.iterator() : "");
    }

    @Override
    public String getSqlSegment(ParamNameValuePairs valuePairs) {
        StringBuilder buffer = new StringBuilder();
        // HAVING 可以单独出现（整表聚合成一个分组），不能因为没写 GROUP BY 就整段丢掉。
        if (CollectionUtils.isNotEmpty(groupByColumnList)) {
            buffer.append(getSqlKeyword().getSqlSegment(valuePairs))
                    .append(groupByColumnList.stream()
                            .map(sqlSegment -> sqlSegment.getSqlSegment(valuePairs))
                            .collect(Collectors.joining(StringPool.COMMA)));
        }
        if (CollectionUtils.isNotEmpty(having)) {
            buffer.append(SqlKeyword.HAVING.getKeyword());
            buffer.append(whereSqlString(having,valuePairs));
        }
        return buffer.toString();
    }
}
