import type { MessageApi } from 'naive-ui'

let messageApi: MessageApi | null = null

/** 由 AppBridge 在 NMessageProvider 内部注册全局消息实例 */
export function registerMessageApi(api: MessageApi): void {
  messageApi = api
}

export function toastSuccess(content: string): void {
  messageApi?.success(content)
}

export function toastWarning(content: string): void {
  messageApi?.warning(content)
}

export function toastError(content: string): void {
  messageApi?.error(content)
}

export function toastInfo(content: string): void {
  messageApi?.info(content)
}
