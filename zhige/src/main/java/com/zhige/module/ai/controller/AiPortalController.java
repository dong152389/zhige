package com.zhige.module.ai.controller;

import com.zhige.common.api.Result;
import com.zhige.module.ai.dto.AiChatStreamRequest;
import com.zhige.module.ai.dto.CreateAiSessionRequest;
import com.zhige.module.ai.dto.UpdateAiSessionRequest;
import com.zhige.module.ai.service.AiChatService;
import com.zhige.module.ai.service.AiSessionService;
import com.zhige.module.ai.vo.AiMessageVO;
import com.zhige.module.ai.vo.AiPortalMetaVO;
import com.zhige.module.ai.vo.AiSessionVO;
import com.zhige.security.UserContext;
import com.zhige.security.UserPrincipal;
import com.zhige.security.annotation.RequireAuth;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.nio.charset.StandardCharsets;
import java.util.List;

/**
 * 门户端 AI 知识库问答控制器（需登录访问）。
 */
@Tag(name = "AI 知识库门户", description = "面向登录用户的 AI 知识库会话与流式问答接口")
@RestController
@RequestMapping("/api/ai")
@RequireAuth
@RequiredArgsConstructor
public class AiPortalController {

    private final AiChatService aiChatService;
    private final AiSessionService aiSessionService;

    /**
     * 获取门户端 AI 功能开关、向量库状态与可选对话模型列表。
     *
     * @return AI 门户元信息
     */
    @Operation(summary = "获取 AI 门户元信息")
    @GetMapping("/meta")
    public Result<AiPortalMetaVO> getMeta() {
        return Result.ok(aiChatService.getPortalMeta());
    }

    /**
     * 查询当前登录用户的历史对话会话列表。
     *
     * @return 会话列表
     */
    @Operation(summary = "查询历史对话会话列表")
    @GetMapping("/sessions")
    public Result<List<AiSessionVO>> listSessions() {
        return Result.ok(aiSessionService.listUserSessions(UserContext.requireUserId()));
    }

    /**
     * 创建新的 AI 对话会话。
     *
     * @param request 会话创建参数
     * @return 新建会话概要
     */
    @Operation(summary = "创建 AI 对话会话")
    @PostMapping("/sessions")
    public Result<AiSessionVO> createSession(@Valid @RequestBody CreateAiSessionRequest request) {
        return Result.ok(aiSessionService.createSession(UserContext.requireUser(), request));
    }

    /**
     * 更新指定会话的标题、模型偏好或严格知识库开关。
     *
     * @param sessionId 会话 ID
     * @param request   更新参数
     * @return 更新后的会话概要
     */
    @Operation(summary = "更新 AI 对话会话")
    @PutMapping("/sessions/{sessionId}")
    public Result<AiSessionVO> updateSession(
            @Parameter(description = "AI 对话会话 ID", example = "1001")
            @PathVariable Long sessionId,
            @Valid @RequestBody UpdateAiSessionRequest request
    ) {
        return Result.ok(aiSessionService.updateSession(UserContext.requireUserId(), sessionId, request));
    }

    /**
     * 删除指定会话及其全部历史消息。
     *
     * @param sessionId 会话 ID
     * @return 空成功响应
     */
    @Operation(summary = "删除 AI 对话会话")
    @DeleteMapping("/sessions/{sessionId}")
    public Result<Void> deleteSession(
            @Parameter(description = "AI 对话会话 ID", example = "1001")
            @PathVariable Long sessionId
    ) {
        aiSessionService.deleteSession(UserContext.requireUserId(), sessionId);
        return Result.ok();
    }

    /**
     * 获取指定会话的完整消息历史（含思考过程、引用来源与工具步骤）。
     *
     * @param sessionId 会话 ID
     * @return 消息列表
     */
    @Operation(summary = "查询会话消息历史")
    @GetMapping("/sessions/{sessionId}/messages")
    public Result<List<AiMessageVO>> listSessionMessages(
            @Parameter(description = "AI 对话会话 ID", example = "1001")
            @PathVariable Long sessionId
    ) {
        return Result.ok(aiSessionService.listSessionMessages(UserContext.requireUserId(), sessionId));
    }

    /**
     * 发起流式 AI 知识库问答（SSE 事件：session / step / reasoning / delta / citations / done / error）。
     *
     * @param request  流式问答请求参数
     * @param response HTTP 响应对象（用于关闭代理缓冲，保障流式实时推送）
     * @return SSE 事件流发射器
     */
    @Operation(summary = "发起流式 AI 知识库问答（SSE）")
    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter streamChat(@Valid @RequestBody AiChatStreamRequest request, HttpServletResponse response) {
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        response.setContentType("text/event-stream;charset=UTF-8");
        response.setHeader("X-Accel-Buffering", "no");
        response.setHeader("Cache-Control", "no-cache, no-store, no-transform, must-revalidate");
        response.setHeader("Pragma", "no-cache");
        response.setHeader("Content-Encoding", "identity");
        UserPrincipal principal = UserContext.requireUser();
        return aiChatService.streamChat(principal, request);
    }
}
