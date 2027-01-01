package com.zhige.module.ai.mapper;

import com.zhige.common.mybatis.core.mapper.BaseMapperX;
import com.zhige.module.ai.entity.AiMessage;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 对话消息表 {@code ai_message} 的 MyBatis-Plus Mapper 接口。
 */
@Mapper
public interface AiMessageMapper extends BaseMapperX<AiMessage> {
}
