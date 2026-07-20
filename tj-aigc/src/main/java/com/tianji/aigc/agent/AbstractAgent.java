package com.tianji.aigc.agent;

import cn.hutool.core.util.IdUtil;
import com.tianji.aigc.config.ToolResultHolder;
import com.tianji.aigc.constants.Constant;
import com.tianji.aigc.enums.ChatEventTypeEnum;
import com.tianji.aigc.service.ChatService;
import com.tianji.aigc.vo.ChatEventVO;
import com.tianji.common.utils.CollUtils;
import jakarta.annotation.Resource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.TimeUnit;

@Slf4j
// 将 AbstractAgent 声明为抽象类，延迟到子类实现
public abstract class AbstractAgent implements Agent {
    @Resource
    private ChatClient chatClient;
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    @Resource
    private ChatMemory chatMemory;


    @Override
    public Flux<ChatEventVO> processStream(String question, String sessionId) {
        //// 生成随机请求id
        String requestId = IdUtil.fastSimpleUUID();
        //会话id
        String conversationId = ChatService.getConversationId(sessionId);
        //停止会话key
        String generateKey = "CHAT:GENERATE:" + sessionId;

        // 大模型输出内容的缓存器，用于在输出中断后的数据存储
        StringBuilder outputBuilder = new StringBuilder();

        return this.chatClient.prompt()
                .system(promptSystem->promptSystem.text(this.systemMessage()).params(this.systemMessageParams()))
                .advisors(advisor->advisor.advisors(this.advisors()).params(this.advisorParams(sessionId, requestId)))
                .tools(this.tools())
                .toolContext(this.toolContext(sessionId,requestId))
                .user(question)
                .stream()
                .chatResponse()
                .doFirst(()->stringRedisTemplate.opsForValue().set(generateKey,"true",5, TimeUnit.MINUTES))
                .doOnCancel(() -> {
                    // 当输出被取消时，保存输出的内容到历史记录中
                    this.saveStopHistoryRecord(conversationId, outputBuilder.toString());
                })
                .takeWhile(chatResponse ->
                    {
                        String status =stringRedisTemplate.opsForValue().get(generateKey);
                        return "true".equals(status);
                    })//判断后续是否继续生成
                .map(chatResponse -> {
                    /**对于响应结果进行处理，如果是最后一条数据，就把此次消息id放到内存中
                     *主要用于存储消息数据到 redis中，可以根据消息di获取的请求id，再通过请求id就可以获取到参数列表了
                     *从而解决，在历史聊天记录中没有外参数的问题*/

                    // 获取大模型的输出的内容
                    String text = chatResponse.getResult().getOutput().getText();
                    outputBuilder.append(text);
                    //获取消息id
                    String messageId = chatResponse.getMetadata().getId();
                    //优化-只需要在最后结束，也就是结束原因为STOP时才需要将会话存储
                    String finishReason = chatResponse.getResult().getMetadata().getFinishReason();
                    if(finishReason.equals(Constant.STOP)){
                        //将消息id和请求id关联
                        ToolResultHolder.put(messageId,Constant.REQUEST_ID,requestId);
                    }

                    // 封装响应对象
                    return ChatEventVO.builder()
                            .eventData(text)
                            .eventType(ChatEventTypeEnum.DATA.getValue())
                            .build();
                })
                .concatWith(Flux.defer(()->{ //// ai生成文本后，调用的工具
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
    public String process(String question, String sessionId) {
        //// 生成随机请求id
        String requestId = IdUtil.fastSimpleUUID();
        String prompt = this.systemMessage();
        log.info("【DEBUG】Agent[{}] question=[{}] 实际使用的提示词: {}", this.getAgentType().getAgentName(), question, prompt);
        return this.chatClient.prompt()
                .system(promptSystem->promptSystem.text(prompt).params(this.systemMessageParams()))
                .advisors(advisor->advisor.advisors(this.advisors()).params(this.advisorParams(sessionId, requestId)))

                .tools(this.tools())
                .toolContext(this.toolContext(sessionId,requestId))
                .user(question)
                .call()
                .content();

    }

    /**
     * 保存停止输出的记录
     *
     * @param conversationId 会话id
     * @param content        大模型输出的内容
     */
    private void saveStopHistoryRecord(String conversationId, String content) {
        this.chatMemory.add(conversationId, new AssistantMessage(content));
    }

    @Override
    public void stop(String sessionId) {
        String generateKey = "CHAT:GENERATE:" + sessionId;
        stringRedisTemplate.delete((generateKey));
    }

    @Override
    public Map<String, Object> advisorParams(String sessionId, String requestId) {
        var conversationId = ChatService.getConversationId(sessionId);
        return Map.of(ChatMemory.CONVERSATION_ID, conversationId);
    }
}
