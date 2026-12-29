package com.zhige.module.file.service;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.file.client.FileClient;
import com.zhige.module.file.client.FileClientFactory;
import com.zhige.module.file.dto.FileConfigSaveRequest;
import com.zhige.module.file.entity.SysFileConfig;
import com.zhige.module.file.enums.FileStorageEnum;
import com.zhige.module.file.mapper.SysFileConfigMapper;
import com.zhige.module.file.vo.FileConfigTestVO;
import com.zhige.module.file.vo.FileConfigVO;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 文件存储配置管理业务服务单元测试。
 */
@ExtendWith(MockitoExtension.class)
class FileConfigServiceTest {

    @Mock
    private SysFileConfigMapper sysFileConfigMapper;

    @Mock
    private FileClientFactory fileClientFactory;

    private FileConfigService fileConfigService;

    /**
     * 初始化真实 Bean Validator 与待测服务实例。
     */
    @BeforeEach
    void setUp() {
        Validator validator = Validation.buildDefaultValidatorFactory().getValidator();
        this.fileConfigService = new FileConfigService(sysFileConfigMapper, fileClientFactory, validator);
    }

    /**
     * 验证当系统尚无主配置时，新增的第一条本地配置会自动成为主配置。
     */
    @Test
    void createFirstConfigAutomaticallyBecomesMaster() {
        when(sysFileConfigMapper.selectCount(any())).thenReturn(0L);
        doAnswer(inv -> {
            SysFileConfig entity = inv.getArgument(0);
            entity.setId(101L);
            return 1;
        }).when(sysFileConfigMapper).insert(any(SysFileConfig.class));
        when(sysFileConfigMapper.selectById(101L)).thenReturn(SysFileConfig.builder()
                .id(101L)
                .name("默认本地")
                .storage(FileStorageEnum.LOCAL.getStorage())
                .remark("")
                .master(true)
                .configJson("{\"basePath\":\"./uploads\",\"domain\":\"\"}")
                .build());

        FileConfigSaveRequest request = FileConfigSaveRequest.builder()
                .name("默认本地")
                .storage(FileStorageEnum.LOCAL.getStorage())
                .config(Map.of("basePath", "./uploads", "domain", ""))
                .build();

        FileConfigVO vo = fileConfigService.createFileConfig(request);

        assertThat(vo.getId()).isEqualTo("101");
        assertThat(vo.getMaster()).isTrue();
        assertThat(vo.getStorageCode()).isEqualTo("LOCAL");

        ArgumentCaptor<SysFileConfig> captor = ArgumentCaptor.forClass(SysFileConfig.class);
        verify(sysFileConfigMapper).insert(captor.capture());
        assertThat(captor.getValue().getMaster()).isTrue();
    }

    /**
     * 验证七牛云 S3 配置未填自定义域名时参数校验被拒绝。
     */
    @Test
    void createQiniuS3ConfigWithoutDomainIsRejected() {
        FileConfigSaveRequest request = FileConfigSaveRequest.builder()
                .name("七牛云")
                .storage(FileStorageEnum.S3.getStorage())
                .config(Map.of(
                        "endpoint", "s3-cn-east-1.qiniucs.com",
                        "domain", "",
                        "bucket", "zhige",
                        "accessKey", "ak",
                        "accessSecret", "sk",
                        "enablePathStyleAccess", false,
                        "enablePublicAccess", true
                ))
                .build();

        assertThatThrownBy(() -> fileConfigService.createFileConfig(request))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode().getCode())
                .isEqualTo(ErrorCodeConstants.FILE_CONFIG_PARAM_INVALID.getCode());
        verify(sysFileConfigMapper, never()).insert(any(SysFileConfig.class));
    }

    /**
     * 验证删除当前主配置会被业务规则阻止。
     */
    @Test
    void deleteMasterConfigIsRejected() {
        when(sysFileConfigMapper.selectById(1L)).thenReturn(SysFileConfig.builder()
                .id(1L)
                .name("主本地")
                .storage(FileStorageEnum.LOCAL.getStorage())
                .master(true)
                .configJson("{\"basePath\":\"./uploads\",\"domain\":\"\"}")
                .build());

        assertThatThrownBy(() -> fileConfigService.deleteFileConfig(1L))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.FILE_CONFIG_DELETE_FAIL_MASTER);
        verify(sysFileConfigMapper, never()).deleteById(1L);
    }

    /**
     * 验证更新配置会清除对应客户端缓存实现热生效。
     */
    @Test
    void updateConfigEvictsClientCacheForHotReload() {
        when(sysFileConfigMapper.selectById(2L)).thenReturn(SysFileConfig.builder()
                .id(2L)
                .name("本地配置")
                .storage(FileStorageEnum.LOCAL.getStorage())
                .master(false)
                .configJson("{\"basePath\":\"./uploads\",\"domain\":\"\"}")
                .build());

        FileConfigSaveRequest request = FileConfigSaveRequest.builder()
                .name("本地配置新名称")
                .remark("更换目录")
                .config(Map.of("basePath", "/data/uploads", "domain", ""))
                .build();

        fileConfigService.updateFileConfig(2L, request);

        verify(sysFileConfigMapper).updateById(any(SysFileConfig.class));
        verify(fileClientFactory).removeFileClient(2L);
    }

    /**
     * 验证测试配置会移除旧缓存、重新构建客户端并上传 1x1 PNG 测试图返回访问 URL。
     */
    @Test
    void testFileConfigUploadsSampleImageAndReturnsUrl() {
        when(sysFileConfigMapper.selectById(5L)).thenReturn(SysFileConfig.builder()
                .id(5L)
                .name("测试存储")
                .storage(FileStorageEnum.LOCAL.getStorage())
                .master(false)
                .configJson("{\"basePath\":\"./uploads\",\"domain\":\"\"}")
                .build());
        FileClient mockClient = mock(FileClient.class);
        when(fileClientFactory.createOrUpdateFileClient(eq(5L), eq(FileStorageEnum.LOCAL.getStorage()), any()))
                .thenReturn(mockClient);
        when(mockClient.upload(any(byte[].class), anyString(), eq("image/png")))
                .thenReturn("/api/files/5/get/test/2026/12/sample.png");

        FileConfigTestVO result = fileConfigService.testFileConfig(5L);

        verify(fileClientFactory).removeFileClient(5L);
        assertThat(result.getUrl()).isEqualTo("/api/files/5/get/test/2026/12/sample.png");
    }

    /**
     * 验证新增自定义 Web 图床配置会拦截非法的 JSON 请求头格式。
     */
    @Test
    void createCfImgBedConfigValidatesParameters() {
        FileConfigSaveRequest invalid = FileConfigSaveRequest.builder()
                .name("图床非法请求头")
                .storage(FileStorageEnum.CF_IMGBED.getStorage())
                .config(Map.of(
                        "endpoint", "https://cfbed.example.com/upload",
                        "customHeader", "not-json"
                ))
                .build();

        assertThatThrownBy(() -> fileConfigService.createFileConfig(invalid))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode().getCode())
                .isEqualTo(ErrorCodeConstants.FILE_CONFIG_PARAM_INVALID.getCode());
    }
}
