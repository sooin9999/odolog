import { useState } from 'react'
import { useNavigate } from 'react-router'
import { useQuery, useQueryClient } from '@tanstack/react-query'

import { acceptTransfer, previewTransfer } from '@/features/transfers/api/endpoints'
import { TransferContentsList } from '@/features/transfers/components/TransferContentsList'
import { Button } from '@/shared/ui/base/button'
import { Card, CardContent } from '@/shared/ui/base/card'
import { ErrorText, NoticeText, Skeleton } from '@/shared/ui/state'
import { FormActions, Page } from '@/shared/ui/layout/page'
import { ApiError } from '@/shared/api/client'
import { queryKeys } from '@/shared/api/queryKeys'
import { useI18n } from '@/shared/i18n/I18nContext'
import { errorMessage } from '@/shared/i18n/errorMessage'
import { useLinkToken } from '@/shared/lib/hooks/useLinkToken'
import { useDialog } from '@/shared/ui/dialog/dialog-context'

/** 차량 이전 링크. 공유 초대처럼 로그인한 뒤에 무엇을 받는지 보이고, 버튼을 눌러야 수락 */
export function AcceptTransferPage() {
  const { t, currency } = useI18n()
  const a = t.transfers.accept
  const token = useLinkToken()
  const navigate = useNavigate()
  const dialog = useDialog()
  const queryClient = useQueryClient()

  const { data: preview, isPending, error: previewError, refetch } = useQuery({
    queryKey: ['vehicle-transfer', token],
    queryFn: () => previewTransfer(token),
    enabled: token !== '',
    retry: false,
    // 번호판 안내는 지금 내 차에 달림. 차를 정리하고 돌아왔을 때 옛 답이 남지 않게
    gcTime: 0,
  })

  const [pending, setPending] = useState(false)
  const [failure, setFailure] = useState<unknown>(null)

  async function handleAccept(merge: boolean) {
    if (merge && !(await dialog.confirm(a.mergeConfirm, { confirmLabel: a.merge }))) {
      return
    }
    setFailure(null)
    setPending(true)
    try {
      const vehicle = await acceptTransfer(token, merge)
      // 목록·홈에 새 차가, 폼에 함께 온 정비 종류가 보이게
      queryClient.removeQueries({ queryKey: queryKeys.allVehicles() })
      queryClient.removeQueries({ queryKey: queryKeys.serviceTypes() })
      navigate(`/vehicles/${vehicle.id}`, { replace: true })
    } catch (caught) {
      setFailure(caught)
      setPending(false)
      // 안내를 본 뒤 같은 번호판을 등록함. 더할지 묻는 화면으로
      if (caught instanceof ApiError && caught.code === 'PLATE_DUPLICATE') void refetch()
    }
  }

  const linkInvalid =
    token === '' ||
    (previewError instanceof ApiError && previewError.code === 'TRANSFER_LINK_INVALID') ||
    (failure instanceof ApiError && failure.code === 'TRANSFER_LINK_INVALID')

  if (linkInvalid) {
    return (
      <Page title={a.title}>
        <Card>
          <CardContent className="flex flex-col gap-4">
            <ErrorText message={a.invalidLink} />
            <p className="text-caption leading-relaxed text-muted-foreground">{a.invalidLinkDetail}</p>
          </CardContent>
        </Card>
      </Page>
    )
  }

  if (isPending) {
    return (
      <Page title={a.title}>
        <Skeleton className="h-32" />
      </Page>
    )
  }

  if (preview === undefined) {
    return (
      <Page title={a.title}>
        <ErrorText message={errorMessage(previewError, t, a.loadFailed)} />
      </Page>
    )
  }

  const merges = preview.purpose === 'SALE' && preview.plateTaken
  // 가족은 주유·지출까지 겹칠 수 있어 합치지 않음. 먼저 정리해야 함
  const blocked = preview.mine || (preview.purpose === 'FAMILY' && preview.plateTaken)

  return (
    <Page title={a.title} description={a.description[preview.purpose](preview.ownerNickname)}>
      <Card>
        <CardContent className="flex flex-col gap-5">
          <div className="flex flex-col gap-1">
            <p className="text-eyebrow text-muted-foreground uppercase">{preview.plateNumber}</p>
            <p className="text-section text-strong">
              {preview.manufacturer} {preview.modelName}
            </p>
          </div>
          <TransferContentsList contents={preview.contents} />
          <p className="text-caption leading-relaxed text-muted-foreground">{a.detail[preview.purpose]}</p>

          {preview.currency !== null && preview.currency !== currency && (
            <NoticeText message={a.currency(preview.currency, currency)} />
          )}
          {preview.mine && <NoticeText message={a.mine} />}
          {preview.plateTaken && <NoticeText message={merges ? a.mergeNote : a.plateTaken} />}
          {failure !== null && <ErrorText message={errorMessage(failure, t, a.failed)} />}
          {!blocked && (
            <FormActions>
              <Button type="button" onClick={() => void handleAccept(merges)} disabled={pending}>
                {pending ? a.submitting : merges ? a.merge : a.submit}
              </Button>
            </FormActions>
          )}
        </CardContent>
      </Card>
    </Page>
  )
}
