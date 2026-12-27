package com.zhige.module.doc.controller;

import com.zhige.common.api.Result;
import com.zhige.module.doc.dto.CreateDocNodeRequest;
import com.zhige.module.doc.dto.MoveDocNodeRequest;
import com.zhige.module.doc.dto.UpdateDocNodeRequest;
import com.zhige.module.doc.service.DocTreeService;
import com.zhige.module.doc.vo.DocTreeNodeVO;
import com.zhige.security.UserContext;
import com.zhige.security.annotation.RequireAuth;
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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.util.List;

@RestController
@RequestMapping("/api/books/{bookId}")
@RequiredArgsConstructor
public class DocTreeController {

    private final DocTreeService docTreeService;

    @RequireAuth
    @GetMapping("/tree")
    public Result<List<DocTreeNodeVO>> getTree(@PathVariable Long bookId) {
        return Result.ok(docTreeService.getTree(UserContext.requireUserId(), bookId));
    }

    @RequireAuth
    @PostMapping("/nodes")
    public Result<DocTreeNodeVO> createNode(
            @PathVariable Long bookId,
            @Valid @RequestBody CreateDocNodeRequest request
    ) {
        return Result.ok(docTreeService.createNode(UserContext.requireUserId(), bookId, request));
    }

    @RequireAuth
    @PostMapping(value = "/nodes/import-md", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public Result<DocTreeNodeVO> importMarkdown(
            @PathVariable Long bookId,
            @RequestParam("file") MultipartFile file,
            @RequestParam(value = "parentId", required = false) String parentId
    ) {
        return Result.ok(docTreeService.importMarkdown(UserContext.requireUserId(), bookId, file, parentId));
    }

    @RequireAuth
    @PutMapping("/nodes/{nodeId}")
    public Result<DocTreeNodeVO> updateNode(
            @PathVariable Long bookId,
            @PathVariable Long nodeId,
            @Valid @RequestBody UpdateDocNodeRequest request
    ) {
        return Result.ok(docTreeService.updateNode(UserContext.requireUserId(), bookId, nodeId, request));
    }

    @RequireAuth
    @PutMapping("/nodes/{nodeId}/move")
    public Result<List<DocTreeNodeVO>> moveNode(
            @PathVariable Long bookId,
            @PathVariable Long nodeId,
            @Valid @RequestBody MoveDocNodeRequest request
    ) {
        return Result.ok(docTreeService.moveNode(UserContext.requireUserId(), bookId, nodeId, request));
    }

    @RequireAuth
    @DeleteMapping("/nodes/{nodeId}")
    public Result<Void> deleteNode(
            @PathVariable Long bookId,
            @PathVariable Long nodeId
    ) {
        docTreeService.deleteNode(UserContext.requireUserId(), bookId, nodeId);
        return Result.ok();
    }
}
