package com.zhige.module.file.service;

import cn.hutool.core.util.StrUtil;
import com.baomidou.mybatisplus.core.conditions.update.LambdaUpdateWrapper;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.module.file.client.FileClient;
import com.zhige.module.file.client.FileClientConfig;
import com.zhige.module.file.client.FileClientFactory;
import com.zhige.module.file.dto.FileConfigSaveRequest;
import com.zhige.module.file.entity.SysFileConfig;
import com.zhige.module.file.enums.FileStorageEnum;
import com.zhige.module.file.mapper.SysFileConfigMapper;
import com.zhige.module.file.vo.FileConfigTestVO;
import com.zhige.module.file.vo.FileConfigVO;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validator;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.DeserializationFeature;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 文件存储配置业务服务，负责多套存储方案的增删改、主配置切换、连通性测试及动态客户端缓存路由。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class FileConfigService {

    private static final DateTimeFormatter TEST_MONTH_FORMATTER = DateTimeFormatter.ofPattern("yyyy/MM");
    private static final DateTimeFormatter TEST_TIMESTAMP_FORMATTER = DateTimeFormatter.ofPattern("yyyyMMddHHmmss");

    /**
     * 1x1 像素透明 PNG 测试图片字节数据，用于验证配置上传与访问链路。
     */
    private static final byte[] TEST_PNG_BYTES = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg=="
    );

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder()
            .disable(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
            .build();

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final SysFileConfigMapper sysFileConfigMapper;
    private final FileClientFactory fileClientFactory;
    private final Validator validator;

    /**
     * 当前生效主配置 ID 缓存，写入/切换主配置时立即失效以保证热生效。
     */
    private volatile Long cachedMasterConfigId;

    /**
     * 查询全部文件存储配置列表，按主配置优先与创建时间升序排列。
     *
     * @return 文件存储配置视图列表
     */
    public List<FileConfigVO> listFileConfigs() {
        List<SysFileConfig> entities = sysFileConfigMapper.selectList(new LambdaQueryWrapperX<SysFileConfig>()
                .orderByDesc(SysFileConfig::getMaster)
                .orderByAsc(SysFileConfig::getId));
        return entities.stream().map(this::toVO).toList();
    }

    /**
     * 按 ID 查询单个文件存储配置详情。
     *
     * @param id 配置主键 ID
     * @return 文件存储配置视图对象
     * @throws BizException 当配置不存在时抛出
     */
    public FileConfigVO getFileConfig(Long id) {
        return toVO(requireConfig(id));
    }

    /**
     * 创建新的文件存储配置；若系统当前尚无任何主配置，则自动将其设为主配置。
     *
     * @param request 新增存储配置请求参数
     * @return 创建完成的配置视图对象
     * @throws BizException 当存储器类型非法或具体配置参数校验不通过时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public FileConfigVO createFileConfig(FileConfigSaveRequest request) {
        FileStorageEnum storageEnum = requireStorageEnum(request.getStorage());
        FileClientConfig parsedConfig = parseAndValidateConfig(storageEnum, request.getConfig());
        String configJson = serializeConfig(parsedConfig);

        Long masterCount = sysFileConfigMapper.selectCount(new LambdaQueryWrapperX<SysFileConfig>()
                .eq(SysFileConfig::getMaster, true));
        boolean shouldBeMaster = masterCount == null || masterCount == 0L;

        SysFileConfig entity = SysFileConfig.builder()
                .name(StrUtil.trim(request.getName()))
                .storage(storageEnum.getStorage())
                .remark(StrUtil.trimToEmpty(request.getRemark()))
                .master(shouldBeMaster)
                .configJson(configJson)
                .build();
        sysFileConfigMapper.insert(entity);

        if (shouldBeMaster) {
            invalidateMasterCache();
        }
        log.info("新增文件存储配置成功：id={}, name={}, storage={}, master={}",
                entity.getId(), entity.getName(), storageEnum.getCode(), shouldBeMaster);
        return toVO(requireConfig(entity.getId()));
    }

    /**
     * 更新已有文件存储配置的名称、备注与存储器参数（不允许变更存储器类型），并立即清理对应客户端缓存实现热生效。
     *
     * @param id      目标配置主键 ID
     * @param request 更新存储配置请求参数
     * @return 更新后的配置视图对象
     * @throws BizException 当配置不存在或参数校验失败时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public FileConfigVO updateFileConfig(Long id, FileConfigSaveRequest request) {
        SysFileConfig existing = requireConfig(id);
        FileStorageEnum storageEnum = requireStorageEnum(existing.getStorage());
        FileClientConfig parsedConfig = parseAndValidateConfig(storageEnum, request.getConfig());
        String configJson = serializeConfig(parsedConfig);

        SysFileConfig update = new SysFileConfig();
        update.setId(existing.getId());
        update.setName(StrUtil.trim(request.getName()));
        update.setRemark(StrUtil.trimToEmpty(request.getRemark()));
        update.setConfigJson(configJson);
        sysFileConfigMapper.updateById(update);

        fileClientFactory.removeFileClient(existing.getId());
        if (Boolean.TRUE.equals(existing.getMaster())) {
            invalidateMasterCache();
        }
        log.info("更新文件存储配置成功并已刷新缓存：id={}, name={}, storage={}",
                existing.getId(), update.getName(), storageEnum.getCode());
        return toVO(requireConfig(existing.getId()));
    }

    /**
     * 将指定配置切换为全局主文件存储配置，并立即刷新主配置缓存。
     *
     * @param id 目标配置主键 ID
     * @throws BizException 当配置不存在时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public void updateFileConfigMaster(Long id) {
        SysFileConfig target = requireConfig(id);
        sysFileConfigMapper.update(null, new LambdaUpdateWrapper<SysFileConfig>()
                .set(SysFileConfig::getMaster, false)
                .eq(SysFileConfig::getMaster, true));
        SysFileConfig update = new SysFileConfig();
        update.setId(target.getId());
        update.setMaster(true);
        sysFileConfigMapper.updateById(update);

        invalidateMasterCache();
        log.info("已切换主文件存储配置：id={}, name={}, storage={}",
                target.getId(), target.getName(), target.getStorage());
    }

    /**
     * 删除指定非主文件存储配置并释放其已缓存的客户端资源。
     *
     * @param id 目标配置主键 ID
     * @throws BizException 当配置不存在或当前为主配置时抛出
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteFileConfig(Long id) {
        SysFileConfig existing = requireConfig(id);
        if (Boolean.TRUE.equals(existing.getMaster())) {
            throw new BizException(ErrorCodeConstants.FILE_CONFIG_DELETE_FAIL_MASTER);
        }
        sysFileConfigMapper.deleteById(id);
        fileClientFactory.removeFileClient(id);
        log.info("删除文件存储配置成功：id={}, name={}", id, existing.getName());
    }

    /**
     * 使用指定存储配置执行一次真实测试图片上传，验证存储连通性与访问路径是否正确。
     *
     * @param id 目标配置主键 ID
     * @return 包含测试图片访问 URL 的响应视图对象
     * @throws BizException 当配置不存在、连接失败或上传异常时抛出
     */
    public FileConfigTestVO testFileConfig(Long id) {
        SysFileConfig config = requireConfig(id);
        fileClientFactory.removeFileClient(id);
        LocalDateTime now = LocalDateTime.now();
        String testPath = "test/" + now.format(TEST_MONTH_FORMATTER)
                + "/" + now.format(TEST_TIMESTAMP_FORMATTER) + ".png";
        try {
            FileClient client = loadAndRegisterClient(config);
            String url = client.upload(TEST_PNG_BYTES, testPath, "image/png");
            log.info("文件存储配置测试上传成功：id={}, name={}, url={}", id, config.getName(), url);
            return FileConfigTestVO.builder().url(url).build();
        } catch (BizException ex) {
            throw ex;
        } catch (RuntimeException ex) {
            log.warn("文件存储配置测试失败：id={}, name={}, err={}", id, config.getName(), ex.getMessage());
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.FILE_CONFIG_TEST_FAILED,
                    "存储配置测试失败：" + ex.getMessage()
            ));
        }
    }

    /**
     * 获取当前全局主配置对应的文件存储客户端实例。
     *
     * @return 主配置对应的文件客户端
     * @throws BizException 当系统未配置任何主存储器时抛出
     */
    public FileClient getMasterFileClient() {
        Long masterId = this.cachedMasterConfigId;
        if (masterId != null) {
            FileClient cached = fileClientFactory.getFileClient(masterId);
            if (cached != null) {
                return cached;
            }
        }
        SysFileConfig masterConfig = findMasterConfig();
        if (masterConfig == null) {
            throw new BizException(ErrorCodeConstants.FILE_MASTER_CONFIG_NOT_FOUND);
        }
        this.cachedMasterConfigId = masterConfig.getId();
        return loadAndRegisterClient(masterConfig);
    }

    /**
     * 按配置 ID 获取对应的文件存储客户端实例；若配置不存在则返回 {@code null}。
     *
     * @param configId 文件存储配置 ID
     * @return 文件客户端实例，配置不存在时返回 {@code null}
     */
    public FileClient getFileClient(Long configId) {
        if (configId == null) {
            return null;
        }
        FileClient cached = fileClientFactory.getFileClient(configId);
        if (cached != null) {
            return cached;
        }
        SysFileConfig entity = sysFileConfigMapper.selectById(configId);
        if (entity == null) {
            return null;
        }
        return loadAndRegisterClient(entity);
    }

    /**
     * 查询当前主配置的存储器类型代码，供健康检查接口展示。
     *
     * @return 主配置存储器类型代码（如 {@code LOCAL}、{@code S3}），未配置时返回 {@code UNCONFIGURED}
     */
    public String getMasterStorageType() {
        SysFileConfig masterConfig = findMasterConfig();
        if (masterConfig == null) {
            return "UNCONFIGURED";
        }
        FileStorageEnum storageEnum = FileStorageEnum.getByStorage(masterConfig.getStorage());
        return storageEnum == null ? "UNKNOWN" : storageEnum.getCode();
    }

    /**
     * 查询当前生效的主配置实体；若库中无显式主配置则回退返回第一条配置。
     *
     * @return 主配置实体，若表为空则返回 {@code null}
     */
    private SysFileConfig findMasterConfig() {
        SysFileConfig master = sysFileConfigMapper.selectOne(new LambdaQueryWrapperX<SysFileConfig>()
                .eq(SysFileConfig::getMaster, true)
                .orderByAsc(SysFileConfig::getId)
                .last("LIMIT 1"));
        if (master != null) {
            return master;
        }
        return sysFileConfigMapper.selectOne(new LambdaQueryWrapperX<SysFileConfig>()
                .orderByAsc(SysFileConfig::getId)
                .last("LIMIT 1"));
    }

    /**
     * 将数据库配置实体解析为具体配置对象并注册到动态客户端工厂。
     *
     * @param entity 文件存储配置实体
     * @return 可用的文件客户端实例
     */
    private FileClient loadAndRegisterClient(SysFileConfig entity) {
        FileStorageEnum storageEnum = requireStorageEnum(entity.getStorage());
        FileClientConfig clientConfig = deserializeConfig(storageEnum, entity.getConfigJson());
        return fileClientFactory.createOrUpdateFileClient(entity.getId(), entity.getStorage(), clientConfig);
    }

    /**
     * 校验配置存在并返回实体，不存在时抛出业务异常。
     *
     * @param id 配置主键 ID
     * @return 文件存储配置实体
     * @throws BizException 当配置不存在时抛出
     */
    private SysFileConfig requireConfig(Long id) {
        SysFileConfig entity = sysFileConfigMapper.selectById(id);
        if (entity == null) {
            throw new BizException(ErrorCodeConstants.FILE_CONFIG_NOT_EXISTS);
        }
        return entity;
    }

    /**
     * 校验并解析存储器类型枚举。
     *
     * @param storage 存储器类型编码
     * @return 对应枚举值
     * @throws BizException 当编码为空或不受支持时抛出
     */
    private FileStorageEnum requireStorageEnum(Integer storage) {
        FileStorageEnum storageEnum = FileStorageEnum.getByStorage(storage);
        if (storageEnum == null) {
            throw new BizException(ErrorCodeConstants.FILE_STORAGE_TYPE_INVALID);
        }
        return storageEnum;
    }

    /**
     * 将请求中的参数映射转换为指定存储器的配置对象并执行 Bean Validation 校验。
     *
     * @param storageEnum 存储器类型枚举
     * @param rawConfig   前端传入的参数键值映射
     * @return 校验通过的配置对象
     * @throws BizException 当反序列化失败或字段校验不通过时抛出
     */
    private FileClientConfig parseAndValidateConfig(FileStorageEnum storageEnum, Map<String, Object> rawConfig) {
        FileClientConfig clientConfig;
        try {
            String json = JSON_MAPPER.writeValueAsString(rawConfig == null ? Map.of() : rawConfig);
            clientConfig = JSON_MAPPER.readValue(json, storageEnum.getConfigClass());
        } catch (RuntimeException ex) {
            log.warn("解析文件存储配置参数失败：storage={}, err={}", storageEnum.getCode(), ex.getMessage());
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.FILE_CONFIG_PARAM_INVALID,
                    "存储配置参数格式不正确"
            ));
        }
        Set<ConstraintViolation<FileClientConfig>> violations = validator.validate(clientConfig);
        if (!violations.isEmpty()) {
            String firstMsg = violations.iterator().next().getMessage();
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.FILE_CONFIG_PARAM_INVALID,
                    firstMsg
            ));
        }
        return clientConfig;
    }

    /**
     * 将存储器配置对象序列化为 JSON 字符串。
     *
     * @param config 配置对象
     * @return JSON 字符串
     */
    private String serializeConfig(FileClientConfig config) {
        try {
            return JSON_MAPPER.writeValueAsString(config);
        } catch (RuntimeException ex) {
            log.error("序列化文件存储配置失败", ex);
            throw new BizException(ErrorCodeConstants.FILE_CONFIG_PARAM_INVALID);
        }
    }

    /**
     * 将数据库中的配置 JSON 字符串反序列化为指定存储器的配置对象。
     *
     * @param storageEnum 存储器类型枚举
     * @param configJson  数据库存储的 JSON 字符串
     * @return 具体存储器配置对象
     */
    private FileClientConfig deserializeConfig(FileStorageEnum storageEnum, String configJson) {
        try {
            return JSON_MAPPER.readValue(
                    StrUtil.blankToDefault(configJson, "{}"),
                    storageEnum.getConfigClass()
            );
        } catch (RuntimeException ex) {
            log.error("反序列化文件存储配置失败：storage={}", storageEnum.getCode(), ex);
            throw new BizException(ErrorCodeConstants.FILE_CLIENT_INIT_FAILED);
        }
    }

    /**
     * 将配置实体转换为对外展示视图对象。
     *
     * @param entity 数据库配置实体
     * @return 配置展示视图对象
     */
    private FileConfigVO toVO(SysFileConfig entity) {
        FileStorageEnum storageEnum = FileStorageEnum.getByStorage(entity.getStorage());
        Map<String, Object> configMap;
        try {
            configMap = JSON_MAPPER.readValue(StrUtil.blankToDefault(entity.getConfigJson(), "{}"), MAP_TYPE);
        } catch (RuntimeException ex) {
            log.warn("读取配置 JSON 映射失败：id={}", entity.getId(), ex);
            configMap = new LinkedHashMap<>();
        }
        return FileConfigVO.builder()
                .id(entity.getId() == null ? null : String.valueOf(entity.getId()))
                .name(entity.getName())
                .storage(entity.getStorage())
                .storageCode(storageEnum == null ? "" : storageEnum.getCode())
                .storageLabel(storageEnum == null ? "" : storageEnum.getLabel())
                .remark(StrUtil.nullToEmpty(entity.getRemark()))
                .master(Boolean.TRUE.equals(entity.getMaster()))
                .config(configMap)
                .createdAt(entity.getCreatedAt())
                .updatedAt(entity.getUpdatedAt())
                .build();
    }

    /**
     * 清空主配置 ID 缓存，使下次读取重新感知主配置变更。
     */
    private void invalidateMasterCache() {
        this.cachedMasterConfigId = null;
    }
}
