import { http } from '@/api/http'
import type { HealthPayload } from '@/types/api'

/**
 * 调用后端健康检查接口（GET /api/health）
 * 兼容后端返回 Result<HealthPayload> 或简单对象/字符串。
 *
 * @returns 服务健康状态及检索/存储提供方信息
 */
export async function getHealth(): Promise<HealthPayload> {
  return http.get<HealthPayload>('/health', {
    skipAuth: true,
    skipAuthRefresh: true,
    timeout: 4_000,
  })
}
