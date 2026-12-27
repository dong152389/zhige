package com.zhige.module.file.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhige.module.file.entity.SysFile;
import org.apache.ibatis.annotations.Mapper;

/**
 * 系统文件元数据表 {@code sys_file} 的 MyBatis-Plus Mapper 接口。
 */
@Mapper
public interface SysFileMapper extends BaseMapper<SysFile> {
}
