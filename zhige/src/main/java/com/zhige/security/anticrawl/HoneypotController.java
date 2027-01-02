package com.zhige.security.anticrawl;

import com.zhige.common.api.Result;
import io.swagger.v3.oas.annotations.Hidden;
import jakarta.servlet.http.HttpServletRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 反爬虫蜜罐诱捕控制器。
 * <p>
 * 注册扫描器与链接跟随爬虫高频探测的伪装导出与站点地图接口，
 * 任何客户端访问这些接口均会被立即识别为恶意爬取行为并触发 24 小时 IP 自动封禁。
 */
@Hidden
@RestController
@RequiredArgsConstructor
public class HoneypotController {

    private final AntiCrawlService antiCrawlService;

    /**
     * 诱捕尝试批量导出或拉取全站目录/备份数据的恶意爬虫请求。
     *
     * @param request 当前 HTTP 请求
     * @return 不会正常返回，始终抛出封禁异常
     */
    @RequestMapping({
            "/api/notes/export",
            "/api/notes/all",
            "/api/sitemap.json",
            "/api/backup/dump"
    })
    public Result<Void> trap(HttpServletRequest request) {
        String clientIp = antiCrawlService.resolveClientIp(request);
        antiCrawlService.handleHoneypotHit(clientIp, request.getRequestURI());
        return Result.ok();
    }
}
