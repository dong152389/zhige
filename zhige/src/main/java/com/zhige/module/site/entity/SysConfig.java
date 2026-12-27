package com.zhige.module.site.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * 系统键值配置实体，对应数据库 {@code sys_config} 表。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@TableName("sys_config")
public class SysConfig {

    @TableId(value = "config_key", type = IdType.INPUT)
    private String configKey;

    @TableField("config_value")
    private String configValue;

    private String description;

    @TableField("updated_at")
    private LocalDateTime updatedAt;
}
