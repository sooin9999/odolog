import { api } from '@/shared/api/client'
import type {
  ReceivedVehicle,
  TransferPreviewResponse,
  TransferRequest,
  TransferStatusResponse,
} from '@/features/transfers/api/types'

/** 차량 이전 엔드포인트. 요청·취소는 주인만, 수락은 받은 사람 */

const basePath = (vehicleId: string) => `/api/vehicles/${vehicleId}/transfer`

export function fetchTransfer(vehicleId: string) {
  return api.get<TransferStatusResponse>(basePath(vehicleId))
}

/** 가입된 주소든 아니든 204 */
export function requestTransfer(vehicleId: string, request: TransferRequest) {
  return api.post<void>(basePath(vehicleId), request)
}

export function cancelTransfer(vehicleId: string) {
  return api.del(basePath(vehicleId))
}

/** 토큰은 URL 이 아니라 본문으로(주소는 로그에 남음) */
export function previewTransfer(token: string) {
  return api.post<TransferPreviewResponse>('/api/vehicle-transfers/preview', { token })
}

/** mergeIntoExisting: 같은 번호판의 내 차에 정비 이력을 더하는 데 동의 */
export function acceptTransfer(token: string, mergeIntoExisting: boolean) {
  return api.post<ReceivedVehicle>('/api/vehicle-transfers/accept', { token, mergeIntoExisting })
}
