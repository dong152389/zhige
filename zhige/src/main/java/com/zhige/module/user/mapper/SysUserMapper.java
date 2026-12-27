package com.zhige.module.user.mapper;

import com.zhige.common.mybatis.core.mapper.BaseMapperX;
import com.zhige.module.user.entity.SysUser;
import org.apache.ibatis.annotations.Mapper;

/**
 * 系统用户表（{@code sys_user}）MyBatis-Plus 数据访问接口。
 */
@Mapper
public interface SysUserMapper extends BaseMapperX<SysUser> {
}
