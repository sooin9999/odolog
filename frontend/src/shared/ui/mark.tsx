import { cn } from '@/shared/ui/cn'

/**
 * 앱 아이콘(favicon.svg)과 같은 자동차 마크. 헤더 로고 자리
 * 색은 currentColor. 창과 바퀴 둘레는 비워 바탕이 보임. iOS CarMark 와 같은 좌표
 */
export function CarMark({ className }: { className?: string }) {
  return (
    // 차가 폭을 꽉 채우게 32 칸 중 가운데 28 칸만
    <svg viewBox="2 3 28 28" className={cn('size-5', className)} fill="currentColor" aria-hidden="true">
      <path
        fillRule="evenodd"
        d="M2 20V15L8 13.5L12 8H20L24 13.5L30 15V20H27A5 5 0 0 0 19 20H13A5 5 0 0 0 5 20ZM13 10H19L22 14H10Z"
      />
      <circle cx="9" cy="23" r="3" />
      <circle cx="23" cy="23" r="3" />
    </svg>
  )
}
