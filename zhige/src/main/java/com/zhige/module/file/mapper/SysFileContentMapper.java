package com.zhige.module.file.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhige.module.file.entity.SysFileContent;
import org.apache.ibatis.annotations.Mapper;

/**
 * 数据库文件二进制内容表 {@code sys_file_content} 的 MyBatis-Plus 数据访问接口。
 */
@Mapper
public interface SysFileContentMapper extends BaseMapper<SysFileContent> {
}
