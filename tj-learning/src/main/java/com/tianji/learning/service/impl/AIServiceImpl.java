package com.tianji.learning.service.impl;

import cn.hutool.core.util.StrUtil;
import com.tianji.api.client.aigc.AigcClient;
import com.tianji.common.utils.UserContext;
import com.tianji.learning.domain.dto.ReplyDTO;
import com.tianji.learning.domain.po.InteractionQuestion;
import com.tianji.learning.service.AIService;
import com.tianji.learning.service.IInteractionReplyService;
import lombok.RequiredArgsConstructor;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class AIServiceImpl implements AIService {

    @Value("${tj.ai.user-id:9999}")
    private Long aiUserId;
    private final AigcClient aigcClient;
    private final IInteractionReplyService iInteractionReplyService;

    /**
     * 异步自动回复学生提出的互动问题
     *
     * @param interactionQuestion 互动问题对象，包含问题的标题、描述和唯一标识等信息
     * <p>
     * 实现说明：
     * 1. 使用格式化字符串构建包含问题标题和描述的查询内容
     * 2. 调用AI文本生成接口获取专业回复
     * 3. 构造系统回复DTO对象，设置系统用户ID（9999）和问题关联信息
     * 4. 通过服务层持久化回复数据
     *
     * @Async 会开启一个新的线程，而用户上下文一般是存在线程变量（ThreadLocal）里的，异步线程默认拿不到主线程里的用户信息。
     */
    @Async
    @Override
    public void autoReply(InteractionQuestion interactionQuestion) {

        // 构建包含完整问题信息的查询模板（标题+描述）
        String question = StrUtil.format("""
                这是一个学生提出的问题，请以专业的角度进行回答，不要随意编造。
                标题：{} 。
                描述：{} 。""", interactionQuestion.getTitle(), interactionQuestion.getDescription());

        // 设置当前用户id
        UserContext.setUser(interactionQuestion.getUserId());
        // 调用AI文本生成服务获取专业回答
        String reply = this.aigcClient.chatText(question);
        // 构建系统自动回复数据对象
        ReplyDTO replyDTO = ReplyDTO.builder()
                .userId(aiUserId)  // 固定系统用户ID
                .content(reply)  // AI生成的回复内容
                .anonymity(false) //是否匿名提问
                .questionId(interactionQuestion.getId()) //互动问题id
                .isStudent(false) //标记是否是学生提交的回答
                .build();

        //新增回答或评论
        this.iInteractionReplyService.saveReply(replyDTO);
    }
}
