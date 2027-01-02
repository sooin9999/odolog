import SwiftUI

/// 주인만 여는 이전 화면. 기다리는 요청이 있으면 그것과 취소만, 없으면 목적부터 고르는 폼(웹 TransferCard)
struct TransferView: View {
    let vehicleId: String

    @Environment(\.formatter) private var f
    @Environment(\.dismiss) private var dismiss

    @State private var status: TransferStatusResponse?
    @State private var purpose: TransferPurpose?
    /// 만든 종류를 넘길지. 말없이 정하지 않게 고르기 전은 nil
    @State private var includeCustomTypes: Bool?
    @State private var keepSharing = false
    @State private var email = ""
    @State private var sentTo: String?
    @State private var working = false
    @State private var confirmSend = false
    @State private var confirmCancel = false
    @State private var errorMessage: String?

    private var address: String { email.trimmed }

    private func asksCustomTypes(_ status: TransferStatusResponse) -> Bool {
        purpose == .sale && status.contents.customTypeRecords > 0
    }

    var body: some View {
        NavigationStack {
            OdoForm(error: errorMessage) {
                Section {
                    Text("차를 팔거나 가족에게 넘길 때 기록을 새 주인에게\u{00A0}보냅니다.")
                        .type(.caption)
                        .foregroundStyle(Odo.muted)
                }

                if let sentTo {
                    Section {
                        Label("\(sentTo) 주소로 이전 링크를\u{00A0}보냈습니다.\n7일 안에 열어야\u{00A0}합니다.", systemImage: "envelope.badge")
                    }
                }

                if let status {
                    if let pending = status.pending {
                        pendingSection(pending)
                    } else {
                        requestSections(status)
                    }
                } else if errorMessage == nil {
                    Section { ProgressView() }
                }
            }
            .navigationTitle("차량 이전")
            .navigationBarTitleDisplayMode(.inline)
            .toolbar {
                ToolbarItem(placement: .cancellationAction) {
                    Button("닫기") { dismiss() }
                }
            }
            .task { await reload() }
            .refreshable { await reload() }
            .confirmationDialog("이전 요청을\u{00A0}취소할까요?", isPresented: $confirmCancel, titleVisibility: .visible) {
                Button("요청 취소", role: .destructive, action: cancel)
                Button("닫기", role: .cancel) {}
            } message: {
                Text("보낸 링크는 더 쓸 수\u{00A0}없습니다.")
            }
            .alert("이전 요청을\u{00A0}보낼까요?", isPresented: $confirmSend) {
                Button("보내기", action: send)
                Button("취소", role: .cancel) {}
            } message: {
                if purpose == .sale {
                    Text("\(address) 주소로\u{00A0}보냅니다.\n수락하면 이 차는 지난 차량이 되고 되돌릴 수\u{00A0}없습니다.")
                } else {
                    Text("\(address) 주소로\u{00A0}보냅니다.\n수락하면 차 주인이 바뀌고 되돌릴 수\u{00A0}없습니다.")
                }
            }
        }
    }

    private func pendingSection(_ pending: TransferStatusResponse.Pending) -> some View {
        let day = String(pending.expiresAt.prefix(10))
        return Section("수락 기다림") {
            VStack(alignment: .leading, spacing: 2) {
                Text(pending.email)
                // 모르는 목적(새 서버)이면 날짜만
                Text([
                    TransferPurpose(rawValue: pending.purpose)?.name,
                    String(localized: "\(f.date(day))까지", bundle: .app),
                ].compactMap { $0 }.joinedUnbroken())
                    .type(.caption)
                    .foregroundStyle(Odo.muted)
            }
            Button("요청 취소", role: .destructive) { confirmCancel = true }
                .foregroundStyle(Odo.destructive)
                .disabled(working)
        }
    }

    @ViewBuilder
    private func requestSections(_ status: TransferStatusResponse) -> some View {
        Section("어떻게\u{00A0}넘기나요?") {
            ForEach(TransferPurpose.allCases) { option in
                ChoiceRow(title: option.name, detail: option.detail, selected: purpose == option) { purpose = option }
            }
        }

        // 목적을 고른 뒤에만. 고르기 전에는 무엇이 넘어가는지 말할 수 없음
        if let purpose {
            if asksCustomTypes(status) {
                Section {
                    ChoiceRow(title: String(localized: "종류와 기록을 함께 이전", bundle: .app), selected: includeCustomTypes == true) { includeCustomTypes = true }
                    ChoiceRow(title: String(localized: "빼고 이전", bundle: .app), selected: includeCustomTypes == false) { includeCustomTypes = false }
                } header: {
                    Text("함께\u{00A0}이전할까요?")
                } footer: {
                    Text("내가 만든 정비 종류로 적은 기록이 \(f.count(status.contents.customTypeRecords))건\u{00A0}있습니다.")
                        .cardNote()
                }
            }

            Section("넘어가는 기록") {
                TransferContentsRows(
                    contents: purpose == .family ? status.contents : status.contents.sold(includingCustomTypes: includeCustomTypes == true),
                    f: f
                )
            }

            Section {
                if purpose == .family {
                    Toggle("넘긴 뒤에도 함께 쓰기", isOn: $keepSharing)
                }
                TextField("받는 사람의 이메일", text: $email)
                    .keyboardType(.emailAddress)
                    .textContentType(.emailAddress)
                    .textInputAutocapitalization(.never)
                    .autocorrectionDisabled()
            } footer: {
                VStack(alignment: .leading, spacing: 6) {
                    after(purpose)
                    Text("가입하지 않은 주소여도\u{00A0}됩니다.\n링크를 연 뒤 가입하면\u{00A0}됩니다.")
                }
                .cardNote()
            }

            Section {
                Button("이전 요청 보내기") { confirmSend = true }
                    .disabled(address.isEmpty || working || (asksCustomTypes(status) && includeCustomTypes == nil))
                    .submitRow()
            }
        }
    }

    /// 수락한 뒤 내 쪽에 생기는 일
    @ViewBuilder
    private func after(_ purpose: TransferPurpose) -> some View {
        if purpose == .sale {
            Text("상대가 수락하면 이 차는 지난 차량으로\u{00A0}옮겨집니다.\n내 기록은 그대로 볼 수 있고, 함께 쓰던 사람은 더 볼 수\u{00A0}없습니다.")
        } else if keepSharing {
            Text("상대가 수락하면 차 주인이 바뀌고, 나는 이 차를 공유받은 사람으로\u{00A0}남습니다.")
        } else {
            Text("상대가 수락하면 차 주인이 바뀌고 이 차는 내 목록에서\u{00A0}사라집니다.")
        }
    }

    private func reload() async {
        do throws(APIError) {
            status = try await TransfersAPI.get(vehicleId)
        } catch {
            if case .cancelled = error { return }
            errorMessage = error.displayMessage
        }
    }

    private func send() {
        guard let purpose, let status else { return }
        let address = address
        let request = TransferRequest(
            email: address, purpose: purpose.rawValue,
            includeCustomTypes: asksCustomTypes(status) && includeCustomTypes == true,
            keepSharing: purpose == .family && keepSharing
        )
        working = true
        errorMessage = nil
        Task {
            defer { working = false }
            do throws(APIError) {
                try await TransfersAPI.request(vehicleId, request)
                sentTo = address
                email = ""
                await reload()
            } catch {
                errorMessage = error.displayMessage
            }
        }
    }

    private func cancel() {
        working = true
        errorMessage = nil
        sentTo = nil
        Task {
            defer { working = false }
            do throws(APIError) {
                try await TransfersAPI.cancel(vehicleId)
            } catch {
                errorMessage = error.displayMessage
            }
            // 그사이 상대가 수락했을 수 있어 실패해도 다시 읽음
            await reload()
        }
    }
}

/// 여럿 중 하나를 고르는 줄. 고른 것은 색이 아니라 표시로
private struct ChoiceRow: View {
    let title: String
    var detail: String?
    let selected: Bool
    let action: () -> Void

    var body: some View {
        Button(action: action) {
            HStack(alignment: .firstTextBaseline, spacing: 12) {
                Image(systemName: selected ? "largecircle.fill.circle" : "circle")
                    .foregroundStyle(selected ? Odo.strong : Odo.faint)
                    .accessibilityHidden(true)
                VStack(alignment: .leading, spacing: 4) {
                    Text(title)
                        .foregroundStyle(Odo.strong)
                    if let detail {
                        Text(detail)
                            .type(.caption)
                            .foregroundStyle(Odo.muted)
                            .fixedSize(horizontal: false, vertical: true)
                    }
                }
                Spacer(minLength: 0)
            }
            .contentShape(Rectangle())
        }
        .buttonStyle(.plain)
        .accessibilityElement(children: .combine)
        .accessibilityAddTraits(selected ? .isSelected : [])
    }
}
