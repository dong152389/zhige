package com.zhige.module.doc.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhige.module.doc.entity.DocContent;
import org.apache.ibatis.annotations.Mapper;

/**
 * 文档正文内容数据访问接口，操作 `doc_content` 表。
 */
@Mapper
public interface DocContentMapper extends BaseMapper<DocContent> {
}
