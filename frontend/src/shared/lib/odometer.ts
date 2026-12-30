// 주행거리 입력 판정 규칙. 주유·정비·주행거리 갱신 폼 공용

/** 이만큼 한 번에 늘면 저장 전에 확인. iOS OdometerCheck 와 같은 값 */
export const BIG_JUMP_KM = 3_000

/** 기존보다 작은 값 = 과거 기록 또는 계기판 교체 */
export function looksPast(value: number, base: number) {
  return Number.isFinite(value) && value < base
}

/**
 * 오타로 보이는 급증. 한 번에 3천km 이상 증가
 * 주행거리 갱신으로 올린 값은 정정으로만 복구되어 감소보다 위험
 * 배수 조건 없음. 많이 달린 차의 앞자리 오타(45,000 → 95,000) 누락 방지
 * 기존 값 0 은 제외(첫 입력)
 */
export function looksBigJump(value: number, base: number) {
  if (!Number.isFinite(value) || base <= 0) {
    return false
  }

  return value - base >= BIG_JUMP_KM
}
