/**
 * 文件存储器类型数值编码（与后端 {@code FileStorageEnum} 保持一致）。
 */
export const FILE_STORAGE_TYPE = {
  /** 数据库存储 */
  DB: 1,
  /** 本地磁盘存储 */
  LOCAL: 10,
  /** FTP 服务器 */
  FTP: 11,
  /** SFTP 服务器 */
  SFTP: 12,
  /** S3 兼容对象存储 */
  S3: 20,
  /** CloudFlare ImgBed 开源图床 */
  CF_IMGBED: 30,
} as const

/** 文件存储器类型编码联合类型 */
export type FileStorageType = (typeof FILE_STORAGE_TYPE)[keyof typeof FILE_STORAGE_TYPE]

/** 下拉框存储器类型选项定义 */
export interface FileStorageOption {
  /** 存储器数值编码 */
  value: FileStorageType
  /** 存储器中文名称 */
  label: string
  /** 存储器简称 */
  code: string
  /** 简短适用场景描述 */
  description: string
}

/** 支持的文件存储器选项列表 */
export const FILE_STORAGE_OPTIONS: readonly FileStorageOption[] = [
  {
    value: FILE_STORAGE_TYPE.CF_IMGBED,
    label: '自定义 Web 图床',
    code: 'CF_IMGBED',
    description: '兼容 PicGo web-uploader 协议与 CloudFlare ImgBed，填写上传 API 地址即可对接，图片自动按 yyyyMMddHHmmss 重命名',
  },
  {
    value: FILE_STORAGE_TYPE.LOCAL,
    label: '本地磁盘存储',
    code: 'LOCAL',
    description: '将图片直接保存在服务端本地目录，通过后端接口动态读取',
  },
  {
    value: FILE_STORAGE_TYPE.S3,
    label: 'S3 兼容对象存储',
    code: 'S3',
    description: '兼容 MinIO、Silo、阿里云 OSS、腾讯云 COS、七牛云、华为云与 AWS S3',
  },
  {
    value: FILE_STORAGE_TYPE.DB,
    label: '数据库存储',
    code: 'DB',
    description: '将文件二进制内容保存在 MySQL 数据库中，适合极简零依赖部署',
  },
  {
    value: FILE_STORAGE_TYPE.FTP,
    label: 'FTP 服务器',
    code: 'FTP',
    description: '通过标准 FTP 协议上传与读取远程文件服务器',
  },
  {
    value: FILE_STORAGE_TYPE.SFTP,
    label: 'SFTP 服务器',
    code: 'SFTP',
    description: '通过 SSH/SFTP 加密通道上传与读取远程文件服务器',
  },
] as const

/** 数据库存储配置参数 */
export interface DbStorageConfig {
  /** 自定义访问域名（留空默认使用站内相对路径） */
  domain: string
}

/** 本地磁盘存储配置参数 */
export interface LocalStorageConfig {
  /** 本地存储根目录路径 */
  basePath: string
  /** 自定义访问域名（留空默认使用站内相对路径） */
  domain: string
}

/** FTP 连接模式枚举 */
export type FtpConnectionMode = 'Passive' | 'Active'

/** FTP 存储配置参数 */
export interface FtpStorageConfig {
  /** FTP 远程存储基础目录 */
  basePath: string
  /** 自定义访问域名（留空默认使用站内相对路径） */
  domain: string
  /** FTP 主机地址 */
  host: string
  /** FTP 端口 */
  port: number
  /** FTP 用户名 */
  username: string
  /** FTP 密码 */
  password: string
  /** FTP 连接模式 */
  mode: FtpConnectionMode
}

/** SFTP 存储配置参数 */
export interface SftpStorageConfig {
  /** SFTP 远程存储基础目录 */
  basePath: string
  /** 自定义访问域名（留空默认使用站内相对路径） */
  domain: string
  /** SFTP 主机地址 */
  host: string
  /** SFTP 端口 */
  port: number
  /** SFTP 用户名 */
  username: string
  /** SFTP 密码 */
  password: string
}

/** S3 兼容对象存储配置参数 */
export interface S3StorageConfig {
  /** S3 节点地址 */
  endpoint: string
  /** 自定义访问域名（CDN 域名；七牛云必填） */
  domain: string
  /** 存储桶名称 */
  bucket: string
  /** Access Key */
  accessKey: string
  /** Access Secret */
  accessSecret: string
  /** 是否启用 Path-Style 访问风格 */
  enablePathStyleAccess: boolean
  /** 是否公开访问（关闭时将由后端代理读取私有桶） */
  enablePublicAccess: boolean
  /** 区域标识（可选，留空自动从节点地址识别） */
  region: string
}

/** 自定义 Web 图床配置参数（对齐 PicGo web-uploader 协议） */
export interface CfImgBedStorageConfig {
  /** 图床上传 API 完整地址（如 https://img.example.com/upload?authCode=xxx） */
  endpoint: string
  /** POST 文件字段名（默认 file） */
  paramName: string
  /** 响应 JSON 图片链接提取路径（默认 0.src） */
  jsonPath: string
  /** 可选自定义请求头（JSON 对象格式，如 {"Authorization":"Bearer xxx"}） */
  customHeader: string
  /** 可选自定义 URL 前缀（返回相对路径时用于拼接，留空自动使用 API 地址域名） */
  domain: string
}

/** 具体存储器配置参数联合类型 */
export type FileClientConfigMap = Record<string, unknown>

/** 后端返回的文件存储配置条目 */
export interface FileConfigItem {
  /** 配置主键 ID */
  id: string
  /** 配置名称 */
  name: string
  /** 存储器类型数值编码 */
  storage: FileStorageType
  /** 存储器英文类型代码 */
  storageCode: string
  /** 存储器中文名称 */
  storageLabel: string
  /** 备注说明 */
  remark: string
  /** 是否为当前主配置 */
  master: boolean
  /** 具体存储器参数对象 */
  config: FileClientConfigMap
  /** 创建时间 */
  createdAt: string
  /** 最近更新时间 */
  updatedAt: string
}

/** 新增或更新文件存储配置的请求体 */
export interface FileConfigSavePayload {
  /** 配置名称 */
  name: string
  /** 存储器类型编码（新建必填，更新时不可修改） */
  storage?: FileStorageType
  /** 备注说明 */
  remark?: string
  /** 具体存储器参数对象 */
  config: FileClientConfigMap
}

/** 测试文件存储配置返回的访问结果 */
export interface FileConfigTestResult {
  /** 测试上传生成的图片访问 URL */
  url: string
}
