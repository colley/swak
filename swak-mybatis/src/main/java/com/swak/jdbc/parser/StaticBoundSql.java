
package com.swak.jdbc.parser;


import lombok.Setter;
import org.apache.commons.collections4.CollectionUtils;
import org.apache.commons.lang3.ArrayUtils;

import java.util.List;
import java.util.Map;

public class StaticBoundSql implements SwakBoundSql {

    @Setter
    protected String sql;

    @Setter
    protected List<ParameterMapping> parameterMappings;

    @Setter
    protected  Map<String, Object> additionalParameter;


    public StaticBoundSql(){

    }

    public StaticBoundSql(String sql,List<ParameterMapping> parameterMappings,Map<String, Object> additionalParameter){
        this.sql = sql;
        this.parameterMappings = parameterMappings;
        this.additionalParameter = additionalParameter;
    }

    @Override
    public String getSql() {
        return sql;
    }

    @Override
    public Object[] getParamObjectValues() {
        if(CollectionUtils.isEmpty(parameterMappings)){
            return ArrayUtils.EMPTY_OBJECT_ARRAY;
        }
        ParameterMapping[] mappingArray = parameterMappings.toArray(new ParameterMapping[0]);
        MapDataExchange dataExchange = new MapDataExchange();
        return dataExchange.getData(mappingArray, additionalParameter);
    }

    @Override
    public Map<String, Object> getAdditionalParameters() {
        return additionalParameter;
    }

    @Override
    public List<ParameterMapping> getParameterMapping() {
        return parameterMappings;
    }
}
