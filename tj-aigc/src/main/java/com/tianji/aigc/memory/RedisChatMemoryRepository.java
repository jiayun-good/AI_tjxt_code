package com.tianji.aigc.memory;

import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import jakarta.annotation.Resource;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.messages.Message;
import org.springframework.data.redis.core.BoundListOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Set;

public class RedisChatMemoryRepository implements ChatMemoryRepository, MyChatMemoryRepository  {

    // 默认redis中key的前缀
    public static final String DEFAULT_PREFIX = "CHAT:";
    private final String prefix;
    @Resource
    private StringRedisTemplate stringRedisTemplate;

    public RedisChatMemoryRepository(){
        this(DEFAULT_PREFIX); // 调用有参构造
    }
    public RedisChatMemoryRepository(String prefix){
        this.prefix = prefix;
    }
    @Override
    //查找所有对话ID
    public List<String> findConversationIds() {
        Set<String> keys = this.stringRedisTemplate.keys(this.prefix + "*");
        if (keys == null || keys.isEmpty()) {
            return List.of();
        }
        List<String> list = keys.stream().map(item -> StrUtil.replace(item, this.prefix, "")).toList();
        return list;
    }

    @Override
    //查找指定对话的消息
    public List<Message> findByConversationId(String conversationId) {
        String key = this.getKey(conversationId);
        BoundListOperations<String, String> listOps = this.stringRedisTemplate.boundListOps(key);

        // 从Redis列表中获取所有的数据
        List<String> messages = listOps.range(0, -1);
        // 将Redis返回的字符串列表转换为Message对象列表
        List<Message> messageList = messages.stream().map(item -> MessageUtil.toMessage(item)).toList();
        return messageList;
    }

    @Override
    public void saveAll(String conversationId, List<Message> messages) {

        String key = this.getKey(conversationId);
        var listOps = this.stringRedisTemplate.boundListOps(key);
        this.deleteByConversationId(conversationId);

        for (Message message : messages) {
            String json = MessageUtil.toJson(message);

            listOps.rightPush(json);
        }
    }

    @Override
    public void deleteByConversationId(String conversationId) {
        String key = this.getKey(conversationId);
        this.stringRedisTemplate.delete(key);
    }

    private String getKey(String conversationId){
        return this.prefix + conversationId;
    }

    @Override
    public void optimization(String conversationId) {
        String key = this.getKey(conversationId);
        BoundListOperations<String, String> ops = this.stringRedisTemplate.boundListOps(key);
        // 从Redis列表右侧弹出2个元素-相当于删除两条记录
        ops.rightPop(2);
    }
}
