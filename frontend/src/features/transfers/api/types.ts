/** 백엔드 transfer DTO 대응. 백엔드 변경 시 함께 수정 */

/** 넘기는 목적. 무엇이 넘어가는지를 정함. 순서가 고르는 칸의 순서 */
export const TRANSFER_PURPOSES = ['SALE', 'FAMILY'] as const
export type TransferPurpose = (typeof TRANSFER_PURPOSES)[number]

export interface TransferRequest {
  email: string
  purpose: TransferPurpose
  /** 중고만. 내가 만든 정비 종류와 그 기록도 함께 */
  includeCustomTypes: boolean
  /** 가족만. 넘긴 뒤 공유받은 사람으로 남음 */
  keepSharing: boolean
}

export interface TransferContents {
  /** 만든 종류의 기록도 포함 */
  maintenanceRecords: number
  customTypeRecords: number
  fuelRecords: number
  expenses: number
  renewals: number
}

export interface TransferStatusResponse {
  /** 수락을 기다리는 요청. 없으면 null */
  pending: PendingTransfer | null
  contents: TransferContents
}

export interface PendingTransfer {
  email: string
  purpose: TransferPurpose
  includeCustomTypes: boolean
  keepSharing: boolean
  /** 'YYYY-MM-DDTHH:mm:ss' 서버 시각 */
  expiresAt: string
}

export interface TransferPreviewResponse {
  purpose: TransferPurpose
  manufacturer: string
  modelName: string
  plateNumber: string
  ownerNickname: string
  /** 내가 보낸 요청의 링크를 연 경우 */
  mine: boolean
  /** 내 차에 같은 번호판이 있음. 중고는 그 차에 더할지 묻고 가족은 수락할 수 없음 */
  plateTaken: boolean
  /** 가족 기록의 통화. 중고는 금액이 없어 null */
  currency: string | null
  /** 실제로 받는 수 */
  contents: TransferContents
}

/** 수락 응답. 차량 기능을 import 하지 않으려고 필요한 칸만 */
export interface ReceivedVehicle {
  id: string
}
