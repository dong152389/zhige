package com.zhige.module.ai.mapper;

import com.zhige.common.mybatis.core.mapper.BaseMapperX;
import com.zhige.module.ai.entity.AiDocIndexStatus;
import org.apache.ibatis.annotations.Mapper;

/**
 * AI 文档向量索引状态表 {@code ai_doc_index_status} 的 MyBatis-Plus Mapper 接口。
 */
@Mapper
public interface AiDocIndexStatusMapper extends BaseMapperX<AiDocIndexStatus> {
}
