package com.tianji.aigc.service.impl;

import cn.hutool.extra.spring.SpringUtil;
import com.tianji.aigc.agent.Agent;
import com.tianji.aigc.enums.AgentTypeEnum;
import com.tianji.aigc.enums.ChatEventTypeEnum;
import com.tianji.aigc.service.ChatService;
import com.tianji.aigc.service.ChatSessionService;
import com.tianji.aigc.vo.ChatEventVO;
import com.tianji.common.utils.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;

import java.util.Map;

@Service
@RequiredArgsConstructor
@ConditionalOnProperty(prefix = "tj.ai", name = "chat-type", havingValue = "ROUTE")
public class AgentServiceImpl implements ChatService {
    private final ChatSessionService chatSessionService;
    @Override
    public Flux<ChatEventVO> chat(String question, String sessionId) {
        //先用路由智能体查询结果
        Agent routeAgent = this.findAgentByType(AgentTypeEnum.ROUTE);
        String process = routeAgent.process(question, sessionId);
        ///判断这个问题应该交给哪个 Agent
        Agent agentByType = this.findAgentByType(AgentTypeEnum.agentNameOf(process));
        if(agentByType ==null){
            // 找不到对应的智能体，直接返回结果
            /**
             1001 = AI说话（文本）
             1003 = AI调用业务能力后的结果
             1002 = AI说完了
             */
            ChatEventVO chatEventVO = new ChatEventVO();
            chatEventVO.setEventData(process);
            chatEventVO.setEventType(ChatEventTypeEnum.DATA.getValue()); //1001

            return Flux.just(chatEventVO);
        }
        Long userId = UserContext.getUser();
        //能获取到对应智能体-查询问题后，流式返回结果
        return agentByType.processStream(question, sessionId)
                .doFinally(signalType -> {
                    // 对话结束（无论正常/取消/异常），异步以首条提问作为标题
                    // update 内部有"标题为空才写"的守卫，因此仅在首次对话生效
                    chatSessionService.update(sessionId, question, userId);
                });
    }

    @Override
    public void stop(String sessionId) {
        this.findAgentByType(AgentTypeEnum.ROUTE).stop(sessionId);
    }

    @Override
    public String chatText(String question) {
        return "";
    }

    /**
     * 根据智能体类型，拿到智能体bean
     * */
    public Agent findAgentByType(AgentTypeEnum agentTypeEnum){
        if (agentTypeEnum == null){
            return null;
        }
        //获取所有实现了 Agent 接口的 Bean
        Map<String, Agent> beansOfType = SpringUtil.getBeansOfType(Agent.class);
        for (Agent value : beansOfType.values()) {
            if (value.getAgentType() == agentTypeEnum){
                return value;
            }
        }
        return null;
    }
}
