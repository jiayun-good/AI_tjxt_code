package com.tianji.aigc.service.impl;

import cn.hutool.core.bean.BeanUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.date.LocalDateTimeUtil;
import cn.hutool.core.util.IdUtil;
import cn.hutool.core.util.RandomUtil;
import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.extension.conditions.query.QueryChainWrapper;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import com.tianji.aigc.config.SessionProperties;
import com.tianji.aigc.entity.ChatSession;
import com.tianji.aigc.enums.MessageTypeEnum;
import com.tianji.aigc.mapper.ChatSessionMapper;
import com.tianji.aigc.memory.MyAssistantMessage;
import com.tianji.aigc.service.ChatService;
import com.tianji.aigc.service.ChatSessionService;
import com.tianji.aigc.vo.ChatSessionVO;
import com.tianji.aigc.vo.MessageVO;
import com.tianji.aigc.vo.SessionVO;
import com.tianji.common.utils.UserContext;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
@RequiredArgsConstructor

public class ChatSessionServiceImpl extends ServiceImpl<ChatSessionMapper, ChatSession> implements ChatSessionService {

    private final SessionProperties sessionProperties;

    @Override
    public SessionVO createSession(Integer num) {
        SessionVO sessionVO = BeanUtil.toBean(sessionProperties, SessionVO.class);
        //只取随机3项问题
        sessionVO.setExamples(RandomUtil.randomEleList(sessionProperties.getExamples(),3));
        // 随机生成sessionId
        sessionVO.setSessionId(IdUtil.fastSimpleUUID());
        //设置会话id和用户id
        ChatSession chatSession = ChatSession.builder()
                .sessionId(sessionVO.getSessionId())
                .userId(UserContext.getUser())
                .build();
        save(chatSession);
        return sessionVO;
    }

    @Override
    public List<SessionVO.Example> hotExamples(Integer num) {

        return RandomUtil.randomEleList(sessionProperties.getExamples(), num);

    }

    private final ChatMemory chatMemory;
    //查询单个历史对话详情
    @Override
    public List<MessageVO> queryBySessionId(String sessionId) {
        // 根据会话ID获取对话ID
        String conversationId = ChatService.getConversationId(sessionId);
        // 从Redis中获取历史消息
        List<Message> messages = this.chatMemory.get(conversationId);
        // 过滤并转换消息列表
        List<MessageVO> messageVOList  = messages.stream()
                .filter(item -> item.getMessageType() == MessageType.ASSISTANT || item.getMessageType() == MessageType.USER)
                .map(item -> {
                    if(item instanceof MyAssistantMessage){
                        //消息列表中确实存入了 MyAssistantMessage 对象时-所有ai回复都是MyAssistantMessage
                        MessageVO vo = new MessageVO();
                        vo.setContent(item.getText());
                        vo.setType(MessageTypeEnum.valueOf(item.getMessageType().name()));//type = MessageTypeEnum.ASSISTANT
                        vo.setParams(((MyAssistantMessage) item).getParams()); //如果是
                        return vo;
                    }
                    MessageVO vo = new MessageVO();
                    vo.setContent(item.getText());
                    vo.setType(MessageTypeEnum.valueOf(item.getMessageType().name()));//type = MessageTypeEnum.ASSISTANT
                    return vo;
                }).collect(Collectors.toList());


        return messageVOList;
    }

    @Async
    @Override
    public void update(String sessionId, String title, Long userId) {
        // 查询符合条件的聊天会话列表
        List<ChatSession> list = super.lambdaQuery()
                .eq(ChatSession::getSessionId, sessionId)
                .eq(ChatSession::getUserId, userId)
                .list();

        // 如果列表为空，直接返回，无需进一步处理
        if (CollUtil.isEmpty(list)) {
            return;
        }
        // 获取列表中的第一个聊天会话实例
        ChatSession chatSession = list.get(0);
        // 如果聊天会话的标题为空，并且新标题不为空，则更新标题
        if (StrUtil.isEmpty(chatSession.getTitle()) && !StrUtil.isEmpty(title)) {
            chatSession.setTitle(StrUtil.sub(title, 0, 100));
        }
        // 设置更新字段为updateTime为当前时间
        chatSession.setUpdateTime(LocalDateTimeUtil.now());
        // 更新数据库中的聊天会话信息
        super.updateById(chatSession);


    }

    @Override
    public Map<String, List<ChatSessionVO>> queryHistorySession() {

        // 查询历史会话，限制返回30条
        List<ChatSession> list = super.query()
                .eq("user_id", UserContext.getUser())
                .isNotNull("title")
                .orderByDesc("update_time")
                .last("LIMIT 30")
                .list();
        //为空处理
        Long userId = UserContext.getUser();
        if (CollUtil.isEmpty(list)) {
            log.info("No chat sessions found for user: {}", userId);
            return Map.of();
        }

        // 转换为 ChatSessionVO 列表
        List<ChatSessionVO> ChatSessionVOList = list.stream().map(item -> {
            ChatSessionVO chatSessionVO = new ChatSessionVO();
            chatSessionVO.setSessionId(item.getSessionId());
            chatSessionVO.setTitle(item.getTitle());
            chatSessionVO.setUpdateTime(item.getUpdateTime());
            return chatSessionVO;
        }).toList();

        final var TODAY = "当天";
        final var LAST_30_DAYS = "最近30天";
        final var LAST_YEAR = "最近1年";
        final var MORE_THAN_YEAR = "1年以上";
        // 当前时间
        var now = LocalDateTime.now().toLocalDate();
        // 按照更新时间分组
        Map<String, List<ChatSessionVO>> groupedMap = ChatSessionVOList.stream()
                .collect(Collectors.groupingBy(vo -> {
                    // 计算两个日期间隔天数
                    long daysBetween = ChronoUnit.DAYS.between(
                            vo.getUpdateTime().toLocalDate(), now
                    );
                    if (daysBetween == 0) {
                        return TODAY;
                    } else if (daysBetween <= 30) {
                        return LAST_30_DAYS;
                    } else if (daysBetween <= 365) {
                        return LAST_YEAR;
                    } else {
                        return MORE_THAN_YEAR;
                    }
                }));

        return groupedMap;
    }

    @Override
    public void deleteHistorySession(String sessionId) {
        //删数据库数据
        QueryChainWrapper<ChatSession> queryWrapper = super.query()
                .eq("session_id", sessionId)
                .eq("user_id", UserContext.getUser());
        super.remove(queryWrapper);
        //删redis数据
        String conversationId = ChatService.getConversationId(sessionId);
        this.chatMemory.clear(conversationId);
    }

    @Override
    public void updateTitle(String sessionId, String title) {
        //更新数据库
        super.update()
                .set("title",title)
                .eq("session_id", sessionId)
                .eq("user_id", UserContext.getUser())
                .update();
    }


}
