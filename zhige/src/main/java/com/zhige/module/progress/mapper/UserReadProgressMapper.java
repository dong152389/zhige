package com.zhige.module.progress.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.zhige.module.progress.entity.UserReadProgress;
import org.apache.ibatis.annotations.Mapper;

/**
 * 用户阅读进度表 {@code user_read_progress} 的 MyBatis-Plus Mapper 接口。
 */
@Mapper
public interface UserReadProgressMapper extends BaseMapper<UserReadProgress> {
}
