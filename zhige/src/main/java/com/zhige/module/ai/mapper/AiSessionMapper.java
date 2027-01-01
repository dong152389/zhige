package com.zhige.module.ai.mapper;

import com.zhige.common.mybatis.core.mapper.BaseMapperX;
import com.zhige.module.ai.entity.AiSession;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 对话会话表 {@code ai_session} 的 MyBatis-Plus Mapper 接口。
 */
@Mapper
public interface AiSessionMapper extends BaseMapperX<AiSession> {
}
