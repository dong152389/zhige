import type { MessageApi } from 'naive-ui'

let messageApi: MessageApi | null = null

/**
 * 由 AppBridge 在 NMessageProvider 内部注册全局消息实例。
 *
 * @param api Naive UI 提供的消息提示 API 实例
 */
export function registerMessageApi(api: MessageApi): void {
  messageApi = api
}

/**
 * 弹出成功提示消息。
 *
 * @param content 提示文案
 */
export function toastSuccess(content: string): void {
  messageApi?.success(content)
}

/**
 * 弹出警告提示消息。
 *
 * @param content 提示文案
 */
export function toastWarning(content: string): void {
  messageApi?.warning(content)
}

/**
 * 弹出错误提示消息。
 *
 * @param content 提示文案
 */
export function toastError(content: string): void {
  messageApi?.error(content)
}

/**
 * 弹出常规信息提示消息。
 *
 * @param content 提示文案
 */
export function toastInfo(content: string): void {
  messageApi?.info(content)
}
