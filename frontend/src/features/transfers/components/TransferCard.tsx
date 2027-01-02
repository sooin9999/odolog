import { useState } from 'react'
import type { FormEvent, ReactNode } from 'react'
import { useQuery, useQueryClient } from '@tanstack/react-query'

import { cancelTransfer, fetchTransfer, requestTransfer } from '@/features/transfers/api/endpoints'
import { TRANSFER_PURPOSES } from '@/features/transfers/api/types'
import type { PendingTransfer, TransferContents, TransferPurpose } from '@/features/transfers/api/types'
import { TransferContentsList } from '@/features/transfers/components/TransferContentsList'
import { Button } from '@/shared/ui/base/button'
import { Card, CardContent, CardDescription, CardHeader, CardTitle } from '@/shared/ui/base/card'
import { Input } from '@/shared/ui/base/input'
import { Field } from '@/shared/ui/form/field'
import { ErrorText, NoticeText, Skeleton } from '@/shared/ui/state'
import { queryKeys } from '@/shared/api/queryKeys'
import { useI18n } from '@/shared/i18n/I18nContext'
import { errorMessage } from '@/shared/i18n/errorMessage'
import { useDialog } from '@/shared/ui/dialog/dialog-context'
import { MAX_EMAIL_LENGTH } from '@/shared/lib/limits'

/** 주인만 보는 이전 카드. 기다리는 요청이 있으면 그것과 취소만, 없으면 목적부터 고르는 폼 */
export function TransferCard({ vehicleId }: { vehicleId: string }) {
  const { t } = useI18n()
  const queryClient = useQueryClient()
  const { data, isPending, error } = useQuery({
    queryKey: queryKeys.transfer(vehicleId),
    queryFn: () => fetchTransfer(vehicleId),
  })
  const [sentTo, setSentTo] = useState<string | null>(null)

  // 상대가 그사이 수락했을 수 있어 차량까지 다시 읽음
  function refresh() {
    return Promise.all([
      queryClient.invalidateQueries({ queryKey: queryKeys.transfer(vehicleId) }),
      queryClient.invalidateQueries({ queryKey: queryKeys.vehicleDetail(vehicleId) }),
    ])
  }

  return (
    <Card size="sm">
      <CardHeader>
        <CardTitle>{t.transfers.title}</CardTitle>
        <CardDescription>{t.transfers.hint}</CardDescription>
      </CardHeader>
      <CardContent className="flex flex-col gap-5">
        {sentTo !== null && <NoticeText message={t.transfers.sent(sentTo)} />}
        {isPending ? (
          <Skeleton className="h-16" />
        ) : data === undefined ? (
          <ErrorText message={errorMessage(error, t, t.transfers.loadFailed)} />
        ) : data.pending !== null ? (
          <PendingRequest
            vehicleId={vehicleId}
            pending={data.pending}
            onCancelled={() => {
              setSentTo(null)
              return refresh()
            }}
          />
        ) : (
          <RequestForm
            vehicleId={vehicleId}
            contents={data.contents}
            onSent={(email) => {
              setSentTo(email)
              return refresh()
            }}
          />
        )}
      </CardContent>
    </Card>
  )
}

function PendingRequest({
  vehicleId,
  pending,
  onCancelled,
}: {
  vehicleId: string
  pending: PendingTransfer
  onCancelled: () => Promise<unknown>
}) {
  const { t, f } = useI18n()
  const dialog = useDialog()
  const [working, setWorking] = useState(false)
  const [error, setError] = useState<string | null>(null)

  async function handleCancel() {
    if (
      !(await dialog.confirm(t.transfers.cancelConfirm(pending.email), {
        confirmLabel: t.transfers.cancel,
        destructive: true,
      }))
    ) {
      return
    }
    setError(null)
    setWorking(true)
    try {
      await cancelTransfer(vehicleId)
      await onCancelled()
    } catch (caught) {
      setError(errorMessage(caught, t, t.transfers.cancelFailed))
      setWorking(false)
    }
  }

  return (
    <>
      <div className="flex items-center justify-between gap-3">
        <div className="flex min-w-0 flex-col">
          <span className="truncate text-body text-foreground">{pending.email}</span>
          <span className="text-caption text-muted-foreground">
            {t.transfers.purposes[pending.purpose].name} · {t.transfers.pending(f.date(pending.expiresAt.slice(0, 10)))}
          </span>
        </div>
        <Button size="sm" variant="ghost" disabled={working} onClick={() => void handleCancel()}>
          {t.transfers.cancel}
        </Button>
      </div>
      {error !== null && <ErrorText message={error} />}
    </>
  )
}

function RequestForm({
  vehicleId,
  contents,
  onSent,
}: {
  vehicleId: string
  contents: TransferContents
  onSent: (email: string) => Promise<unknown>
}) {
  const { t, f } = useI18n()
  const dialog = useDialog()
  const [purpose, setPurpose] = useState<TransferPurpose | null>(null)
  // 만든 종류를 넘길지. 말없이 정하지 않게 고르기 전은 null
  const [includeCustomTypes, setIncludeCustomTypes] = useState<boolean | null>(null)
  const [keepSharing, setKeepSharing] = useState(false)
  const [email, setEmail] = useState('')
  const [working, setWorking] = useState(false)
  const [error, setError] = useState<string | null>(null)

  const asksCustomTypes = purpose === 'SALE' && contents.customTypeRecords > 0
  const address = email.trim()
  const ready = address !== '' && (!asksCustomTypes || includeCustomTypes !== null)

  async function handleSubmit(event: FormEvent) {
    event.preventDefault()
    if (purpose === null || !ready) return
    if (!(await dialog.confirm(t.transfers.confirm[purpose](address), { confirmLabel: t.transfers.submit }))) {
      return
    }
    setError(null)
    setWorking(true)
    try {
      await requestTransfer(vehicleId, {
        email: address,
        purpose,
        includeCustomTypes: asksCustomTypes && includeCustomTypes === true,
        keepSharing: purpose === 'FAMILY' && keepSharing,
      })
      await onSent(address)
    } catch (caught) {
      setError(errorMessage(caught, t, t.transfers.failed))
      setWorking(false)
    }
  }

  return (
    <form onSubmit={handleSubmit} className="flex flex-col gap-5">
      <Choices legend={t.transfers.purpose}>
        {TRANSFER_PURPOSES.map((option) => (
          <Choice
            key={option}
            name="transfer-purpose"
            label={t.transfers.purposes[option].name}
            detail={t.transfers.purposes[option].detail}
            checked={purpose === option}
            onSelect={() => setPurpose(option)}
          />
        ))}
      </Choices>

      {/* 목적을 고른 뒤에만. 고르기 전에는 무엇이 넘어가는지 말할 수 없음 */}
      {purpose !== null && (
        <>
          {asksCustomTypes && (
            <Choices legend={t.transfers.customTypes.question(f.count(contents.customTypeRecords))}>
              <Choice
                name="transfer-custom-types"
                label={t.transfers.customTypes.include}
                checked={includeCustomTypes === true}
                onSelect={() => setIncludeCustomTypes(true)}
              />
              <Choice
                name="transfer-custom-types"
                label={t.transfers.customTypes.exclude}
                checked={includeCustomTypes === false}
                onSelect={() => setIncludeCustomTypes(false)}
              />
            </Choices>
          )}

          <TransferContentsList
            contents={purpose === 'FAMILY' ? contents : soldContents(contents, includeCustomTypes === true)}
          />

          {purpose === 'FAMILY' && (
            <label className="flex w-fit cursor-pointer items-center gap-2 text-body text-foreground">
              <input
                type="checkbox"
                className="size-4 accent-primary"
                checked={keepSharing}
                onChange={(event) => setKeepSharing(event.target.checked)}
              />
              {t.transfers.keepSharing}
            </label>
          )}

          <p className="text-caption leading-relaxed text-muted-foreground">
            {purpose === 'FAMILY' && keepSharing ? t.transfers.afterKept : t.transfers.after[purpose]}
          </p>

          <Field label={t.transfers.email} htmlFor="transfer-email" hint={t.transfers.emailHint}>
            <Input
              id="transfer-email"
              type="email"
              autoComplete="off"
              required
              maxLength={MAX_EMAIL_LENGTH}
              value={email}
              onChange={(event) => setEmail(event.target.value)}
            />
          </Field>
          {error !== null && <ErrorText message={error} />}
          <div>
            <Button type="submit" size="sm" disabled={working || !ready}>
              {working ? t.transfers.sending : t.transfers.submit}
            </Button>
          </div>
        </>
      )}
    </form>
  )
}

/** 중고로 넘어가는 것만. 서버의 안내(soldContentsOf)와 같은 계산 */
function soldContents(contents: TransferContents, includeCustomTypes: boolean): TransferContents {
  return {
    maintenanceRecords: contents.maintenanceRecords - (includeCustomTypes ? 0 : contents.customTypeRecords),
    customTypeRecords: includeCustomTypes ? contents.customTypeRecords : 0,
    fuelRecords: 0,
    expenses: 0,
    renewals: 0,
  }
}

function Choices({ legend, children }: { legend: string; children: ReactNode }) {
  return (
    <fieldset className="flex flex-col gap-2">
      <legend className="mb-2 text-caption leading-relaxed font-medium text-foreground">{legend}</legend>
      {children}
    </fieldset>
  )
}

/** 진짜 라디오. 고른 것은 색이 아니라 strong 테두리로(PaintPicker 와 같은 규칙) */
function Choice({
  name,
  label,
  detail,
  checked,
  onSelect,
}: {
  name: string
  label: string
  detail?: string
  checked: boolean
  onSelect: () => void
}) {
  return (
    <label className="flex cursor-pointer items-start gap-3 rounded-lg border border-border p-3 transition-colors duration-200 ease-apple has-checked:border-strong has-focus-visible:ring-3 has-focus-visible:ring-ring">
      <input
        type="radio"
        name={name}
        className="mt-1 size-4 shrink-0 accent-primary outline-none"
        checked={checked}
        onChange={onSelect}
      />
      <span className="flex min-w-0 flex-col gap-0.5">
        <span className="text-body text-strong">{label}</span>
        {detail !== undefined && <span className="text-caption leading-relaxed text-muted-foreground">{detail}</span>}
      </span>
    </label>
  )
}
