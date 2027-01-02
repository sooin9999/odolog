import { cleanup, screen } from '@testing-library/react'
import { afterEach, expect, it, vi } from 'vitest'

import { ReadOnlyPhotos } from '@/features/photos/components/RecordPhotos'
import { renderWithProviders } from '@/shared/lib/renderWithProviders'

vi.mock('@/features/photos/api/endpoints', () => ({
  fetchPhotos: vi.fn(async () => [
    { id: 'P1', recordId: 'R1' },
    { id: 'P2', recordId: 'R2' },
  ]),
  fetchPhotoContent: vi.fn(async () => new Blob(['x'], { type: 'image/jpeg' })),
  uploadPhoto: vi.fn(),
  deletePhoto: vi.fn(),
}))

afterEach(cleanup)

it('지난 차량의 행은 그 기록의 사진만 열 수 있게 보이고, 올리기·지우기는 없다', async () => {
  renderWithProviders(<ReadOnlyPhotos vehicleId="V1" recordId="R1" count={1} />)
  expect(await screen.findByRole('button')).toBeTruthy()
  expect(screen.getAllByRole('button')).toHaveLength(1)
})
