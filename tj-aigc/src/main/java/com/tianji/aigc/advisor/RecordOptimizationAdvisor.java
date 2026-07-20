package com.tianji.aigc.advisor;

import com.tianji.aigc.enums.AgentTypeEnum;
import com.tianji.aigc.memory.MyChatMemoryRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.client.advisor.api.AdvisorChain;
import org.springframework.ai.chat.client.advisor.api.BaseAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatResponse;

/**
 * 记录优化
 * 每轮模型调用结束，都会执行一次after
 */
@RequiredArgsConstructor
public class RecordOptimizationAdvisor implements BaseAdvisor {
    private final MyChatMemoryRepository myChatMemoryRepository;
//    public RecordOptimizationAdvisor (MyChatMemoryRepository myChatMemoryRepository){
//        this.myChatMemoryRepository = myChatMemoryRepository;
//    }
    @Override
    public ChatClientRequest before(ChatClientRequest chatClientRequest, AdvisorChain advisorChain) {
        return chatClientRequest;
    }

    @Override
    public ChatClientResponse after(ChatClientResponse chatClientResponse, AdvisorChain advisorChain) {
        //大模型完整响应对象
        ChatResponse chatResponse = chatClientResponse.chatResponse();
        //获取 AI 真正返回的文本内容-如果符合，会直接返回Buy 这种
        String text = chatResponse.getResult().getOutput().getText();
        //判断内容是否是智能体的名称，如果是，优化记录，否则无需优化
        AgentTypeEnum agentTypeEnum = AgentTypeEnum.agentNameOf(text);
        if(agentTypeEnum != null){
            //说明符合，是智能体的名称
            //从当前 ChatClientResponse 的上下文(Context)中获取会话 ID（conversationId）
            String conversationId = chatClientResponse.context().get(ChatMemory.CONVERSATION_ID).toString();
            this.myChatMemoryRepository.optimization(conversationId);//直接操作redis
        }
        return chatClientResponse;
    }

    /**
    * 设置 Advisor 的执行优先级（顺序）
     * 数字越小 → 越先执行
    * */
    @Override
    public int getOrder() {
        return Advisor.DEFAULT_CHAT_MEMORY_PRECEDENCE_ORDER - 100;
    }
}
