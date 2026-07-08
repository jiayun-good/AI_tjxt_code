package com.tianji.aigc.tools;

import com.tianji.aigc.constants.Constant;
import com.tianji.aigc.tools.result.CourseInfo;
import com.tianji.api.client.course.CourseClient;
import jakarta.annotation.Resource;
import lombok.RequiredArgsConstructor;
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
    public CourseInfo queryCourseById(@ToolParam(description = Constant.ToolParams.COURSE_ID) Long courseId) {
        /*
        * Optional.ofNullable(courseId)
        * 如果 courseId 不为 null，就把这个值包在一个 Optional 容器里
        * 如果 courseId 为 null，就返回一个空的 Optional 容器
        * */
        return Optional.ofNullable(courseId)
                //// CourseInfo.of() 自定义的方法，将CourseBaseInfoDTO转换为CourseInfo对象
                //// this.courseClient.baseInfo(item,true) 获取课程基础信息，得到ourseBaseInfoDTO对象
                .map(item->CourseInfo.of(this.courseClient.baseInfo(item,true)))
                .orElse(null);

    }
}