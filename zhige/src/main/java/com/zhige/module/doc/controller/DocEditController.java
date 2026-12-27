package com.zhige.module.doc.controller;

import com.zhige.common.api.Result;
import com.zhige.module.doc.dto.PublishDocRequest;
import com.zhige.module.doc.dto.SaveDraftRequest;
import com.zhige.module.doc.service.DocEditService;
import com.zhige.module.doc.vo.DocDraftVO;
import com.zhige.module.doc.vo.DocPublishVO;
import com.zhige.module.doc.vo.DocVersionDetailVO;
import com.zhige.module.doc.vo.DocVersionSummaryVO;
import com.zhige.security.UserContext;
import com.zhige.security.annotation.RequireAuth;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/docs/{docId}")
@RequiredArgsConstructor
public class DocEditController {

    private final DocEditService docEditService;

    @RequireAuth
    @GetMapping("/draft")
    public Result<DocDraftVO> getDraft(@PathVariable Long docId) {
        return Result.ok(docEditService.getDraft(UserContext.requireUserId(), docId));
    }

    @RequireAuth
    @PutMapping("/draft")
    public Result<DocDraftVO> saveDraft(
            @PathVariable Long docId,
            @Valid @RequestBody SaveDraftRequest request
    ) {
        return Result.ok(docEditService.saveDraft(UserContext.requireUserId(), docId, request));
    }

    @RequireAuth
    @PostMapping("/publish")
    public Result<DocPublishVO> publish(
            @PathVariable Long docId,
            @Valid @RequestBody(required = false) PublishDocRequest request
    ) {
        return Result.ok(docEditService.publish(UserContext.requireUserId(), docId, request));
    }

    @RequireAuth
    @GetMapping("/versions")
    public Result<List<DocVersionSummaryVO>> listVersions(@PathVariable Long docId) {
        return Result.ok(docEditService.listVersions(UserContext.requireUserId(), docId));
    }

    @RequireAuth
    @GetMapping("/versions/{versionId}")
    public Result<DocVersionDetailVO> getVersionDetail(
            @PathVariable Long docId,
            @PathVariable Long versionId
    ) {
        return Result.ok(docEditService.getVersionDetail(UserContext.requireUserId(), docId, versionId));
    }

    @RequireAuth
    @PostMapping("/versions/{versionId}/restore")
    public Result<DocDraftVO> restoreVersion(
            @PathVariable Long docId,
            @PathVariable Long versionId
    ) {
        return Result.ok(docEditService.restoreVersion(UserContext.requireUserId(), docId, versionId));
    }
}
