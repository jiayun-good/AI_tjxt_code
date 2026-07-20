package com.tianji.aigc.agent;

import com.tianji.aigc.config.SystemPromptConfig;
import com.tianji.aigc.enums.AgentTypeEnum;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 路由智能体
 */
@Component
@RequiredArgsConstructor
public class RouteAgent extends AbstractAgent {
    /**必须实现
     * systemMessage()（每个 Agent 的 Prompt 不同）、getAgentType()（标识 Agent 类型）
     * */

    private final SystemPromptConfig systemPromptConfig;

    /**
     * 智能体类型
     * */
    @Override
    public AgentTypeEnum getAgentType() {
        return AgentTypeEnum.ROUTE;
    }

    /**
     * 获取当前 Agent 的系统提示词
     * */
    @Override
    public String systemMessage() {
        return this.systemPromptConfig.getRouteAgentSystemMessage().get();
    }
}
