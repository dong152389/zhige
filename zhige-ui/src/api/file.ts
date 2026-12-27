import { http } from '@/api/http'
import type { FileUploadResult } from '@/types/doc'

/** 上传图片文件（POST /api/files/upload，后端校验真实文件头魔数与体积上限） */
export async function uploadImage(file: File): Promise<FileUploadResult> {
  const formData = new FormData()
  formData.append('file', file)
  return http.post<FileUploadResult, FormData>('/files/upload', formData, {
    headers: {
      'Content-Type': 'multipart/form-data',
    },
    timeout: 30_000,
  })
}
