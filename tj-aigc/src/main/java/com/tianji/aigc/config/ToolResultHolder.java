package com.tianji.aigc.config;

import cn.hutool.core.lang.Assert;

import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 工具结果保持器，用来存储tools中得到的结果，请求id 作为key， value为键值对数据
 *
 * @author zzj
 * @version 1.0
 */
public class ToolResultHolder {

    private static final Map<String, Map<String, Object>> HANDLER_MAP = new ConcurrentHashMap<>();
    /**
     * HANDLER_MAP-示例结构
     * {
     *     "eventData": {
     *         "courseInfo_1589905661084430337": {
     *             "id": "1589905661084430337",
     *             "name": "可能是史上最全的微服务技术栈课程",
     *             "price": 199.0,
     *             "validDuration": 9999,
     *             "usePeople": "有一定的Java开发基础，熟练使用了SpringBoot、MyBatis等基础框架",
     *             "detail": "可能是史上最全的微服务技术栈课程，由黑马名师授课，你值的拥有"
     *         }
     *     },
     *     "eventType": 1003
     * }
    * */

    /**
     * 工具类，禁止实例化
     */
    private ToolResultHolder() {
    }

    public static void put(String key, String field, Object result) {
        Assert.notNull(key, "key is not null!");
        Assert.notNull(field, "field is not null!");
        HANDLER_MAP.computeIfAbsent(key, k -> new HashMap<>()).put(field, result);
    }

    /**获取整个请求的所有结果*/
    public static Map<String, Object> get(String key) {
        return key == null ? null : HANDLER_MAP.get(key);
    }

    /**获取某个请求中某个特定工具的结果*/
    public static Object get(String key, String field) {
        Assert.notNull(field, "field is not null!");
        if (key == null) {
            return null;
        }
        return Optional.ofNullable(HANDLER_MAP.get(key))
                .map(map -> map.get(field))
                .orElse(null);
    }

    public static void remove(String key) {
        Assert.notNull(key, "key is not null!");
        HANDLER_MAP.remove(key);
    }

}
