package com.tianji.aigc.service.impl;

import cn.hutool.core.date.DateUtil;
import cn.hutool.core.util.IdUtil;
import com.tianji.aigc.config.SystemPromptConfig;
import com.tianji.aigc.config.ToolResultHolder;
import com.tianji.aigc.constants.Constant;
import com.tianji.aigc.enums.ChatEventTypeEnum;
import com.tianji.aigc.service.ChatService;
import com.tianji.aigc.service.ChatSessionService;
import com.tianji.aigc.vo.ChatEventVO;
import com.tianji.common.utils.CollUtils;
import com.tianji.common.utils.UserContext;
import jakarta.annotation.Resource;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;

@Slf4j
@Service
@RequiredArgsConstructor
@ConditionalOnProperty(
        prefix = "tj.ai",
        name = "chat-type",
        havingValue = "ENHANCE"
)
public class ChatServiceImpl implements ChatService {

    private final ChatClient chatClient;
    private final ChatClient openAiChatClient;
    /*//并发包的线程安全的 HashMap
    private static final Map<String,Boolean> GENERATE_STATUS = new ConcurrentHashMap<>();*/
    @Resource
    private StringRedisTemplate stringRedisTemplate;
    private final VectorStore vectorStore;

    private final SystemPromptConfig systemPromptConfig;
    private final ChatSessionService chatSessionService;
    private final ChatMemory chatMemory;

    @Override
    public Flux<ChatEventVO> chat(String question, String sessionId) {
        //获取会话id（userId_对话id）
        String conversationId = ChatService.getConversationId(sessionId);
        // 大模型输出内容的缓存器，用于在输出中断后的数据存储
        StringBuilder outputBuilder = new StringBuilder();

        //停止会话key
        String generateKey = "CHAT:GENERATE:" + sessionId;
        // 生成随机请求id
        var requestId = IdUtil.fastSimpleUUID();
        // 获取用户id
        var userId = UserContext.getUser();

        // 异步更新会话信息
        this.chatSessionService.update(sessionId, question, userId);

        //// 创建RAG增强
        QuestionAnswerAdvisor qaAdvisor = QuestionAnswerAdvisor.builder(vectorStore)
                .searchRequest(
                        SearchRequest.builder()
                                .similarityThreshold(0.6d) //设置条件相似度
                                .topK(6) //设置取结果中的条数
                                .build()
                ).build();

        return this.chatClient.prompt()
                .system(promptSystem -> promptSystem
                        .text(this.systemPromptConfig.getChatSystemMessage().get()) // 设置系统提示语
                        .param("now", DateUtil.now()) // 设置当前时间的参数
                )
                .advisors(advisor -> advisor
                        .advisors(qaAdvisor) // 设置RAG增强
                        .param(ChatMemory.CONVERSATION_ID, conversationId))
                .toolContext(Map.of( //通过工具上下文传递参数-ToolContext 内部存储结构就是 Map，所以用Map.of
                        Constant.REQUEST_ID,requestId,
                        Constant.USER_ID, userId))
                .user(question)
                .stream()
                .chatResponse()
                //.doFirst(()->GENERATE_STATUS.put(sessionId,true)) //生成开始时，设置标识
                .doFirst(()->stringRedisTemplate.opsForValue().set(generateKey,"true",5, TimeUnit.MINUTES))
               /*统一在doFinally处理
                .doOnError(throwable -> stringRedisTemplate.delete(generateKey)) //异常结束，删除标识
                .doOnComplete(()->stringRedisTemplate.delete(generateKey))//正常结束，删除标识*/
                .doOnCancel(() -> {
                    // 当输出被取消时，保存输出的内容到历史记录中
                    this.saveStopHistoryRecord(conversationId, outputBuilder.toString());
                })
                .takeWhile(chatResponse ->
                    {   String status =stringRedisTemplate.opsForValue().get(generateKey);
                        return "true".equals(status);})//判断后续是否继续生成
                .map(chatResponse -> {
                     /**对于响应结果进行处理，如果是最后一条数据，就把此次消息id放到内存中
                      *主要用于存储消息数据到 redis中，可以根据消息di获取的请求id，再通过请求id就可以获取到参数列表了
                      *从而解决，在历史聊天记录中没有外参数的问题*/


                    // 获取大模型的输出的内容
                    String text = chatResponse.getResult().getOutput().getText();
                    // 追加到输出内容中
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

    /**
     * 文本聊天接口
     * */
    @Override
    public String chatText(String question) {
        return this.openAiChatClient.prompt()
                .system(promptSystem -> promptSystem.text(this.systemPromptConfig.getTextSystemMessage().get()))
                .user(question)
                .call()
                .content();
    }


}
