package com.zhige.module.file.client.db;

import cn.hutool.core.collection.CollUtil;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.module.file.client.AbstractFileClient;
import com.zhige.module.file.client.FilePathUtils;
import com.zhige.module.file.entity.SysFileContent;
import com.zhige.module.file.enums.FileStorageEnum;
import com.zhige.module.file.mapper.SysFileContentMapper;
import lombok.extern.slf4j.Slf4j;

import java.util.Comparator;
import java.util.List;

/**
 * 基于 MySQL 数据库（{@code sys_file_content} 表）的文件存储客户端实现。
 */
@Slf4j
public class DbFileClient extends AbstractFileClient<DbFileClientConfig> {

    private final SysFileContentMapper sysFileContentMapper;

    /**
     * 构造数据库文件存储客户端实例。
     *
     * @param id                   文件存储配置 ID
     * @param config               数据库存储配置
     * @param sysFileContentMapper 数据库文件内容表 Mapper
     */
    public DbFileClient(Long id, DbFileClientConfig config, SysFileContentMapper sysFileContentMapper) {
        super(id, config);
        this.sysFileContentMapper = sysFileContentMapper;
    }

    /**
     * 数据库客户端依赖构造器注入的 Mapper，无需额外初始化操作。
     */
    @Override
    protected void doInit() {
        // 无需额外初始化
    }

    /**
     * 返回数据库存储器类型代码。
     *
     * @return 固定返回 {@code DB}
     */
    @Override
    public String getStorageType() {
        return FileStorageEnum.DB.getCode();
    }

    /**
     * 将文件二进制内容写入 {@code sys_file_content} 表并返回访问 URL。
     *
     * @param content 文件字节内容
     * @param path    文件相对路径
     * @param type    文件 MIME 类型
     * @return 对外访问 URL
     */
    @Override
    public String upload(byte[] content, String path, String type) {
        String safePath = FilePathUtils.validatePath(path);
        SysFileContent record = SysFileContent.builder()
                .configId(getId())
                .path(safePath)
                .content(content)
                .build();
        sysFileContentMapper.insert(record);
        return formatFileUrl(config.getDomain(), safePath);
    }

    /**
     * 从 {@code sys_file_content} 表中删除指定配置与路径对应的文件内容记录。
     *
     * @param path 文件相对路径
     */
    @Override
    public void delete(String path) {
        String safePath = FilePathUtils.validatePath(path);
        sysFileContentMapper.delete(new LambdaQueryWrapperX<SysFileContent>()
                .eq(SysFileContent::getConfigId, getId())
                .eq(SysFileContent::getPath, safePath));
    }

    /**
     * 读取指定配置与路径对应的最新文件二进制内容；不存在时返回 {@code null}。
     *
     * @param path 文件相对路径
     * @return 文件字节数组，不存在时返回 {@code null}
     */
    @Override
    public byte[] getContent(String path) {
        String safePath = FilePathUtils.validatePath(path);
        List<SysFileContent> list = sysFileContentMapper.selectList(new LambdaQueryWrapperX<SysFileContent>()
                .eq(SysFileContent::getConfigId, getId())
                .eq(SysFileContent::getPath, safePath));
        if (CollUtil.isEmpty(list)) {
            return null;
        }
        list.sort(Comparator.comparing(SysFileContent::getId));
        return CollUtil.getLast(list).getContent();
    }
}
