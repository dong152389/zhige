package com.zhige.module.ai.service;

import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.module.ai.dto.AiSettingsDTO;
import com.zhige.module.ai.mapper.AiMessageMapper;
import com.zhige.module.ai.mapper.AiSessionMapper;
import com.zhige.module.ai.model.VectorSearchHit;
import com.zhige.module.ai.tool.KnowledgeAgentToolkit;
import com.zhige.module.ai.vector.PgVectorStoreService;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocContent;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.mapper.DocContentMapper;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.search.service.SearchService;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * RRF 融合排序、私密文档权限隔离与防幻觉提示词构建单元测试。
 */
@ExtendWith(MockitoExtension.class)
class AiPermissionAndRrfTest {

    @Mock
    private AiSessionMapper sessionMapper;
    @Mock
    private AiMessageMapper messageMapper;
    @Mock
    private DocNodeMapper docNodeMapper;
    @Mock
    private DocContentMapper docContentMapper;
    @Mock
    private AiModelConfigService modelConfigService;
    @Mock
    private PgVectorStoreService pgVectorStoreService;
    @Mock
    private AiModelClientFactory clientFactory;
    @Mock
    private AiUsageService aiUsageService;
    @Mock
    private SearchService searchService;

    /**
     * 验证 RRF 融合算法使在向量与关键词两路同时靠前的文档排名高于仅单路命中的文档。
     */
    @Test
    void rrfFusionBoostsDualMatchedChunks() {
        VectorSearchHit vecOnlyTop = new VectorSearchHit(1L, "a", "A", "PUBLIC", "h1", "A", 0, "vec only", 0.95, 0.0, 0.0);
        VectorSearchHit bothSecond = new VectorSearchHit(2L, "b", "B", "PUBLIC", "h2", "B", 0, "both hit", 0.88, 0.82, 0.0);
        VectorSearchHit kwOnlyTop = new VectorSearchHit(3L, "c", "C", "PUBLIC", "h3", "C", 0, "kw only", 0.2, 0.95, 0.0);

        List<VectorSearchHit> fused = PgVectorStoreService.fuseRankings(
                List.of(vecOnlyTop, bothSecond),
                List.of(kwOnlyTop, bothSecond),
                3
        );

        assertThat(fused).hasSize(3);
        assertThat(fused.getFirst().docId()).isEqualTo(2L);
        assertThat(fused.getFirst().rrfScore())
                .isEqualTo(PgVectorStoreService.computeRrfScore(2, 2));
        assertThat(fused.get(1).rrfScore())
                .isEqualTo(PgVectorStoreService.computeRrfScore(1, null));
    }

    /**
     * 验证普通用户无权绑定或读取 PRIVATE 文档，管理员可正常访问。
     */
    @Test
    void privateDocAccessIsolatedBetweenRegularUserAndAdmin() {
        AiSessionService sessionService = new AiSessionService(
                sessionMapper, messageMapper, docNodeMapper, modelConfigService);
        DocNode privateDoc = DocNode.builder()
                .id(101L)
                .nodeType(DocConstants.NODE_TYPE_DOC)
                .slug("secret-note")
                .title("私密笔记")
                .visibility(DocConstants.VISIBILITY_PRIVATE)
                .isPublished(true)
                .deletedTs(0L)
                .build();
        when(docNodeMapper.selectById(101L)).thenReturn(privateDoc);

        assertThatThrownBy(() -> sessionService.requireAccessibleDoc(101L, false))
                .isInstanceOf(BizException.class)
                .extracting(ex -> ((BizException) ex).getErrorCode())
                .isEqualTo(ErrorCodeConstants.AI_DOC_NOT_ACCESSIBLE);

        DocNode allowed = sessionService.requireAccessibleDoc(101L, true);
        assertThat(allowed.getId()).isEqualTo(101L);
    }

    /**
     * 验证 Agent 只读工具在普通用户权限下拒绝返回 PRIVATE 文档正文，在管理员权限下正常返回并收集引用。
     */
    @Test
    void toolkitGetNoteContentEnforcesVisibilityIsolation() {
        DocNode privateDoc = DocNode.builder()
                .id(202L)
                .nodeType(DocConstants.NODE_TYPE_DOC)
                .slug("admin-only")
                .title("站长内部笔记")
                .visibility(DocConstants.VISIBILITY_PRIVATE)
                .isPublished(true)
                .deletedTs(0L)
                .build();
        DocContent content = DocContent.builder()
                .docId(202L)
                .publishedContent("内部架构密钥配置说明")
                .build();
        when(docNodeMapper.selectById(202L)).thenReturn(privateDoc);
        when(docContentMapper.selectById(202L)).thenReturn(content);

        AiSettingsDTO settings = AiSettingsDTO.builder().directDocMaxChars(4000).topK(6).build();

        KnowledgeAgentToolkit userToolkit = new KnowledgeAgentToolkit(
                10L, false, settings, pgVectorStoreService, modelConfigService,
                clientFactory, aiUsageService, searchService, docNodeMapper, docContentMapper);
        assertThat(userToolkit.getNoteContent("202")).contains("无权访问");
        assertThat(userToolkit.getCollectedCitations()).isEmpty();

        KnowledgeAgentToolkit adminToolkit = new KnowledgeAgentToolkit(
                1L, true, settings, pgVectorStoreService, modelConfigService,
                clientFactory, aiUsageService, searchService, docNodeMapper, docContentMapper);
        assertThat(adminToolkit.getNoteContent("202")).contains("内部架构密钥配置说明");
        assertThat(adminToolkit.getCollectedCitations()).hasSize(1);
    }

    /**
     * 验证知识库与联网协同模式在联网就绪与未就绪两种状态下的提示词构造语义。
     */
    @Test
    void promptBuilderRespectsWebSearchReadyFlag() {
        String webReadyPrompt = AiPromptBuilder.buildAllKnowledgeSystemPrompt(true, "请使用条目化表达。", true);
        assertThat(webReadyPrompt)
                .contains("知识库 + 联网协同原则")
                .contains("web_search")
                .contains("请使用条目化表达。")
                .doesNotContain("严格知识库模式");

        String fallbackPrompt = AiPromptBuilder.buildSingleDocSystemPrompt(
                "Vue 3 指南", "vue-3", false, "", true, "文章片段内容");
        assertThat(fallbackPrompt)
                .contains("知识库 + 联网协同原则")
                .contains("通用技术知识")
                .contains("节选片段")
                .contains("文章片段内容")
                .doesNotContain("严格知识库模式");
    }
}
