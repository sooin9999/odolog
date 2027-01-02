import { cleanup, fireEvent, screen, waitFor } from '@testing-library/react'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import type { TransferStatusResponse } from '@/features/transfers/api/types'
import { TransferCard } from '@/features/transfers/components/TransferCard'
import { answerDialog, renderWithProviders } from '@/shared/lib/renderWithProviders'

vi.mock('@/features/transfers/api/endpoints', () => ({
  fetchTransfer: vi.fn(),
  requestTransfer: vi.fn(),
  cancelTransfer: vi.fn(),
}))
const { fetchTransfer, requestTransfer, cancelTransfer } = await import('@/features/transfers/api/endpoints')

const status: TransferStatusResponse = {
  pending: null,
  contents: { maintenanceRecords: 5, customTypeRecords: 2, fuelRecords: 7, expenses: 3, renewals: 0 },
}
const pending = {
  email: 'new@odolog.com',
  purpose: 'SALE' as const,
  includeCustomTypes: false,
  keepSharing: false,
  expiresAt: '2027-01-09T09:00:00',
}

const submitButton = () => screen.getByRole('button', { name: '이전 요청 보내기' }) as HTMLButtonElement

async function choose(name: RegExp) {
  fireEvent.click(await screen.findByRole('radio', { name }))
}

describe('TransferCard', () => {
  afterEach(cleanup)
  beforeEach(() => {
    for (const fn of [fetchTransfer, requestTransfer, cancelTransfer]) vi.mocked(fn).mockReset()
    vi.mocked(requestTransfer).mockResolvedValue(undefined)
  })

  it('목적을 고르기 전에는 이메일 칸이 없다', async () => {
    vi.mocked(fetchTransfer).mockResolvedValue(status)
    renderWithProviders(<TransferCard vehicleId="V1" />)
    await screen.findByRole('radio', { name: /중고로 팔아요/ })
    expect(screen.queryByLabelText('받는 사람의 이메일')).toBeNull()
  })

  it('중고는 만든 종류를 함께 넘길지 답해야 보낼 수 있고, 건수가 답을 따라 바뀐다', async () => {
    vi.mocked(fetchTransfer).mockResolvedValue(status)
    renderWithProviders(<TransferCard vehicleId="V1" />)
    await choose(/중고로 팔아요/)
    fireEvent.change(screen.getByLabelText('받는 사람의 이메일'), { target: { value: ' new@odolog.com ' } })

    expect(submitButton().disabled).toBe(true)
    expect(screen.getByText('3건')).toBeTruthy()
    // 넘기지 않는 주유·지출은 넘어가는 기록에 없음
    expect(screen.queryByText('주유·충전')).toBeNull()

    await choose(/함께 이전/)
    expect(screen.getByText('5건')).toBeTruthy()
    fireEvent.click(submitButton())
    await answerDialog('이전 요청 보내기')

    await waitFor(() =>
      expect(requestTransfer).toHaveBeenCalledWith('V1', {
        email: 'new@odolog.com',
        purpose: 'SALE',
        includeCustomTypes: true,
        keepSharing: false,
      }),
    )
    expect(await screen.findByText(/new@odolog.com 로 이전 링크를 보냈습니다/)).toBeTruthy()
  })

  it('가족은 만든 종류를 묻지 않고 모든 기록을 세며, 함께 쓰기를 고를 수 있다', async () => {
    vi.mocked(fetchTransfer).mockResolvedValue(status)
    renderWithProviders(<TransferCard vehicleId="V1" />)
    await choose(/가족에게 넘겨요/)

    expect(screen.queryByText(/함께 이전할까요/)).toBeNull()
    expect(screen.getByText('7건')).toBeTruthy()
    fireEvent.click(screen.getByLabelText('넘긴 뒤에도 함께 쓰기'))
    fireEvent.change(screen.getByLabelText('받는 사람의 이메일'), { target: { value: 'kid@odolog.com' } })
    fireEvent.click(submitButton())
    await answerDialog('이전 요청 보내기')

    await waitFor(() =>
      expect(requestTransfer).toHaveBeenCalledWith('V1', {
        email: 'kid@odolog.com',
        purpose: 'FAMILY',
        includeCustomTypes: false,
        keepSharing: true,
      }),
    )
  })

  it('확인 창에서 취소하면 보내지 않는다', async () => {
    vi.mocked(fetchTransfer).mockResolvedValue(status)
    renderWithProviders(<TransferCard vehicleId="V1" />)
    await choose(/가족에게 넘겨요/)
    fireEvent.change(screen.getByLabelText('받는 사람의 이메일'), { target: { value: 'kid@odolog.com' } })
    fireEvent.click(submitButton())
    await answerDialog('취소')
    expect(requestTransfer).not.toHaveBeenCalled()
  })

  it('기다리는 요청이 있으면 폼 대신 그 주소·목적·기한과 취소를 보인다', async () => {
    vi.mocked(fetchTransfer).mockResolvedValueOnce({ ...status, pending }).mockResolvedValue(status)
    vi.mocked(cancelTransfer).mockResolvedValue(undefined)
    renderWithProviders(<TransferCard vehicleId="V1" />)

    expect(await screen.findByText('new@odolog.com')).toBeTruthy()
    expect(screen.getByText(/중고로 팔아요 · 수락 기다림 · 2027\. 1\. 9\.까지/)).toBeTruthy()
    expect(screen.queryByRole('radio')).toBeNull()

    fireEvent.click(screen.getByRole('button', { name: '요청 취소' }))
    await answerDialog('요청 취소')
    await waitFor(() => expect(cancelTransfer).toHaveBeenCalledWith('V1'))
    expect(await screen.findByRole('radio', { name: /중고로 팔아요/ })).toBeTruthy()
  })

  it('다시 읽기가 실패해도 적던 폼은 그대로 남는다', async () => {
    vi.mocked(fetchTransfer).mockResolvedValueOnce(status).mockRejectedValue(new Error('연결 끊김'))
    const { queryClient } = renderWithProviders(<TransferCard vehicleId="V1" />)
    await choose(/가족에게 넘겨요/)
    fireEvent.change(screen.getByLabelText('받는 사람의 이메일'), { target: { value: 'kid@odolog.com' } })
    await queryClient.invalidateQueries()
    await waitFor(() => expect(vi.mocked(fetchTransfer).mock.calls.length).toBeGreaterThan(1))
    expect((screen.getByLabelText('받는 사람의 이메일') as HTMLInputElement).value).toBe('kid@odolog.com')
  })
})
