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
import com.zhige.security.annotation.RequireAuth;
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

@RestController
@RequestMapping("/api/notes")
@RequiredArgsConstructor
public class NoteController {

    private final NoteReaderService noteReaderService;
    private final NoteTreeService noteTreeService;
    private final NoteEditService noteEditService;

    @GetMapping("/tree")
    public Result<List<NoteTreeNodeVO>> getTree() {
        return Result.ok(noteReaderService.getTree(UserContext.getUserId() != null));
    }

    @RequireAuth
    @GetMapping("/taxonomies")
    public Result<NoteTaxonomiesVO> getTaxonomies() {
        return Result.ok(noteReaderService.getTaxonomies());
    }

    @GetMapping("/by-slug/{slug}")
    public Result<NoteDetailVO> getBySlug(@PathVariable String slug) {
        return Result.ok(noteReaderService.getNoteBySlug(slug, UserContext.getUserId() != null));
    }

    @RequireAuth
    @PostMapping("/nodes")
    public Result<NoteTreeNodeVO> createNode(@Valid @RequestBody CreateDocNodeRequest request) {
        return Result.ok(noteTreeService.createNode(request));
    }

    @RequireAuth
    @PostMapping("/nodes/import-md")
    public Result<NoteTreeNodeVO> importMarkdown(
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "parentId", required = false) String parentId,
            @RequestParam(value = "visibility", required = false) String visibility
    ) {
        return Result.ok(noteTreeService.importMarkdown(file, parentId, visibility));
    }

    @RequireAuth
    @PutMapping("/nodes/{nodeId}")
    public Result<NoteTreeNodeVO> updateNode(
            @PathVariable Long nodeId,
            @Valid @RequestBody UpdateDocNodeRequest request
    ) {
        return Result.ok(noteTreeService.updateNode(nodeId, request));
    }

    @RequireAuth
    @PutMapping("/nodes/{nodeId}/move")
    public Result<List<NoteTreeNodeVO>> moveNode(
            @PathVariable Long nodeId,
            @Valid @RequestBody MoveDocNodeRequest request
    ) {
        return Result.ok(noteTreeService.moveNode(nodeId, request));
    }

    @RequireAuth
    @DeleteMapping("/nodes/{nodeId}")
    public Result<Void> deleteNode(@PathVariable Long nodeId) {
        noteTreeService.deleteNode(nodeId);
        return Result.ok();
    }

    @RequireAuth
    @GetMapping("/{docId}/draft")
    public Result<NoteDraftVO> getDraft(@PathVariable Long docId) {
        return Result.ok(noteEditService.getDraft(docId));
    }

    @RequireAuth
    @PutMapping("/{docId}/draft")
    public Result<NoteDraftVO> saveDraft(
            @PathVariable Long docId,
            @Valid @RequestBody SaveDraftRequest request
    ) {
        return Result.ok(noteEditService.saveDraft(docId, request));
    }

    @RequireAuth
    @PostMapping("/{docId}/publish")
    public Result<NotePublishVO> publish(
            @PathVariable Long docId,
            @Valid @RequestBody(required = false) PublishDocRequest request
    ) {
        return Result.ok(noteEditService.publish(UserContext.requireUserId(), docId, request));
    }

    @RequireAuth
    @GetMapping("/{docId}/versions")
    public Result<List<DocVersionSummaryVO>> listVersions(@PathVariable Long docId) {
        return Result.ok(noteEditService.listVersions(docId));
    }

    @RequireAuth
    @GetMapping("/{docId}/versions/{versionId}")
    public Result<DocVersionDetailVO> getVersionDetail(
            @PathVariable Long docId,
            @PathVariable Long versionId
    ) {
        return Result.ok(noteEditService.getVersionDetail(docId, versionId));
    }

    @RequireAuth
    @PostMapping("/{docId}/versions/{versionId}/restore")
    public Result<NoteDraftVO> restoreVersion(
            @PathVariable Long docId,
            @PathVariable Long versionId
    ) {
        return Result.ok(noteEditService.restoreVersion(docId, versionId));
    }
}
