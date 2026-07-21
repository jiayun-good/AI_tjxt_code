package com.tianji.aigc.config;

import com.tianji.aigc.advisor.RecordOptimizationAdvisor;
import com.tianji.aigc.memory.MyChatMemoryRepository;
import com.tianji.aigc.memory.RedisChatMemoryRepository;
import com.tianji.aigc.tools.CourseTools;
import com.tianji.aigc.tools.OrderTools;
import com.tianji.aigc.tools.result.PrePlaceOrder;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.memory.ChatMemoryRepository;
import org.springframework.ai.chat.memory.MessageWindowChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

@Configuration
public class SpringAIConfig {

    @Value("${tj.ai.memory.max:100}")
     private Integer maxMessages;

    /**
     * 配置 ChatClient-创建一个“大模型客户端对象”
     * 在SpringAIConfig中不通过ChatClient.Builder构建ChatClient对象，而是通过注入ChatModel的方式，来创建不同的ChatClient对象。
     */
    @Bean
    public ChatClient chatClient(//ChatClient.Builder chatClientBuilder,
                                 @Qualifier("dashscopeChatModel") ChatModel dashScopeChatModel,
                                 Advisor loggerAdvisor,// 日志记录器
                                 Advisor messageChatMemoryAdvisor, //对话记忆
                                 Advisor recordOptimizationAdvisor // 记录优化
                                 //CourseTools courseTools, // 课程工具
                                 //OrderTools orderTools // 预下单工具
                                 ) {
        /**
         * 给这个 ChatClient 挂载一些“拦截器/增强器”
         * */
        return ChatClient.builder(dashScopeChatModel)
                .defaultAdvisors(loggerAdvisor,messageChatMemoryAdvisor,recordOptimizationAdvisor) //添加 Advisor 功能增强
                //.defaultTools(courseTools,orderTools) 让每个 Agent 自己声明所需工具，不再所有智能体都用了
                .build();
    }

    /**
     *openAi Bean
     *  */
    @Bean
    public ChatClient openAiChatClient(@Qualifier("openAiChatModel") ChatModel openAiChatModel,
                                       Advisor loggerAdvisor  // 日志记录器
    ) {
        return ChatClient.builder(openAiChatModel)
                .defaultAdvisors(loggerAdvisor)
                .build();
    }

    /**
     * 日志记录器
     */
    @Bean
    public Advisor loggerAdvisor() {
        return new SimpleLoggerAdvisor();
    }

    /**
     * 优化对话历史记录
     */
    @Bean
    public Advisor recordOptimizationAdvisor(MyChatMemoryRepository myChatMemoryRepository) {
        return new RecordOptimizationAdvisor(myChatMemoryRepository);
    }
    // 步骤1：首先创建（没有依赖）
    @Bean
    public RedisChatMemoryRepository chatMemoryRepository(){
        return new RedisChatMemoryRepository(); // ← 第一步执行
    }

    // 步骤2：然后创建（依赖步骤1的产物）
    /**
     * 自动管理对话记忆，超出限制时自动删除旧消息。
     * */
    @Bean
    public ChatMemory chatMemory(ChatMemoryRepository chatMemoryRepository){
        // chatMemoryRepository 是步骤1创建的
        return MessageWindowChatMemory.builder()
                .chatMemoryRepository(chatMemoryRepository) // ← 第二步执行
                .maxMessages(this.maxMessages) // 最多保存 100 条对话, 如果超出的话，会自动删除最旧的对话
                .build();
    }

    // 步骤3：最后创建（依赖步骤2的产物）
    /**
     * 自动处理对话记忆
     * 基于Redis的会话记忆，聊天记忆整合到message列表中实现多轮对话////////////////////看。mjl
    * */
    @Bean
    public Advisor messageChatMemoryAdvisor(ChatMemory chatMemory) {
        // 创建基于 chatMemory 的 Advisor 对象
        return MessageChatMemoryAdvisor.builder(chatMemory).build();
    }
}
