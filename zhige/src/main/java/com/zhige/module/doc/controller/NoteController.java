package com.zhige.module.doc.controller;

import com.zhige.common.api.Result;
import com.zhige.module.doc.dto.CreateDocNodeRequest;
import com.zhige.module.doc.dto.MoveDocNodeRequest;
import com.zhige.module.doc.dto.PublishDocRequest;
import com.zhige.module.doc.dto.SaveDraftRequest;
import com.zhige.module.doc.dto.UpdateDocNodeRequest;
import com.zhige.module.doc.service.NoteEditService;
import com.zhige.module.doc.service.NoteReaderService;
import com.zhige.module.doc.service.NoteTreeService;
import com.zhige.module.doc.vo.DocVersionDetailVO;
import com.zhige.module.doc.vo.DocVersionSummaryVO;
import com.zhige.module.doc.vo.NoteDetailVO;
import com.zhige.module.doc.vo.NoteDraftVO;
import com.zhige.module.doc.vo.NotePublishVO;
import com.zhige.module.doc.vo.NoteTaxonomiesVO;
import com.zhige.module.doc.vo.NoteTreeNodeVO;
import com.zhige.security.UserContext;
import com.zhige.security.annotation.RequireAdmin;
import com.zhige.security.annotation.RequireAuth;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

/**
 * 文档与目录树控制器，提供阅读查询、目录节点管理、Markdown 导入、草稿编辑、发布及历史版本接口。
 */
@Tag(name = "文档与目录树", description = "文档阅读、目录节点管理、Markdown 导入、草稿编辑、发布与版本回滚接口")
@RestController
@RequestMapping("/api/notes")
@RequiredArgsConstructor
public class NoteController {

    private final NoteReaderService noteReaderService;
    private final NoteTreeService noteTreeService;
    private final NoteEditService noteEditService;

    /**
     * 获取全站目录树结构（需登录后访问；仅管理员可见未发布草稿与私密节点）。
     *
     * @return 目录树根节点列表
     */
    @Operation(summary = "获取全站目录树")
    @RequireAuth
    @GetMapping("/tree")
    public Result<List<NoteTreeNodeVO>> getTree() {
        return Result.ok(noteReaderService.getTree(UserContext.isAdmin()));
    }

    /**
     * 获取编辑器自动补全所需的全部分类与标签汇总（仅管理员可访问）。
     *
     * @return 分类与标签汇总对象
     */
    @Operation(summary = "获取全部分类与标签")
    @RequireAdmin
    @GetMapping("/taxonomies")
    public Result<NoteTaxonomiesVO> getTaxonomies() {
        return Result.ok(noteReaderService.getTaxonomies());
    }

    /**
     * 根据路径标识（slug）获取文档阅读详情（需登录后访问；仅管理员可读私密或未发布文档）。
     *
     * @param slug 文档路径标识
     * @return 文档正文、大纲、面包屑及上下篇导航信息
     */
    @Operation(summary = "按 Slug 获取文档详情")
    @RequireAuth
    @GetMapping("/by-slug/{slug}")
    public Result<NoteDetailVO> getBySlug(
            @Parameter(description = "文档路径标识（slug）", example = "getting-started")
            @PathVariable String slug
    ) {
        return Result.ok(noteReaderService.getNoteBySlug(slug, UserContext.isAdmin()));
    }

    /**
     * 创建新的目录节点（文档、分组或外链，仅管理员可操作）。
     *
     * @param request 节点创建请求参数
     * @return 创建完成后的目录节点视图对象
     */
    @Operation(summary = "创建目录节点")
    @RequireAdmin
    @PostMapping("/nodes")
    public Result<NoteTreeNodeVO> createNode(@Valid @RequestBody CreateDocNodeRequest request) {
        return Result.ok(noteTreeService.createNode(request));
    }

    /**
     * 导入单个 Markdown 文件并创建为未发布的文档节点（仅管理员可操作）。
     *
     * @param file       上传的 `.md` 或 `.markdown` 文件
     * @param parentId   目标父节点 ID（为空或 0 时挂载在顶层）
     * @param visibility 可见性（`PUBLIC` 或 `PRIVATE`，可选）
     * @return 导入生成的文档节点视图对象
     */
    @Operation(summary = "导入 Markdown 文档")
    @RequireAdmin
    @PostMapping("/nodes/import-md")
    public Result<NoteTreeNodeVO> importMarkdown(
            @Parameter(description = "上传的 Markdown 文件（仅支持 .md 或 .markdown）")
            @RequestParam("file") MultipartFile file,
            @Parameter(description = "目标父节点 ID（为空或 0 时挂载在顶层目录）")
            @RequestParam(value = "parentId", required = false) String parentId,
            @Parameter(description = "文档可见性（PUBLIC 或 PRIVATE，可选）", example = "PUBLIC")
            @RequestParam(value = "visibility", required = false) String visibility
    ) {
        return Result.ok(noteTreeService.importMarkdown(file, parentId, visibility));
    }

    /**
     * 更新指定目录节点的基础属性（仅管理员可操作）。
     *
     * @param nodeId  目标节点 ID
     * @param request 节点更新请求参数
     * @return 更新后的目录节点视图对象
     */
    @Operation(summary = "更新目录节点属性")
    @RequireAdmin
    @PutMapping("/nodes/{nodeId}")
    public Result<NoteTreeNodeVO> updateNode(
            @Parameter(description = "目标目录节点 ID", example = "1001")
            @PathVariable Long nodeId,
            @Valid @RequestBody UpdateDocNodeRequest request
    ) {
        return Result.ok(noteTreeService.updateNode(nodeId, request));
    }

    /**
     * 移动目录节点到指定父节点及排序位置（仅管理员可操作）。
     *
     * @param nodeId  待移动节点 ID
     * @param request 移动目标父节点与插入索引参数
     * @return 移动完成后的完整目录树
     */
    @Operation(summary = "移动目录节点")
    @RequireAdmin
    @PutMapping("/nodes/{nodeId}/move")
    public Result<List<NoteTreeNodeVO>> moveNode(
            @Parameter(description = "待移动的目录节点 ID", example = "1001")
            @PathVariable Long nodeId,
            @Valid @RequestBody MoveDocNodeRequest request
    ) {
        return Result.ok(noteTreeService.moveNode(nodeId, request));
    }

    /**
     * 逻辑删除指定目录节点及其下级子节点（仅管理员可操作）。
     *
     * @param nodeId 待删除节点 ID
     * @return 空成功响应
     */
    @Operation(summary = "逻辑删除目录节点")
    @RequireAdmin
    @DeleteMapping("/nodes/{nodeId}")
    public Result<Void> deleteNode(
            @Parameter(description = "待逻辑删除的目录节点 ID", example = "1001")
            @PathVariable Long nodeId
    ) {
        noteTreeService.deleteNode(nodeId);
        return Result.ok();
    }

    /**
     * 获取指定文档的编辑草稿详情（仅管理员可操作）。
     *
     * @param docId 文档 ID
     * @return 文档草稿视图对象
     */
    @Operation(summary = "获取文档编辑草稿")
    @RequireAdmin
    @GetMapping("/{docId}/draft")
    public Result<NoteDraftVO> getDraft(
            @Parameter(description = "文档 ID", example = "1001")
            @PathVariable Long docId
    ) {
        return Result.ok(noteEditService.getDraft(docId));
    }

    /**
     * 保存文档草稿内容及可选元数据（仅管理员可操作）。
     *
     * @param docId   文档 ID
     * @param request 草稿保存请求参数
     * @return 保存后的文档草稿视图对象
     */
    @Operation(summary = "保存文档编辑草稿")
    @RequireAdmin
    @PutMapping("/{docId}/draft")
    public Result<NoteDraftVO> saveDraft(
            @Parameter(description = "文档 ID", example = "1001")
            @PathVariable Long docId,
            @Valid @RequestBody SaveDraftRequest request
    ) {
        return Result.ok(noteEditService.saveDraft(docId, request));
    }

    /**
     * 放弃未发布的草稿修改，将草稿还原为当前已发布版本并清除未发布改动标记（仅管理员可操作）。
     *
     * @param docId 文档 ID
     * @return 还原后的文档草稿视图对象
     */
    @Operation(summary = "放弃未发布草稿修改")
    @RequireAdmin
    @PostMapping("/{docId}/draft/discard")
    public Result<NoteDraftVO> discardDraft(
            @Parameter(description = "文档 ID", example = "1001")
            @PathVariable Long docId
    ) {
        return Result.ok(noteEditService.discardDraft(docId));
    }

    /**
     * 发布指定文档的当前草稿内容并生成版本快照（仅管理员可操作）。
     *
     * @param docId   文档 ID
     * @param request 发布参数（备注、可见性、分类、标签，可选）
     * @return 发布结果视图对象
     */
    @Operation(summary = "发布文档并生成版本快照")
    @RequireAdmin
    @PostMapping("/{docId}/publish")
    public Result<NotePublishVO> publish(
            @Parameter(description = "文档 ID", example = "1001")
            @PathVariable Long docId,
            @Valid @RequestBody(required = false) PublishDocRequest request
    ) {
        return Result.ok(noteEditService.publish(UserContext.requireUserId(), docId, request));
    }

    /**
     * 查询指定文档的历史版本摘要列表（按版本号倒序，最多 50 版，仅管理员可访问）。
     *
     * @param docId 文档 ID
     * @return 历史版本摘要列表
     */
    @Operation(summary = "查询文档历史版本列表")
    @RequireAdmin
    @GetMapping("/{docId}/versions")
    public Result<List<DocVersionSummaryVO>> listVersions(
            @Parameter(description = "文档 ID", example = "1001")
            @PathVariable Long docId
    ) {
        return Result.ok(noteEditService.listVersions(docId));
    }

    /**
     * 查询指定文档某个历史版本的完整正文详情（仅管理员可访问）。
     *
     * @param docId     文档 ID
     * @param versionId 历史版本 ID
     * @return 历史版本详情视图对象
     */
    @Operation(summary = "查询历史版本正文详情")
    @RequireAdmin
    @GetMapping("/{docId}/versions/{versionId}")
    public Result<DocVersionDetailVO> getVersionDetail(
            @Parameter(description = "文档 ID", example = "1001")
            @PathVariable Long docId,
            @Parameter(description = "历史版本 ID", example = "2001")
            @PathVariable Long versionId
    ) {
        return Result.ok(noteEditService.getVersionDetail(docId, versionId));
    }

    /**
     * 将指定历史版本的内容回滚恢复至文档草稿（仅管理员可操作）。
     *
     * @param docId     文档 ID
     * @param versionId 历史版本 ID
     * @return 恢复后的文档草稿视图对象
     */
    @Operation(summary = "恢复历史版本到草稿")
    @RequireAdmin
    @PostMapping("/{docId}/versions/{versionId}/restore")
    public Result<NoteDraftVO> restoreVersion(
            @Parameter(description = "文档 ID", example = "1001")
            @PathVariable Long docId,
            @Parameter(description = "待恢复的历史版本 ID", example = "2001")
            @PathVariable Long versionId
    ) {
        return Result.ok(noteEditService.restoreVersion(docId, versionId));
    }
}
