package com.zhige.module.ai.mapper;

import com.zhige.common.mybatis.core.mapper.BaseMapperX;
import com.zhige.module.ai.entity.AiUsageLog;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI Token 用量明细表 {@code ai_usage_log} 的 MyBatis-Plus Mapper 接口。
 */
@Mapper
public interface AiUsageLogMapper extends BaseMapperX<AiUsageLog> {
}
