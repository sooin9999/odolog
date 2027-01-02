import { cleanup, fireEvent, screen, waitFor } from '@testing-library/react'
import { MemoryRouter, Route, Routes, useLocation } from 'react-router'
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest'

import { AcceptTransferPage } from '@/features/transfers/AcceptTransferPage'
import type { TransferPreviewResponse } from '@/features/transfers/api/types'
import { ApiError } from '@/shared/api/client'
import { answerDialog, renderWithProviders } from '@/shared/lib/renderWithProviders'

vi.mock('@/features/transfers/api/endpoints', () => ({ previewTransfer: vi.fn(), acceptTransfer: vi.fn() }))
const { previewTransfer, acceptTransfer } = await import('@/features/transfers/api/endpoints')

const sale: TransferPreviewResponse = {
  purpose: 'SALE',
  manufacturer: '현대',
  modelName: '아반떼',
  plateNumber: '12가3456',
  ownerNickname: '파는이',
  mine: false,
  plateTaken: false,
  currency: null,
  contents: { maintenanceRecords: 4, customTypeRecords: 0, fuelRecords: 0, expenses: 0, renewals: 0 },
}
const family: TransferPreviewResponse = { ...sale, purpose: 'FAMILY', ownerNickname: '엄마', currency: 'USD' }

function Where() {
  const { pathname, search } = useLocation()
  return <p data-testid="where">{pathname + search}</p>
}

function renderPage(path = '/vehicle-transfers/accept?token=abc') {
  return renderWithProviders(
    <MemoryRouter initialEntries={[path]}>
      <Routes>
        <Route path="/vehicle-transfers/accept" element={<><AcceptTransferPage /><Where /></>} />
        <Route path="/vehicles/:id" element={<Where />} />
      </Routes>
    </MemoryRouter>,
  )
}

describe('AcceptTransferPage', () => {
  afterEach(cleanup)
  beforeEach(() => {
    vi.mocked(previewTransfer).mockReset()
    vi.mocked(acceptTransfer).mockReset()
    vi.mocked(acceptTransfer).mockResolvedValue({ id: 'VEH000000009' })
  })

  it('무엇을 받는지 보여 주고, 눌러야 수락해 그 차로 간다', async () => {
    vi.mocked(previewTransfer).mockResolvedValue(sale)
    const { queryClient } = renderPage()
    queryClient.setQueryData(['service-types'], 'stale')

    expect(await screen.findByText('현대 아반떼')).toBeTruthy()
    expect(screen.getByText('4건')).toBeTruthy()
    expect(acceptTransfer).not.toHaveBeenCalled()
    await waitFor(() => expect(screen.getByTestId('where').textContent).toBe('/vehicle-transfers/accept'))

    fireEvent.click(screen.getByRole('button', { name: '수락하기' }))
    await waitFor(() => expect(screen.getByTestId('where').textContent).toBe('/vehicles/VEH000000009'))
    expect(acceptTransfer).toHaveBeenCalledWith('abc', false)
    expect(queryClient.getQueryData(['service-types'])).toBeUndefined()
  })

  it('중고인데 같은 번호판이 있으면 물어본 뒤에만 내 차에 더한다', async () => {
    vi.mocked(previewTransfer).mockResolvedValue({ ...sale, plateTaken: true })
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: '내 차에 더하기' }))
    await answerDialog('취소')
    expect(acceptTransfer).not.toHaveBeenCalled()

    fireEvent.click(screen.getByRole('button', { name: '내 차에 더하기' }))
    await answerDialog('내 차에 더하기')
    await waitFor(() => expect(acceptTransfer).toHaveBeenCalledWith('abc', true))
  })

  it('안내를 본 뒤 같은 번호판을 등록했으면 거절을 받고 더할지 묻는 화면으로 바뀐다', async () => {
    vi.mocked(previewTransfer).mockResolvedValueOnce(sale).mockResolvedValue({ ...sale, plateTaken: true })
    vi.mocked(acceptTransfer).mockRejectedValueOnce(new ApiError(409, '중복', { code: 'PLATE_DUPLICATE' }))
    renderPage()
    fireEvent.click(await screen.findByRole('button', { name: '수락하기' }))
    expect(await screen.findByRole('button', { name: '내 차에 더하기' })).toBeTruthy()
  })

  it('가족은 통화가 다르면 미리 알리고, 같은 번호판이 있으면 수락 버튼이 없다', async () => {
    vi.mocked(previewTransfer).mockResolvedValue(family)
    const first = renderPage()
    expect(await screen.findByText(/USD 그대로입니다.*KRW/)).toBeTruthy()
    expect(screen.getByRole('button', { name: '수락하기' })).toBeTruthy()
    first.unmount()

    vi.mocked(previewTransfer).mockResolvedValue({ ...family, currency: 'KRW', plateTaken: true })
    renderPage()
    expect(await screen.findByText(/같은 번호판의 차가 이미 있어 수락할 수 없습니다/)).toBeTruthy()
    expect(screen.queryByText(/그대로입니다/)).toBeNull()
    expect(screen.queryByRole('button')).toBeNull()
  })

  it('내가 보낸 링크면 수락 버튼이 없고, 만료된 링크는 이유를 말한다', async () => {
    vi.mocked(previewTransfer).mockResolvedValue({ ...sale, mine: true })
    const first = renderPage()
    expect(await screen.findByText(/내가 보낸 이전 링크입니다/)).toBeTruthy()
    expect(screen.queryByRole('button')).toBeNull()
    first.unmount()

    vi.mocked(previewTransfer).mockRejectedValue(new ApiError(404, '만료', { code: 'TRANSFER_LINK_INVALID' }))
    renderPage()
    expect((await screen.findByRole('alert')).textContent).toBe('차량 이전 링크가 만료되었거나 이미 사용되었습니다.')
  })
})
