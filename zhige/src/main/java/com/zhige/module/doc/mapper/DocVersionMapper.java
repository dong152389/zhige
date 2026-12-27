package com.zhige.module.doc.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhige.module.doc.entity.DocVersion;
import org.apache.ibatis.annotations.Mapper;

/**
 * 文档历史版本快照数据访问接口，操作 `doc_version` 表。
 */
@Mapper
public interface DocVersionMapper extends BaseMapper<DocVersion> {
}
