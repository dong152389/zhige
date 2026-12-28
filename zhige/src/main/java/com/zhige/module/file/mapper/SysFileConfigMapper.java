package com.zhige.module.file.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhige.module.file.entity.SysFileConfig;
import org.apache.ibatis.annotations.Mapper;

/**
 * 文件存储配置表 {@code sys_file_config} 的 MyBatis-Plus 数据访问接口。
 */
@Mapper
public interface SysFileConfigMapper extends BaseMapper<SysFileConfig> {
}
