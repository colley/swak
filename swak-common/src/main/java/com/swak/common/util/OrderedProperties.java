

package com.swak.common.util;

import java.util.Collections;
import java.util.Enumeration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Properties;
import java.util.Set;


public class OrderedProperties extends Properties {
    private final LinkedHashMap<Object, Object> linkedHashMap = new LinkedHashMap<>();

    @Override
    public Object put(Object key, Object value) {
        return linkedHashMap.put(key, value);
    }

    @Override
    public Object get(Object key) {
        return linkedHashMap.get(key);
    }

    @Override
    public Object remove(Object key) {
        return linkedHashMap.remove(key);
    }

    @Override
    public int size() {
        return linkedHashMap.size();
    }

    @Override
    public boolean isEmpty() {
        return linkedHashMap.isEmpty();
    }

    @Override
    public boolean containsKey(Object key) {
        return linkedHashMap.containsKey(key);
    }

    /**
     * {@link Properties#store} 依赖 entrySet 遍历内容，必须一并委托给有序 Map，否则写出的文件只有注释。
     */
    @Override
    public Set<Map.Entry<Object, Object>> entrySet() {
        return linkedHashMap.entrySet();
    }

    @Override
    public Set<String> stringPropertyNames() {
        Set<String> names = new java.util.LinkedHashSet<>();
        linkedHashMap.forEach((key, value) -> {
            if (key instanceof String && value instanceof String) {
                names.add((String) key);
            }
        });
        return names;
    }

    // Override other methods as needed

    @Override
    public synchronized Enumeration<Object> keys() {
        return Collections.enumeration(linkedHashMap.keySet());
    }

    @Override
    public synchronized Enumeration<Object> elements() {
        return Collections.enumeration(linkedHashMap.values());
    }
}
