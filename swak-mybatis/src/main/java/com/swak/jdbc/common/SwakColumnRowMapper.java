package com.swak.jdbc.common;


import org.springframework.jdbc.core.BeanPropertyRowMapper;
import org.springframework.jdbc.core.RowMapper;
import org.springframework.jdbc.core.SingleColumnRowMapper;
import org.springframework.util.ClassUtils;

import java.sql.ResultSet;
import java.sql.SQLException;

/**
 * @author colley.ma
 * @version v1.0
 * @since 2024/3/11 17:37
 */
public class SwakColumnRowMapper<T> implements RowMapper<T> {

    private RowMapper<T> rowMapper;


    public SwakColumnRowMapper(Class<T> requiredType) {
        this.setRequiredType(requiredType);
    }

    public void setRequiredType(Class<T> requiredType) {
        // Integer/Long/String 这类值类型不是 primitive，但也没有无参构造，
        // 交给 BeanPropertyRowMapper 会抛 NoSuchMethodException。
        boolean valueType = requiredType.isPrimitive()
                || ClassUtils.isPrimitiveOrWrapper(requiredType)
                || CharSequence.class.isAssignableFrom(requiredType)
                || requiredType.isEnum();
        if (valueType) {
            rowMapper = new SingleColumnRowMapper<>(requiredType);
        } else {
            rowMapper = new BeanPropertyRowMapper<>(requiredType);
        }
    }

    @Override
    public T mapRow(ResultSet rs, int rowNum) throws SQLException {
        return rowMapper.mapRow(rs, rowNum);
    }
}
