package com.zhige.module.doc.mapper;

import com.zhige.common.mybatis.core.mapper.BaseMapperX;
import com.zhige.module.doc.entity.DocContent;
import org.apache.ibatis.annotations.Mapper;

/**
 * 文档正文内容数据访问接口，操作 `doc_content` 表。
 */
@Mapper
public interface DocContentMapper extends BaseMapperX<DocContent> {
}
