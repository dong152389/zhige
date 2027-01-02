package com.zhige.module.recycle.controller;

import com.zhige.common.api.Result;
import com.zhige.module.recycle.dto.RecycleActionRequest;
import com.zhige.module.recycle.service.RecycleService;
import com.zhige.module.recycle.vo.RecycleNodeVO;
import com.zhige.security.annotation.RequireAdmin;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 回收站接口控制器，提供已删除节点的列表查询、恢复与彻底清除能力。
 */
@Tag(name = "回收站管理", description = "已删除目录节点查询、恢复与彻底清理接口")
@RestController
@RequestMapping("/api/recycle")
@RequireAdmin
@RequiredArgsConstructor
public class RecycleController {

    private final RecycleService recycleService;

    /**
     * 查询回收站中所有主动删除的根节点及其连带子节点统计信息。
     *
     * @return 回收站条目视图列表
     */
    @Operation(summary = "查询回收站节点列表")
    @GetMapping
    public Result<List<RecycleNodeVO>> getRecycleNodes() {
        return Result.ok(recycleService.getRecycleNodes());
    }

    /**
     * 恢复回收站中指定的主动删除节点及同批次连带删除的子树。
     *
     * @param request 回收站操作请求体（包含待恢复条目 ID）
     * @return 统一成功响应
     */
    @Operation(summary = "恢复回收站节点及连带子树")
    @PostMapping("/restore")
    public Result<Void> restore(@Valid @RequestBody RecycleActionRequest request) {
        recycleService.restoreNode(request);
        return Result.ok();
    }

    /**
     * 彻底物理删除回收站中指定的主动删除节点及其同批次连带子节点、正文与历史版本。
     *
     * @param itemId 待彻底删除的条目 ID 字符串
     * @return 统一成功响应
     */
    @Operation(summary = "彻底删除回收站节点")
    @DeleteMapping("/purge")
    public Result<Void> purge(
            @Parameter(description = "待彻底删除的回收站条目 ID 字符串", example = "1001")
            @RequestParam String itemId
    ) {
        recycleService.purgeNode(itemId);
        return Result.ok();
    }
}
