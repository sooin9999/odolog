import { useQuery } from '@tanstack/react-query'
import { ChevronRight } from 'lucide-react'
import { Link } from 'react-router'

import { fetchPastVehicles } from '@/features/vehicles/api/endpoints'
import { queryKeys } from '@/shared/api/queryKeys'
import { useI18n } from '@/shared/i18n/I18nContext'
import { errorMessage } from '@/shared/i18n/errorMessage'
import { Page } from '@/shared/ui/layout/page'
import { ErrorText, Skeleton } from '@/shared/ui/state'

/** 중고로 넘긴 차. 기록을 보거나 지우는 것만. 최근에 넘긴 순서는 서버가 */
export function PastVehiclesPage() {
  const { t, f } = useI18n()
  const { data, isPending, error } = useQuery({
    queryKey: queryKeys.pastVehicles(),
    queryFn: fetchPastVehicles,
    gcTime: 0,
  })

  return (
    <Page
      back={{ to: '/vehicles', label: t.vehicles.myVehicles }}
      eyebrow={t.eyebrows.garage}
      title={t.transfers.past.title}
      description={t.transfers.past.description}
    >
      {isPending ? (
        <Skeleton className="h-20" />
      ) : data === undefined ? (
        <ErrorText message={errorMessage(error, t, t.transfers.past.loadFailed)} />
      ) : data.length === 0 ? (
        <p className="text-caption text-muted-foreground">{t.transfers.past.empty}</p>
      ) : (
        <ul>
          {data.map((vehicle) => (
            <li key={vehicle.id} className="border-b border-border">
              <Link
                to={`/vehicles/${vehicle.id}`}
                className="group -mx-3 flex items-center gap-4 rounded-xl px-3 py-5 transition-colors duration-200 ease-apple hover:bg-wash sm:-mx-4 sm:px-4"
              >
                <div className="flex min-w-0 flex-1 flex-col gap-1">
                  <p className="truncate text-eyebrow text-muted-foreground uppercase">{vehicle.plateNumber}</p>
                  <p className="truncate text-body font-medium text-strong">
                    {vehicle.manufacturer} {vehicle.modelName}
                  </p>
                </div>
                <p className="shrink-0 text-body tabular-nums text-strong">{f.distance(vehicle.odometer)}</p>
                <ChevronRight className="size-4 shrink-0 text-faint transition-transform duration-200 ease-apple group-hover:translate-x-0.5" />
              </Link>
            </li>
          ))}
        </ul>
      )}
    </Page>
  )
}
