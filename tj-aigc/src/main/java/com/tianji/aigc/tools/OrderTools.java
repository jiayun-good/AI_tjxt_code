package com.tianji.aigc.tools;

import cn.hutool.core.convert.Convert;
import com.tianji.aigc.config.ToolResultHolder;
import com.tianji.aigc.constants.Constant;
import com.tianji.aigc.tools.result.PrePlaceOrder;
import com.tianji.api.client.trade.TradeClient;
import com.tianji.api.dto.trade.OrderConfirmVO;
import com.tianji.common.utils.UserContext;
import jakarta.annotation.Resource;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;
import java.util.stream.Collectors;

@Component
@RequiredArgsConstructor
public class OrderTools {
    @Resource
    private TradeClient tradeClient;

    /// /预下单接口-prePlaceOrder
    @Tool(description = Constant.Tools.PRE_PLACE_ORDER)
    public PrePlaceOrder prePlaceOrder(@ToolParam(description = Constant.ToolParams.COURSE_IDS)List<Number> ids,
                                       ToolContext toolContext){

        // 设置用户ID，用于身份验证，否在在Feign调用时会出现401错误
        UserContext.setUser(Convert.toLong(toolContext.getContext().get(Constant.USER_ID)));
        // 大模型传入的ids，可能是int类型，所以转化为long类型，再调用Feign
        OrderConfirmVO orderConfirmVO = this.tradeClient.prePlaceOrder(ids.stream()
                .map(id-> id.longValue())
                .collect(Collectors.toList())
        );

        return Optional.ofNullable(orderConfirmVO)
                .map(item->PrePlaceOrder.of(item))
                .map(prePlaceOrder->{
                    // 存储数据的字段名
                    String field = "prePlaceOrder";
                    // 存储的key
                    String requestId = toolContext.getContext().get(Constant.REQUEST_ID).toString();
                    ToolResultHolder.put(requestId,field,prePlaceOrder); //保存 Tool 执行后的结果，供系统后续使用
                    return prePlaceOrder;
                })
                .orElse(null);

    }
}
