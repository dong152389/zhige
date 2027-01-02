package com.zhige.config;

import com.zhige.common.api.PageVO;
import com.zhige.common.api.Result;
import com.zhige.common.pojo.PageParam;
import com.zhige.common.pojo.PageResult;
import com.zhige.common.pojo.SortablePageParam;
import com.zhige.common.pojo.SortingField;
import com.zhige.module.ai.controller.AiAdminController;
import com.zhige.module.ai.controller.AiPortalController;
import com.zhige.module.auth.controller.AuthController;
import com.zhige.module.doc.controller.NoteController;
import com.zhige.module.file.controller.FileConfigController;
import com.zhige.module.file.controller.FileController;
import com.zhige.module.file.service.FileConfigService;
import com.zhige.module.progress.controller.ReadProgressController;
import com.zhige.module.recycle.controller.RecycleController;
import com.zhige.module.search.controller.SearchController;
import com.zhige.module.site.controller.SiteController;
import com.zhige.module.system.controller.HealthController;
import com.zhige.module.user.controller.UserController;
import com.zhige.security.anticrawl.AntiCrawlService;
import com.zhige.security.anticrawl.HoneypotController;
import io.swagger.v3.oas.annotations.Hidden;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.security.SecurityScheme;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springdoc.core.configuration.SpringDocConfiguration;
import org.springdoc.core.models.GroupedOpenApi;
import org.springdoc.core.properties.SpringDocConfigProperties;
import org.springdoc.core.properties.SwaggerUiConfigProperties;
import org.springdoc.core.properties.SwaggerUiOAuthProperties;
import org.springdoc.webmvc.core.configuration.MultipleOpenApiSupportConfiguration;
import org.springdoc.webmvc.core.configuration.SpringDocWebMvcConfiguration;
import org.springdoc.webmvc.ui.SwaggerConfig;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.ImportAutoConfiguration;
import org.springframework.boot.http.converter.autoconfigure.HttpMessageConvertersAutoConfiguration;
import org.springframework.boot.jackson.autoconfigure.JacksonAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.autoconfigure.DispatcherServletAutoConfiguration;
import org.springframework.boot.webmvc.autoconfigure.WebMvcAutoConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.beans.factory.config.BeanDefinition;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.context.annotation.Import;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.lang.reflect.RecordComponent;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * OpenAPI 3 与 Knife4j 5 集成配置测试。
 * <p>
 * 覆盖文档元信息、全局 Bearer JWT 鉴权方案、分组边界、控制器中文注解完整性、
 * 蜜罐隐藏校验，以及基于 Spring Boot 4 + SpringDoc 3 + Knife4j 5 真实自动装配的 MockMvc 端到端验证。
 */
class OpenApiConfigTest {

    /**
     * 全部需要纳入接口文档完整性校验的业务控制器列表。
     */
    private static final List<Class<?>> BUSINESS_CONTROLLERS = List.of(
            AuthController.class,
            UserController.class,
            SiteController.class,
            NoteController.class,
            SearchController.class,
            RecycleController.class,
            ReadProgressController.class,
            FileController.class,
            FileConfigController.class,
            AiPortalController.class,
            AiAdminController.class,
            HealthController.class
    );

    /**
     * 通用响应与分页模型类列表，纳入 {@link Schema} 注解完整性校验。
     */
    private static final List<Class<?>> COMMON_MODEL_CLASSES = List.of(
            Result.class,
            PageVO.class,
            PageParam.class,
            PageResult.class,
            SortablePageParam.class,
            SortingField.class
    );

    /**
     * 验证 OpenAPI 核心元信息（标题、版本、调试说明）及全局 Bearer JWT 安全方案配置正确。
     */
    @Test
    void openApiMetadataAndSecuritySchemeAreConfigured() {
        OpenApiConfig config = new OpenApiConfig();
        OpenAPI openAPI = config.zhigeOpenAPI();

        assertThat(openAPI.getInfo()).isNotNull();
        assertThat(openAPI.getInfo().getTitle()).isEqualTo("知阁（ZhiGe）REST API 文档");
        assertThat(openAPI.getInfo().getVersion()).isEqualTo("v2.0");
        assertThat(openAPI.getInfo().getDescription())
                .contains("accessToken")
                .contains("zhige.anti-crawl.signature-required")
                .contains("zhige.anti-crawl.whitelisted-ips");

        SecurityScheme scheme = openAPI.getComponents().getSecuritySchemes().get("Authorization");
        assertThat(scheme).isNotNull();
        assertThat(scheme.getType()).isEqualTo(SecurityScheme.Type.HTTP);
        assertThat(scheme.getScheme()).isEqualTo("bearer");
        assertThat(scheme.getBearerFormat()).isEqualTo("JWT");

        assertThat(openAPI.getSecurity()).isNotEmpty();
        assertThat(openAPI.getSecurity().getFirst()).containsKey("Authorization");
    }

    /**
     * 验证全部 5 个 {@link GroupedOpenApi} 分组标识、中文展示名及包扫描范围正确，且绝不包含 {@code com.zhige.security}。
     */
    @Test
    void groupedOpenApisCoverExpectedModulesAndExcludeSecurity() {
        OpenApiConfig config = new OpenApiConfig();

        GroupedOpenApi all = config.allApiGroup();
        GroupedOpenApi authSite = config.authSiteApiGroup();
        GroupedOpenApi docSearch = config.docSearchApiGroup();
        GroupedOpenApi file = config.fileApiGroup();
        GroupedOpenApi ai = config.aiApiGroup();

        assertThat(all.getGroup()).isEqualTo("all");
        assertThat(all.getDisplayName()).isEqualTo("01-全站接口");
        assertThat(all.getPackagesToScan()).containsExactly("com.zhige.module");
        assertThat(all.getPathsToMatch()).containsExactly("/api/**");

        assertThat(authSite.getGroup()).isEqualTo("auth-site");
        assertThat(authSite.getDisplayName()).isEqualTo("02-认证与站点");
        assertThat(authSite.getPackagesToScan()).containsExactly(
                "com.zhige.module.auth",
                "com.zhige.module.user",
                "com.zhige.module.site",
                "com.zhige.module.system"
        );

        assertThat(docSearch.getGroup()).isEqualTo("doc-search");
        assertThat(docSearch.getDisplayName()).isEqualTo("03-文档与检索");
        assertThat(docSearch.getPackagesToScan()).containsExactly(
                "com.zhige.module.doc",
                "com.zhige.module.search",
                "com.zhige.module.progress",
                "com.zhige.module.recycle"
        );

        assertThat(file.getGroup()).isEqualTo("file");
        assertThat(file.getDisplayName()).isEqualTo("04-文件与存储");
        assertThat(file.getPackagesToScan()).containsExactly("com.zhige.module.file");

        assertThat(ai.getGroup()).isEqualTo("ai");
        assertThat(ai.getDisplayName()).isEqualTo("05-AI 知识库");
        assertThat(ai.getPackagesToScan()).containsExactly("com.zhige.module.ai");

        for (GroupedOpenApi group : List.of(all, authSite, docSearch, file, ai)) {
            assertThat(group.getPackagesToScan())
                    .noneMatch(pkg -> pkg.equals("com.zhige.security") || pkg.startsWith("com.zhige.security."));
        }
    }

    /**
     * 验证蜜罐控制器标注了 {@link Hidden}，确保其不会出现在接口文档中。
     */
    @Test
    void honeypotControllerIsMarkedHidden() {
        assertThat(HoneypotController.class.isAnnotationPresent(Hidden.class)).isTrue();
    }

    /**
     * 验证全部 12 个业务控制器类均标注中文 {@link Tag}，且每个映射方法均标注中文 {@link Operation#summary()}。
     */
    @Test
    void allBusinessControllersCarryTagAndOperationAnnotations() {
        for (Class<?> controller : BUSINESS_CONTROLLERS) {
            Tag tag = controller.getAnnotation(Tag.class);
            assertThat(tag)
                    .as("控制器缺少 @Tag 注解：%s", controller.getSimpleName())
                    .isNotNull();
            assertThat(tag.name())
                    .as("控制器 @Tag 名称为空：%s", controller.getSimpleName())
                    .isNotBlank();

            for (Method method : controller.getDeclaredMethods()) {
                if (AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)) {
                    Operation operation = method.getAnnotation(Operation.class);
                    assertThat(operation)
                            .as("接口方法缺少 @Operation 注解：%s#%s", controller.getSimpleName(), method.getName())
                            .isNotNull();
                    assertThat(operation.summary())
                            .as("接口方法 @Operation.summary 为空：%s#%s", controller.getSimpleName(), method.getName())
                            .isNotBlank();
                }
            }
        }
    }

    /**
     * 验证全部 DTO/VO（含内部静态类、Java record）及通用响应/分页模型均标注非空白 {@link Schema#description()}，
     * 且其全部非静态、非合成声明字段（或 record 组件）均标注非空白 {@link Schema#description()}。
     *
     * @throws ClassNotFoundException 类路径扫描返回的类名无法加载时抛出
     */
    @Test
    void allDtoAndVoClassesAndFieldsCarrySchemaAnnotations() throws ClassNotFoundException {
        Set<Class<?>> targetClasses = scanDtoAndVoClasses();
        targetClasses.addAll(COMMON_MODEL_CLASSES);

        assertThat(targetClasses)
                .as("扫描到的 DTO/VO 与通用模型集合不应为空")
                .isNotEmpty()
                .containsAll(COMMON_MODEL_CLASSES);

        List<String> violations = new ArrayList<>();
        for (Class<?> clazz : targetClasses) {
            Schema classSchema = clazz.getAnnotation(Schema.class);
            if (classSchema == null || classSchema.description().isBlank()) {
                violations.add(String.format("类缺少非空白 @Schema(description)：%s", clazz.getName()));
            }

            if (clazz.isRecord()) {
                for (RecordComponent component : clazz.getRecordComponents()) {
                    Schema componentSchema = resolveRecordComponentSchema(clazz, component);
                    if (componentSchema == null || componentSchema.description().isBlank()) {
                        violations.add(String.format("record 组件缺少非空白 @Schema(description)：%s#%s",
                                clazz.getName(), component.getName()));
                    }
                }
                continue;
            }

            for (Field field : clazz.getDeclaredFields()) {
                if (Modifier.isStatic(field.getModifiers()) || field.isSynthetic()) {
                    continue;
                }
                Schema fieldSchema = field.getAnnotation(Schema.class);
                if (fieldSchema == null || fieldSchema.description().isBlank()) {
                    violations.add(String.format("字段缺少非空白 @Schema(description)：%s#%s",
                            clazz.getName(), field.getName()));
                }
            }
        }

        assertThat(violations)
                .as("存在未补全 @Schema(description) 的模型类或字段：%s", String.join("；", violations))
                .isEmpty();
    }

    /**
     * 验证全部 12 个业务控制器映射方法中所有 {@link PathVariable} 与 {@link RequestParam} 参数
     * 均标注 {@link Parameter} 且 {@link Parameter#description()} 非空白。
     */
    @Test
    void allControllerPathAndQueryParamsCarryParameterAnnotations() {
        List<String> violations = new ArrayList<>();
        for (Class<?> controller : BUSINESS_CONTROLLERS) {
            for (Method method : controller.getDeclaredMethods()) {
                if (!AnnotatedElementUtils.hasAnnotation(method, RequestMapping.class)) {
                    continue;
                }
                for (java.lang.reflect.Parameter param : method.getParameters()) {
                    boolean isPathOrQuery = AnnotatedElementUtils.hasAnnotation(param, PathVariable.class)
                            || AnnotatedElementUtils.hasAnnotation(param, RequestParam.class);
                    if (!isPathOrQuery) {
                        continue;
                    }
                    Parameter apiParam = param.getAnnotation(Parameter.class);
                    if (apiParam == null || apiParam.description().isBlank()) {
                        violations.add(String.format("参数缺少非空白 @Parameter(description)：%s#%s(%s)",
                                controller.getSimpleName(), method.getName(), param.getName()));
                    }
                }
            }
        }

        assertThat(violations)
                .as("存在未补全 @Parameter(description) 的路径或查询参数：%s", String.join("；", violations))
                .isEmpty();
    }

    /**
     * 扫描 {@code com.zhige.module} 下包名包含 {@code .dto} 或 {@code .vo} 的全部非抽象顶层类与静态内部类，
     * 并自动排除 Lombok {@code @Builder} 生成的静态构建器类。
     *
     * @return 按类名排序的模型类集合
     * @throws ClassNotFoundException 类名加载失败时抛出
     */
    private static Set<Class<?>> scanDtoAndVoClasses() throws ClassNotFoundException {
        ClassPathScanningCandidateComponentProvider scanner = new ClassPathScanningCandidateComponentProvider(false);
        scanner.addIncludeFilter((metadataReader, metadataReaderFactory) -> {
            String className = metadataReader.getClassMetadata().getClassName();
            return className.contains(".dto.") || className.contains(".vo.");
        });

        List<Class<?>> matched = new ArrayList<>();
        for (BeanDefinition candidate : scanner.findCandidateComponents("com.zhige.module")) {
            String className = candidate.getBeanClassName();
            if (className == null) {
                continue;
            }
            Class<?> clazz = Class.forName(className);
            if (isLombokBuilderClass(clazz)) {
                continue;
            }
            matched.add(clazz);
        }
        matched.sort(Comparator.comparing(Class::getName));
        return new LinkedHashSet<>(matched);
    }

    /**
     * 判断指定类是否为 Lombok {@code @Builder} 自动生成的静态构建器内部类。
     *
     * @param clazz 待检查的类对象
     * @return 若为 Lombok 生成的构建器类则返回 {@code true}
     */
    private static boolean isLombokBuilderClass(Class<?> clazz) {
        Class<?> enclosingClass = clazz.getEnclosingClass();
        if (enclosingClass == null || !Modifier.isStatic(clazz.getModifiers())) {
            return false;
        }
        if (!clazz.getSimpleName().equals(enclosingClass.getSimpleName() + "Builder")) {
            return false;
        }
        try {
            Method builderMethod = enclosingClass.getMethod("builder");
            return Modifier.isStatic(builderMethod.getModifiers())
                    && builderMethod.getReturnType().equals(clazz);
        } catch (NoSuchMethodException ignored) {
            return false;
        }
    }

    /**
     * 解析 Java record 组件上的 {@link Schema} 注解，依次检查底层字段、record 组件与访问器方法。
     *
     * @param recordClass record 类对象
     * @param component   record 组件元信息
     * @return 命中的 {@link Schema} 注解；均未标注时返回 {@code null}
     */
    private static Schema resolveRecordComponentSchema(Class<?> recordClass, RecordComponent component) {
        try {
            Field backingField = recordClass.getDeclaredField(component.getName());
            Schema fieldSchema = backingField.getAnnotation(Schema.class);
            if (fieldSchema != null) {
                return fieldSchema;
            }
        } catch (NoSuchFieldException ignored) {
            // 忽略异常并继续回退检查组件与访问器
        }
        Schema componentSchema = component.getAnnotation(Schema.class);
        if (componentSchema != null) {
            return componentSchema;
        }
        Method accessor = component.getAccessor();
        return accessor != null ? accessor.getAnnotation(Schema.class) : null;
    }

    /**
     * 判断文本是否包含至少一个中文汉字字符。
     *
     * @param text 待检查文本
     * @return 包含中文字符时返回 {@code true}
     */
    private static boolean containsChinese(String text) {
        return text != null && text.codePoints()
                .anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN);
    }

    /**
     * 最小化 Spring WebMVC + SpringDoc 3 + Knife4j 5 测试应用配置，不依赖 MySQL/Redis/Meilisearch。
     */
    @SpringBootConfiguration
    @ImportAutoConfiguration({
            DispatcherServletAutoConfiguration.class,
            WebMvcAutoConfiguration.class,
            HttpMessageConvertersAutoConfiguration.class,
            JacksonAutoConfiguration.class,
            SpringDocConfiguration.class,
            SpringDocConfigProperties.class,
            SpringDocWebMvcConfiguration.class,
            MultipleOpenApiSupportConfiguration.class,
            SwaggerConfig.class,
            SwaggerUiConfigProperties.class,
            SwaggerUiOAuthProperties.class
    })
    @Import({OpenApiConfig.class, HealthController.class, HoneypotController.class})
    static class MinimalDocsApplication {

        /**
         * 提供测试用的站点属性配置 Bean。
         *
         * @return 知阁配置属性对象
         */
        @Bean
        ZhigeProperties zhigeProperties() {
            ZhigeProperties props = new ZhigeProperties();
            props.setAppName("知阁");
            return props;
        }

        /**
         * 提供测试用的文件存储配置服务模拟对象。
         *
         * @return 模拟后的 {@link FileConfigService}
         */
        @Bean
        FileConfigService fileConfigService() {
            FileConfigService service = mock(FileConfigService.class);
            when(service.getMasterStorageType()).thenReturn("LOCAL");
            return service;
        }

        /**
         * 提供测试用的反爬虫服务模拟对象（仅用于满足 {@link HoneypotController} 构造注入）。
         *
         * @return 模拟后的 {@link AntiCrawlService}
         */
        @Bean
        AntiCrawlService antiCrawlService() {
            return mock(AntiCrawlService.class);
        }
    }

    /**
     * 默认开启文档模式下的 Spring Boot 4 + SpringDoc 3.3.0 + Knife4j 5.0.0 真实自动装配验证。
     */
    @Nested
    @SpringBootTest(
            classes = MinimalDocsApplication.class,
            properties = {
                    "springdoc.api-docs.enabled=true",
                    "springdoc.swagger-ui.enabled=true",
                    "knife4j.enable=true",
                    "knife4j.production=false"
            }
    )
    @AutoConfigureMockMvc
    class DocsEnabledIntegrationTest {

        @Autowired
        private MockMvc mockMvc;

        /**
         * 验证 Knife4j 静态入口 {@code GET /doc.html}、分组配置端点与 {@code GET /v3/api-docs/all} 均正常响应，
         * 且包含 {@code /api/health} 并排除全部蜜罐路径。
         *
         * @throws Exception MockMvc 请求或 JSON 解析失败时抛出
         */
        @Test
        void knife4jDocHtmlAndOpenApiJsonWorkUnderSpringBoot4() throws Exception {
            MvcResult docResult = mockMvc.perform(get("/doc.html"))
                    .andExpect(status().isOk())
                    .andReturn();
            String docHtml = docResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
            assertThat(docHtml)
                    .contains("Knife4j")
                    .contains("./webjars/knife4j/5/");

            mockMvc.perform(get("/v3/api-docs/swagger-config"))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.urls[?(@.url=='/v3/api-docs/all')]").isNotEmpty())
                    .andExpect(jsonPath("$.urls[?(@.name=='01-全站接口')]").isNotEmpty())
                    .andExpect(jsonPath("$.urls[?(@.name=='05-AI 知识库')]").isNotEmpty());

            MvcResult apiDocsResult = mockMvc.perform(get("/v3/api-docs/all")
                            .accept(MediaType.APPLICATION_JSON))
                    .andExpect(status().isOk())
                    .andReturn();
            String apiDocsJson = apiDocsResult.getResponse().getContentAsString(StandardCharsets.UTF_8);
            JsonNode root = JsonMapper.builder().build().readTree(apiDocsJson);

            assertThat(root.path("openapi").asString()).startsWith("3.");
            assertThat(root.path("info").path("title").asString()).isEqualTo("知阁（ZhiGe）REST API 文档");
            assertThat(root.path("info").path("version").asString()).isEqualTo("v2.0");
            assertThat(root.path("components").path("securitySchemes").has("Authorization")).isTrue();

            JsonNode paths = root.path("paths");
            assertThat(paths.has("/api/health")).isTrue();
            assertThat(paths.has("/api/notes/export")).isFalse();
            assertThat(paths.has("/api/notes/all")).isFalse();
            assertThat(paths.has("/api/sitemap.json")).isFalse();
            assertThat(paths.has("/api/backup/dump")).isFalse();

            JsonNode schemas = root.path("components").path("schemas");
            assertThat(schemas.isObject())
                    .as("OpenAPI components.schemas 应为对象节点")
                    .isTrue();
            assertThat(schemas.isEmpty())
                    .as("OpenAPI components.schemas 不应为空")
                    .isFalse();

            boolean hasResultChineseDescription = false;
            for (Map.Entry<String, JsonNode> entry : schemas.properties()) {
                if (entry.getKey().startsWith("Result")
                        && containsChinese(entry.getValue().path("description").asString(""))) {
                    hasResultChineseDescription = true;
                    break;
                }
            }
            assertThat(hasResultChineseDescription)
                    .as("components.schemas 中应至少包含带中文 description 的 Result 响应模型，实际内容：%s",
                            schemas.toPrettyString())
                    .isTrue();
        }
    }

    /**
     * 生产屏蔽模式下的入口保护验证：确认 {@code /doc.html} 与 {@code /v3/api-docs/all} 均被屏蔽返回 404。
     */
    @Nested
    @SpringBootTest(
            classes = MinimalDocsApplication.class,
            properties = {
                    "springdoc.api-docs.enabled=false",
                    "springdoc.swagger-ui.enabled=false",
                    "knife4j.enable=false",
                    "knife4j.production=true"
            }
    )
    @AutoConfigureMockMvc
    class ProductionGuardIntegrationTest {

        @Autowired
        private MockMvc mockMvc;

        /**
         * 验证生产屏蔽开启后 Knife4j 静态页面与 OpenAPI JSON 描述均返回 HTTP 404。
         *
         * @throws Exception MockMvc 请求失败时抛出
         */
        @Test
        void docHtmlAndApiDocsAreBlockedInProductionMode() throws Exception {
            mockMvc.perform(get("/doc.html"))
                    .andExpect(status().isNotFound());
            mockMvc.perform(get("/v3/api-docs/all"))
                    .andExpect(status().isNotFound());
        }
    }
}
