import SwiftUI

/// 차량 목록에서 지난 차량으로 가는 길
struct PastVehiclesRoute: Hashable {}

/// 중고로 넘긴 차. 기록을 보거나 지우는 것만. 최근에 넘긴 순서는 서버가
struct PastVehiclesView: View {
    @State private var loader = Loader<[VehicleResponse]>()

    var body: some View {
        LoadStateView(loader: loader, retry: reload) { vehicles in
            Screen(
                eyebrow: String(localized: "차고", bundle: .app),
                title: String(localized: "지난 차량", bundle: .app),
                description: String(localized: "중고로 넘긴\u{00A0}차입니다.\n적어 둔 기록은 그대로 볼 수\u{00A0}있습니다.", bundle: .app)
            ) {
                if vehicles.isEmpty {
                    Text("중고로 넘긴 차가\u{00A0}없습니다.")
                        .type(.caption)
                        .foregroundStyle(Odo.muted)
                } else {
                    VehicleRows(vehicles: vehicles)
                }
            }
        }
        .task { await reload() }
        .refreshable { await reload() }
    }

    private func reload() async {
        await loader.load { try await VehiclesAPI.archived() }
    }
}
