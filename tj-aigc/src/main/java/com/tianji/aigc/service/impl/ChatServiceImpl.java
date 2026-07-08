package com.tianji.aigc.service.impl;

import cn.hutool.core.util.IdUtil;
import com.tianji.aigc.config.ToolResultHolder;
import com.tianji.aigc.constants.Constant;
import com.tianji.aigc.enums.ChatEventTypeEnum;
import com.tianji.aigc.service.ChatService;
import com.tianji.aigc.vo.ChatEventVO;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.UserContext;
import jakarta.annotation.Resource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
public class ChatServiceImpl implements ChatService {

    private final ChatClient chatClient;
    /*//并发包的线程安全的 HashMap
    private static final Map<String,Boolean> GENERATE_STATUS = new ConcurrentHashMap<>();*/
    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public Flux<ChatEventVO> chat(String question, String sessionId) {
        //获取会话id（userId_对话id）
        String conversationId = this.getConversationId(sessionId);
        //停止会话key
        String generateKey = "CHAT:GENERATE:" + sessionId;
        // 生成请求id
        var requestId = IdUtil.fastSimpleUUID();

        return this.chatClient.prompt()
                .advisors(advisor -> advisor.param(ChatMemory.CONVERSATION_ID, conversationId))
                .toolContext(Map.of(Constant.REQUEST_ID, requestId)) //通过工具上下文传递参数
                .user(question)
                .stream()
                .chatResponse()
                //.doFirst(()->GENERATE_STATUS.put(sessionId,true)) //生成开始时，设置标识
                .doFirst(()->stringRedisTemplate.opsForValue().set(generateKey,"true",5, TimeUnit.MINUTES))
               /*统一在doFinally处理
                .doOnError(throwable -> stringRedisTemplate.delete(generateKey)) //异常结束，删除标识
                .doOnComplete(()->stringRedisTemplate.delete(generateKey))//正常结束，删除标识*/
                .takeWhile(chatResponse ->
                    {   String status =stringRedisTemplate.opsForValue().get(generateKey);
                        return "true".equals(status);})//判断后续是否继续生成
                .map(chatResponse -> {
                    // 获取大模型的输出的内容
                    String text = chatResponse.getResult().getOutput().getText();
                    // 封装响应对象
                    return ChatEventVO.builder()
                            .eventData(text)
                            .eventType(ChatEventTypeEnum.DATA.getValue())
                            .build();
                })
                .concatWith(Flux.defer(()->{
                    // 通过请求id获取到参数列表，如果不为空，就将其追加到返回结果中
                    Map<String, Object> stringObjectMap = ToolResultHolder.get(requestId);
                    if (CollUtils.isNotEmpty(stringObjectMap)) {
                        ChatEventVO chatEventVO = ChatEventVO.builder()
                                .eventData(stringObjectMap)
                                .eventType(ChatEventTypeEnum.PARAM.getValue())
                                .build();
                        return Flux.just(chatEventVO);
                    }
                    // 为空时返回空 Flux
                    return Flux.empty();  // 👈 必须返回
                }))
                .concatWith(Flux.just(ChatEventVO.builder()  // 标记输出结束
                        .eventType(ChatEventTypeEnum.STOP.getValue())
                        .build()))
                .doFinally(signalType->{
                    //确保所有操作完成后再删除
                    ToolResultHolder.remove(requestId);
                    stringRedisTemplate.delete(generateKey);
                });

    }

    @Override
    public void stop(String sessionId) {
        String generateKey = "CHAT:GENERATE:" + sessionId;
        stringRedisTemplate.delete((generateKey));
    }

    /**
     * 获取对话id，规则：用户id_会话id
     *
     * @param sessionId 会话id
     * @return 对话id
     */
    static String getConversationId(String sessionId) {
        return UserContext.getUser() + "_" + sessionId;
    }
}
