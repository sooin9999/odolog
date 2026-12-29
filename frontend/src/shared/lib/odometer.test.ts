import { describe, expect, it } from 'vitest'

import { looksBigJump, looksPast } from './odometer'

describe('looksPast — 기존보다 작은 값', () => {
  it('기존보다 1km 라도 작으면 과거 기록', () => {
    expect(looksPast(44_999, 45_000)).toBe(true)
  })

  it('기존과 같으면 과거가 아니다', () => {
    expect(looksPast(45_000, 45_000)).toBe(false)
  })

  it('빈 칸(NaN)은 판정하지 않는다', () => {
    expect(looksPast(Number.NaN, 45_000)).toBe(false)
  })
})

describe('looksBigJump — 오타로 보이는 급증', () => {
  it('한 번에 3천km 이상 늘면 확인', () => {
    expect(looksBigJump(48_000, 45_000)).toBe(true)
    expect(looksBigJump(47_999, 45_000)).toBe(false)
  })

  it('많이 달린 차의 앞자리 오타도, 새 차의 자릿수 오타도 잡는다', () => {
    expect(looksBigJump(5_000, 500)).toBe(true)
    expect(looksBigJump(95_000, 45_000)).toBe(true)
  })

  it('몇 배로 늘어도 3천km 미만이면 묻지 않는다 — 새 차 오탐 방지', () => {
    expect(looksBigJump(300, 100)).toBe(false)
    expect(looksBigJump(3_500, 1_000)).toBe(false)
  })

  it('기존 값 0 은 첫 입력이라 경고하지 않는다', () => {
    expect(looksBigJump(120_000, 0)).toBe(false)
  })

  it('빈 칸(NaN)은 판정하지 않는다', () => {
    expect(looksBigJump(Number.NaN, 5_000)).toBe(false)
  })
})
