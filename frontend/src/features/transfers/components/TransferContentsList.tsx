import type { TransferContents } from '@/features/transfers/api/types'
import { useI18n } from '@/shared/i18n/I18nContext'

/** 넘어가는 기록 수. 0건인 종류는 뺌. 보내는 화면과 받는 화면이 같이 씀 */
export function TransferContentsList({ contents }: { contents: TransferContents }) {
  const { t, f } = useI18n()
  const c = t.transfers.contents
  const rows = [
    { label: c.maintenance, count: contents.maintenanceRecords },
    { label: c.fuel, count: contents.fuelRecords },
    { label: c.expenses, count: contents.expenses },
    { label: c.renewals, count: contents.renewals },
  ].filter(({ count }) => count > 0)

  return (
    <div className="flex flex-col gap-2">
      <p className="text-caption font-medium text-foreground">{c.title}</p>
      {rows.length === 0 ? (
        <p className="text-caption text-muted-foreground">{c.none}</p>
      ) : (
        <dl className="flex flex-col gap-1.5">
          {rows.map(({ label, count }) => (
            <div key={label} className="flex items-baseline justify-between gap-4 text-caption">
              <dt className="text-muted-foreground">{label}</dt>
              <dd className="tabular-nums text-strong">{c.count(f.count(count))}</dd>
            </div>
          ))}
        </dl>
      )}
    </div>
  )
}
