import { http } from '@/api/http'
import type {
  FileConfigItem,
  FileConfigSavePayload,
  FileConfigTestResult,
} from '@/types/fileConfig'

/**
 * 获取全部文件存储配置列表（GET /api/file-configs）。
 *
 * @returns 按主配置优先排列的存储配置列表
 */
export async function listFileConfigs(): Promise<FileConfigItem[]> {
  return http.get<FileConfigItem[]>('/file-configs')
}

/**
 * 获取单个文件存储配置详情（GET /api/file-configs/:id）。
 *
 * @param id 存储配置 ID
 * @returns 存储配置详情
 */
export async function getFileConfig(id: string): Promise<FileConfigItem> {
  return http.get<FileConfigItem>(`/file-configs/${id}`)
}

/**
 * 新增文件存储配置（POST /api/file-configs）。
 *
 * @param payload 新增配置请求体
 * @returns 创建完成的存储配置对象
 */
export async function createFileConfig(payload: FileConfigSavePayload): Promise<FileConfigItem> {
  return http.post<FileConfigItem, FileConfigSavePayload>('/file-configs', payload)
}

/**
 * 更新指定文件存储配置（PUT /api/file-configs/:id）。
 *
 * @param id 目标存储配置 ID
 * @param payload 更新配置请求体
 * @returns 更新后的存储配置对象
 */
export async function updateFileConfig(
  id: string,
  payload: FileConfigSavePayload,
): Promise<FileConfigItem> {
  return http.put<FileConfigItem, FileConfigSavePayload>(`/file-configs/${id}`, payload)
}

/**
 * 将指定文件存储配置设为主配置（PUT /api/file-configs/:id/master）。
 *
 * @param id 目标存储配置 ID
 * @returns 异步完成 Promise
 */
export async function setMasterFileConfig(id: string): Promise<void> {
  await http.put<void>(`/file-configs/${id}/master`)
}

/**
 * 删除指定的非主文件存储配置（DELETE /api/file-configs/:id）。
 *
 * @param id 目标存储配置 ID
 * @returns 异步完成 Promise
 */
export async function deleteFileConfig(id: string): Promise<void> {
  await http.delete<void>(`/file-configs/${id}`)
}

/**
 * 测试指定文件存储配置的上传连通性（POST /api/file-configs/:id/test）。
 *
 * @param id 目标存储配置 ID
 * @returns 测试上传生成的图片访问地址
 */
export async function testFileConfig(id: string): Promise<FileConfigTestResult> {
  return http.post<FileConfigTestResult>(`/file-configs/${id}/test`, undefined, {
    timeout: 30_000,
  })
}
