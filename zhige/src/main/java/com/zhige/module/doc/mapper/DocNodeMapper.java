package com.zhige.module.doc.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhige.module.doc.entity.DocNode;
import org.apache.ibatis.annotations.Mapper;

/**
 * 目录树节点数据访问接口，操作 `doc_node` 表。
 */
@Mapper
public interface DocNodeMapper extends BaseMapper<DocNode> {
}
