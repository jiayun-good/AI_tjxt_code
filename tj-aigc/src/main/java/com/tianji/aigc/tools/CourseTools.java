package com.tianji.aigc.tools;

import com.tianji.aigc.config.ToolResultHolder;
import com.tianji.aigc.constants.Constant;
import com.tianji.aigc.tools.result.CourseInfo;
import com.tianji.api.client.course.CourseClient;
import jakarta.annotation.Resource;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.Optional;

@Component
@RequiredArgsConstructor
public class CourseTools {
    @Resource
    private CourseClient courseClient;

    /**
     * 根据课程id查询课程信息
     *
     * @param courseId 课程id
     * @return 课程信息
     */
    @Tool(description = Constant.Tools.QUERY_COURSE_BY_ID)
    public CourseInfo queryCourseById(@ToolParam(description = Constant.ToolParams.COURSE_ID) Long courseId
            , ToolContext toolContext) {
        //toolContext.getContext() 返回的是一个上下文 Map 对象

        /*
        * Optional.ofNullable(courseId)
        * 如果 courseId 不为 null，就把这个值包在一个 Optional 容器里
        * 如果 courseId 为 null，就返回一个空的 Optional 容器
        * */
        return Optional.ofNullable(courseId)
                //// this.courseClient.baseInfo(item,true) 获取课程基础信息，得到ourseBaseInfoDTO对象
                .map(item->this.courseClient.baseInfo(item,true))
                //// CourseInfo.of() 自定义的方法，将CourseBaseInfoDTO转换为CourseInfo对象
                .map(item->{
                    CourseInfo courseInfo = CourseInfo.of(item);
                    // 存储数据的字段名
                    String field = "courseInfo_" + courseId; //"ourseInfo_158990566108443033"
                    // 存储的key
                    String requestId = toolContext.getContext().get(Constant.REQUEST_ID).toString();
                    ////把查询到的课程信息存入MAP，供其他工具使用-因为工具被 AI 调用后返回结果给 AI，但其他工具看不到
                    ToolResultHolder.put(requestId,field,courseInfo);
                    return courseInfo;
                })
                .orElse(null); //取值

    }
}