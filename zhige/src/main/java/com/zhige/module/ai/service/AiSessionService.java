package com.zhige.module.ai.service;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.zhige.common.api.ErrorCodeConstants;
import com.zhige.common.exception.BizException;
import com.zhige.common.mybatis.core.query.LambdaQueryWrapperX;
import com.zhige.module.ai.constant.AiConstants;
import com.zhige.module.ai.dto.CreateAiSessionRequest;
import com.zhige.module.ai.dto.UpdateAiSessionRequest;
import com.zhige.module.ai.entity.AiMessage;
import com.zhige.module.ai.entity.AiModelConfig;
import com.zhige.module.ai.entity.AiSession;
import com.zhige.module.ai.enums.AiScopeType;
import com.zhige.module.ai.mapper.AiMessageMapper;
import com.zhige.module.ai.mapper.AiSessionMapper;
import com.zhige.module.ai.vo.AiCitationVO;
import com.zhige.module.ai.vo.AiMessageVO;
import com.zhige.module.ai.vo.AiSessionVO;
import com.zhige.module.ai.vo.AiToolStepVO;
import com.zhige.module.doc.constant.DocConstants;
import com.zhige.module.doc.entity.DocNode;
import com.zhige.module.doc.mapper.DocNodeMapper;
import com.zhige.module.doc.service.NoteReaderService;
import com.zhige.security.UserPrincipal;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.json.JsonMapper;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Objects;

/**
 * AI 对话会话与消息历史管理服务。
 * <p>
 * 强制按当前用户 ID 隔离所有会话与消息读写权限，并在绑定单篇文档时校验文档可见性隔离规则。
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class AiSessionService {

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();
    private static final TypeReference<List<AiCitationVO>> CITATIONS_TYPE = new TypeReference<>() {};
    private static final TypeReference<List<AiToolStepVO>> STEPS_TYPE = new TypeReference<>() {};

    private final AiSessionMapper sessionMapper;
    private final AiMessageMapper messageMapper;
    private final DocNodeMapper docNodeMapper;
    private final AiModelConfigService modelConfigService;

    /**
     * 查询当前登录用户的全部 AI 对话会话（按最近活跃时间倒序）。
     *
     * @param userId 当前用户 ID
     * @return 会话视图对象列表
     */
    public List<AiSessionVO> listUserSessions(Long userId) {
        List<AiSession> sessions = sessionMapper.selectList(new LambdaQueryWrapperX<AiSession>()
                .eq(AiSession::getUserId, userId)
                .orderByDesc(AiSession::getLastMessageAt)
                .orderByDesc(AiSession::getId));
        if (CollUtil.isEmpty(sessions)) {
            return List.of();
        }
        return sessions.stream().map(this::toSessionVO).toList();
    }

    /**
     * 创建新的 AI 对话会话并校验绑定文档可见性权限。
     *
     * @param principal 当前登录用户主体
     * @param request   创建会话请求
     * @return 新建会话视图对象
     */
    @Transactional(rollbackFor = Exception.class)
    public AiSessionVO createSession(UserPrincipal principal, CreateAiSessionRequest request) {
        AiScopeType scopeType = AiScopeType.parseOrDefault(request == null ? null : request.getScopeType());
        if (scopeType == null) {
            throw new BizException(ErrorCodeConstants.withMsg(
                    ErrorCodeConstants.AI_SESSION_PARAM_INVALID, "问答范围仅支持 DOC 或 ALL"));
        }

        Long docId = null;
        String docSlug = null;
        String docTitle = null;
        if (scopeType == AiScopeType.DOC) {
            Long requestedDocId = parseOptionalId(request.getDocId(), "文档 ID 格式不正确");
            if (requestedDocId == null) {
                throw new BizException(ErrorCodeConstants.withMsg(
                        ErrorCodeConstants.AI_SESSION_PARAM_INVALID, "当前文章模式必须指定 docId"));
            }
            DocNode docNode = requireAccessibleDoc(requestedDocId, principal.isAdmin());
            docId = docNode.getId();
            docSlug = docNode.getSlug();
            docTitle = docNode.getTitle();
        }

        Long modelConfigId = parseOptionalId(request == null ? null : request.getModelConfigId(), "模型配置 ID 格式不正确");
        if (modelConfigId != null) {
            AiModelConfig cfg = modelConfigService.requireById(modelConfigId);
            if (!AiConstants.MODEL_TYPE_CHAT.equals(cfg.getModelType())) {
                throw new BizException(ErrorCodeConstants.AI_MODEL_NOT_FOUND);
            }
        }

        String defaultTitle = scopeType == AiScopeType.DOC && StrUtil.isNotBlank(docTitle)
                ? StrUtil.maxLength("关于《" + docTitle + "》", AiConstants.MAX_SESSION_TITLE_LENGTH)
                : "新对话";
        String title = StrUtil.isNotBlank(request == null ? null : request.getTitle())
                ? StrUtil.maxLength(request.getTitle().trim(), AiConstants.MAX_SESSION_TITLE_LENGTH)
                : defaultTitle;

        LocalDateTime now = LocalDateTime.now();
        AiSession session = AiSession.builder()
                .userId(principal.userId())
                .title(title)
                .scopeType(scopeType.name())
                .docId(docId)
                .docSlug(docSlug)
                .docTitle(docTitle)
                .modelConfigId(modelConfigId)
                .strictKbOnly(false)
                .lastMessageAt(now)
                .build();
        sessionMapper.insert(session);
        return toSessionVO(session);
    }

    /**
     * 更新指定会话的标题、模型偏好或严格知识库开关。
     *
     * @param userId    当前用户 ID
     * @param sessionId 目标会话 ID
     * @param request   更新请求
     * @return 更新后的会话视图对象
     */
    @Transactional(rollbackFor = Exception.class)
    public AiSessionVO updateSession(Long userId, Long sessionId, UpdateAiSessionRequest request) {
        AiSession session = requireOwnedSession(userId, sessionId);
        if (request == null) {
            return toSessionVO(session);
        }
        AiSession patch = new AiSession();
        patch.setId(session.getId());
        if (request.getTitle() != null) {
            String trimmed = request.getTitle().trim();
            if (trimmed.isEmpty() || trimmed.length() > AiConstants.MAX_SESSION_TITLE_LENGTH) {
                throw new BizException(ErrorCodeConstants.withMsg(
                        ErrorCodeConstants.AI_SESSION_PARAM_INVALID, "会话标题长度需在 1 到 128 个字符之间"));
            }
            patch.setTitle(trimmed);
        }
        if (request.getModelConfigId() != null) {
            if (StrUtil.isBlank(request.getModelConfigId())) {
                patch.setModelConfigId(null);
            } else {
                Long modelId = parseOptionalId(request.getModelConfigId(), "模型配置 ID 格式不正确");
                AiModelConfig cfg = modelConfigService.requireById(modelId);
                if (!AiConstants.MODEL_TYPE_CHAT.equals(cfg.getModelType())) {
                    throw new BizException(ErrorCodeConstants.AI_MODEL_NOT_FOUND);
                }
                patch.setModelConfigId(modelId);
            }
        }
        if (request.getStrictKbOnly() != null) {
            patch.setStrictKbOnly(request.getStrictKbOnly());
        }
        sessionMapper.updateById(patch);
        return toSessionVO(requireOwnedSession(userId, sessionId));
    }

    /**
     * 删除指定会话及其名下全部历史消息。
     *
     * @param userId    当前用户 ID
     * @param sessionId 待删除会话 ID
     */
    @Transactional(rollbackFor = Exception.class)
    public void deleteSession(Long userId, Long sessionId) {
        requireOwnedSession(userId, sessionId);
        messageMapper.delete(new LambdaQueryWrapperX<AiMessage>()
                .eq(AiMessage::getSessionId, sessionId)
                .eq(AiMessage::getUserId, userId));
        sessionMapper.deleteById(sessionId);
        log.info("已删除 AI 会话及消息：userId={}, sessionId={}", userId, sessionId);
    }

    /**
     * 获取指定会话的完整消息历史列表（按时间升序）。
     *
     * @param userId    当前用户 ID
     * @param sessionId 目标会话 ID
     * @return 消息视图对象列表
     */
    public List<AiMessageVO> listSessionMessages(Long userId, Long sessionId) {
        requireOwnedSession(userId, sessionId);
        List<AiMessage> messages = messageMapper.selectList(new LambdaQueryWrapperX<AiMessage>()
                .eq(AiMessage::getSessionId, sessionId)
                .eq(AiMessage::getUserId, userId)
                .orderByAsc(AiMessage::getCreatedAt)
                .orderByAsc(AiMessage::getId));
        if (CollUtil.isEmpty(messages)) {
            return List.of();
        }
        return messages.stream().map(this::toMessageVO).toList();
    }

    /**
     * 强制加载当前用户拥有的会话，不存在或越权时统一抛出未找到异常。
     *
     * @param userId    当前用户 ID
     * @param sessionId 会话 ID
     * @return 会话实体
     */
    public AiSession requireOwnedSession(Long userId, Long sessionId) {
        if (userId == null || sessionId == null) {
            throw new BizException(ErrorCodeConstants.AI_SESSION_NOT_FOUND);
        }
        AiSession session = sessionMapper.selectById(sessionId);
        if (session == null || !Objects.equals(session.getUserId(), userId)) {
            throw new BizException(ErrorCodeConstants.AI_SESSION_NOT_FOUND);
        }
        return session;
    }

    /**
     * 校验当前用户是否有权读取指定文档并基于其进行 AI 问答。
     * <p>
     * 仅管理员可访问 {@code PRIVATE} 或未发布草稿；普通用户仅允许访问未删除、已发布且 {@code PUBLIC} 的文档。
     *
     * @param docId        文档节点 ID
     * @param allowPrivate 当前用户是否具备管理员私密文档访问权
     * @return 校验通过的文档节点实体
     * @throws BizException 文档不存在或无权访问时抛出
     */
    public DocNode requireAccessibleDoc(Long docId, boolean allowPrivate) {
        if (docId == null) {
            throw new BizException(ErrorCodeConstants.DOC_NOT_FOUND);
        }
        DocNode node = docNodeMapper.selectById(docId);
        if (node == null
                || !Long.valueOf(0L).equals(node.getDeletedTs())
                || !DocConstants.NODE_TYPE_DOC.equals(node.getNodeType())) {
            throw new BizException(ErrorCodeConstants.DOC_NOT_FOUND);
        }
        boolean published = Boolean.TRUE.equals(node.getIsPublished());
        boolean isPublic = DocConstants.VISIBILITY_PUBLIC.equals(NoteReaderService.effectiveVisibility(node));
        if (!allowPrivate && (!published || !isPublic)) {
            throw new BizException(ErrorCodeConstants.AI_DOC_NOT_ACCESSIBLE);
        }
        return node;
    }

    /**
     * 解析可选的雪花长整型字符串 ID。
     *
     * @param rawId        原始 ID 字符串
     * @param errorMessage 非法格式时的错误提示
     * @return 解析后的长整型 ID；输入为空白时返回 {@code null}
     */
    public Long parseOptionalId(String rawId, String errorMessage) {
        if (StrUtil.isBlank(rawId)) {
            return null;
        }
        try {
            long value = Long.parseLong(rawId.trim());
            if (value <= 0) {
                throw new BizException(ErrorCodeConstants.withMsg(ErrorCodeConstants.BAD_REQUEST, errorMessage));
            }
            return value;
        } catch (NumberFormatException ex) {
            throw new BizException(ErrorCodeConstants.withMsg(ErrorCodeConstants.BAD_REQUEST, errorMessage));
        }
    }

    /**
     * 将会话实体转换为对外视图对象。
     *
     * @param session 会话实体
     * @return 会话视图对象
     */
    public AiSessionVO toSessionVO(AiSession session) {
        return AiSessionVO.builder()
                .id(String.valueOf(session.getId()))
                .title(session.getTitle())
                .scopeType(session.getScopeType())
                .docId(session.getDocId() == null ? null : String.valueOf(session.getDocId()))
                .docSlug(session.getDocSlug())
                .docTitle(session.getDocTitle())
                .modelConfigId(session.getModelConfigId() == null ? null : String.valueOf(session.getModelConfigId()))
                .strictKbOnly(Boolean.TRUE.equals(session.getStrictKbOnly()))
                .lastMessageAt(session.getLastMessageAt() != null ? session.getLastMessageAt() : session.getUpdatedAt())
                .build();
    }

    /**
     * 将消息实体转换为对外视图对象（含引用与工具步骤 JSON 反序列化）。
     *
     * @param msg 消息实体
     * @return 消息视图对象
     */
    public AiMessageVO toMessageVO(AiMessage msg) {
        return AiMessageVO.builder()
                .id(String.valueOf(msg.getId()))
                .sessionId(String.valueOf(msg.getSessionId()))
                .role(msg.getRole())
                .content(StrUtil.nullToEmpty(msg.getContent()))
                .reasoningContent(StrUtil.emptyToNull(msg.getReasoningContent()))
                .citations(parseCitations(msg.getCitationsJson()))
                .toolSteps(parseSteps(msg.getToolStepsJson()))
                .modelConfigId(msg.getModelConfigId() == null ? null : String.valueOf(msg.getModelConfigId()))
                .modelName(StrUtil.nullToEmpty(msg.getModelName()))
                .promptTokens(msg.getPromptTokens() == null ? 0 : msg.getPromptTokens())
                .completionTokens(msg.getCompletionTokens() == null ? 0 : msg.getCompletionTokens())
                .totalTokens(msg.getTotalTokens() == null ? 0 : msg.getTotalTokens())
                .status(StrUtil.blankToDefault(msg.getStatus(), AiConstants.MSG_STATUS_COMPLETED))
                .createdAt(msg.getCreatedAt())
                .build();
    }

    /**
     * 安全反序列化引用来源列表 JSON。
     *
     * @param json 原始 JSON 字符串
     * @return 引用列表
     */
    private List<AiCitationVO> parseCitations(String json) {
        if (StrUtil.isBlank(json)) {
            return List.of();
        }
        try {
            List<AiCitationVO> list = JSON_MAPPER.readValue(json, CITATIONS_TYPE);
            return list == null ? List.of() : list;
        } catch (Exception ex) {
            log.warn("解析 AI 消息引用 JSON 失败：{}", ex.getMessage());
            return List.of();
        }
    }

    /**
     * 安全反序列化工具执行步骤列表 JSON。
     *
     * @param json 原始 JSON 字符串
     * @return 工具步骤列表
     */
    private List<AiToolStepVO> parseSteps(String json) {
        if (StrUtil.isBlank(json)) {
            return List.of();
        }
        try {
            List<AiToolStepVO> list = JSON_MAPPER.readValue(json, STEPS_TYPE);
            return list == null ? List.of() : list;
        } catch (Exception ex) {
            log.warn("解析 AI 消息工具步骤 JSON 失败：{}", ex.getMessage());
            return List.of();
        }
    }
}
