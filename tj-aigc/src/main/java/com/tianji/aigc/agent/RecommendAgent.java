package com.tianji.aigc.agent;

import com.tianji.aigc.config.SystemPromptConfig;
import com.tianji.aigc.constants.Constant;
import com.tianji.aigc.enums.AgentTypeEnum;
import com.tianji.aigc.tools.CourseTools;
import com.tianji.common.utils.UserContext;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

@Component
@RequiredArgsConstructor
public class RecommendAgent extends AbstractAgent{
    /**
     * 必须实现：systemMessage()、getAgentType()
     * 课程推荐智能体，需要：tools()-查询课程工具、toolContext()-上下文传递参数、advisors()-知识库，RAG增强
     * */

    private final SystemPromptConfig systemPromptConfig;
    private final CourseTools courseTools;
    private final VectorStore vectorStore;

    @Override
    public AgentTypeEnum getAgentType() {
        return AgentTypeEnum.RECOMMEND;
    }

    @Override
    public String systemMessage() {
        return this.systemPromptConfig.getRecommendAgentSystemMessage().get();
    }

    @Override
    public Object[] tools() {
        //自定义的查询课程工具类
        return new Object[]{courseTools};
    }

    @Override
    public Map<String, Object> toolContext(String sessionId, String requestId) {
        // 获取用户id
        var userId = UserContext.getUser();

        return Map.of( //通过工具上下文传递参数-ToolContext 内部存储结构就是 Map，所以用Map.of
                Constant.REQUEST_ID,requestId,
                Constant.USER_ID, userId);
    }

    @Override
    public List<Advisor> advisors() {
        //// 创建RAG增强
        QuestionAnswerAdvisor qaAdvisor = QuestionAnswerAdvisor.builder(vectorStore)
                .searchRequest(
                        SearchRequest.builder()
                                .similarityThreshold(0.6d) //设置条件相似度
                                .topK(6) //设置取结果中的条数
                                .build()
                ).build();

        return List.of(qaAdvisor);
    }
}
