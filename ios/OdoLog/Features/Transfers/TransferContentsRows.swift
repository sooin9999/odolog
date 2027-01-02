import SwiftUI

/// 넘어가는 기록 수. 0건인 종류는 뺌. 보내는 화면과 받는 화면이 같이 씀
struct TransferContentsRows: View {
    let contents: TransferContents
    let f: Formatter

    private var rows: [(label: String, count: Int)] {
        [
            (String(localized: "정비", bundle: .app), contents.maintenanceRecords),
            (String(localized: "주유·충전", bundle: .app), contents.fuelRecords),
            (String(localized: "기타 지출", bundle: .app), contents.expenses),
            (String(localized: "일정", bundle: .app), contents.renewals),
        ].filter { $0.1 > 0 }
    }

    var body: some View {
        if rows.isEmpty {
            Text("넘어가는 기록이\u{00A0}없습니다.\n차량 정보만\u{00A0}보냅니다.")
                .type(.caption)
                .foregroundStyle(Odo.muted)
        } else {
            ForEach(rows, id: \.label) { row in
                HStack {
                    Text(row.label)
                        .foregroundStyle(Odo.muted)
                    Spacer(minLength: 12)
                    Text("\(f.count(row.count))건")
                        .monospacedDigit()
                        .foregroundStyle(Odo.strong)
                }
                .accessibilityElement(children: .combine)
            }
        }
    }
}
