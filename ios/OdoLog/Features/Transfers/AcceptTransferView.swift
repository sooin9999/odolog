import SwiftUI

/// 차량 이전 메일 링크로 열림. 무엇을 받는지 보이고 버튼을 눌러야 수락(웹 AcceptTransferPage)
/// 로그인 전이면 로그인한 뒤 링크를 다시 열라고 안내
struct AcceptTransferView: View {
    let token: String

    @Environment(AuthStore.self) private var auth
    @Environment(AppRouter.self) private var router
    @Environment(\.dismiss) private var dismiss

    @State private var preview: TransferPreview?
    @State private var linkInvalid = false
    @State private var working = false
    @State private var confirmMerge = false
    @State private var errorMessage: String?

    var body: some View {
        NavigationStack {
            OdoForm(error: errorMessage) {
                if auth.user == nil {
                    Section {
                        Text("로그인한 뒤 메일의 링크를 다시\u{00A0}여세요.\n계정이 없으면 먼저 가입하세요.")
                    }
                } else if linkInvalid {
                    Section {
                        Text("차량 이전 링크가 만료되었거나 이미\u{00A0}사용되었습니다.\n보낸 사람에게 새 요청을 보내 달라고\u{00A0}하세요.")
                    }
                } else if let preview, let user = auth.user {
                    content(preview, user: user)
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
            .task(id: auth.user?.email) { await load() }
            .alert("이미 등록한 차에 정비 이력을\u{00A0}더할까요?", isPresented: $confirmMerge) {
                Button("내 차에 더하기") { accept(merge: true) }
                Button("취소", role: .cancel) {}
            }
        }
    }

    @ViewBuilder
    private func content(_ preview: TransferPreview, user: UserResponse) -> some View {
        let sale = preview.purpose == TransferPurpose.sale.rawValue
        Section {
            VStack(alignment: .leading, spacing: 4) {
                Text(preview.plateNumber)
                    .type(.caption)
                    .foregroundStyle(Odo.muted)
                Text(verbatim: "\(preview.manufacturer) \(preview.modelName)")
                    .type(.section)
                    .foregroundStyle(Odo.strong)
            }
            if sale {
                Text("\(preview.ownerNickname) 님이 판매한 차의 정비 이력을\u{00A0}보냈습니다.")
            } else {
                Text("\(preview.ownerNickname) 님이 이 차와 모든 기록을 넘기려고\u{00A0}합니다.")
            }
        }

        Section("넘어가는 기록") {
            TransferContentsRows(contents: preview.contents, f: Formatter(user: user))
        }

        Section {
            if sale {
                Text("수락하면 이 차가 내 차량으로\u{00A0}등록됩니다.\n정비는 날짜·종류·주행거리만 들어\u{00A0}있습니다.")
            } else {
                Text("수락하면 내가 이 차의 주인이\u{00A0}됩니다.\n지금 함께 쓰는 사람은 그대로\u{00A0}남습니다.")
            }
            if let currency = preview.currency, currency != user.currency {
                Text("기록의 금액은 \(currency)\u{00A0}그대로입니다.\n내 통화(\(user.currency))와 달라 유지비 합계에서는\u{00A0}빠집니다.")
            }
            if preview.mine {
                Text("내가 보낸 이전\u{00A0}링크입니다.\n받을 사람이 이 링크를 열어야\u{00A0}합니다.")
            } else if preview.plateTaken, sale {
                Text("같은 번호판의 차가 이미\u{00A0}있습니다.\n그 차에 정비 이력을 더할 수 있고, 이미 적은 같은 정비는\u{00A0}건너뜁니다.")
            } else if preview.plateTaken {
                Text("같은 번호판의 차가 이미 있어 수락할 수\u{00A0}없습니다.\n그 차를 지우거나 번호판을 고친 뒤 다시 열어\u{00A0}주세요.")
            }
        }
        .type(.caption)
        .foregroundStyle(Odo.muted)

        // 가족은 주유·지출까지 겹칠 수 있어 합치지 않음. 먼저 정리해야 함
        if !preview.mine, sale || !preview.plateTaken {
            Section {
                Group {
                    if preview.plateTaken {
                        Button("내 차에 더하기") { confirmMerge = true }
                    } else {
                        Button("수락하기") { accept(merge: false) }
                    }
                }
                .disabled(working)
                .submitRow()
            }
        }
    }

    private func load() async {
        guard auth.user != nil else { return }
        do throws(APIError) {
            preview = try await TransfersAPI.preview(token: token)
        } catch {
            if case .cancelled = error { return }
            show(error)
        }
    }

    private func show(_ error: APIError) {
        if error.code == "TRANSFER_LINK_INVALID" {
            linkInvalid = true
            errorMessage = nil
        } else {
            errorMessage = error.displayMessage
        }
    }

    private func accept(merge: Bool) {
        working = true
        errorMessage = nil
        Task {
            defer { working = false }
            do throws(APIError) {
                let vehicle = try await TransfersAPI.accept(token: token, merge: merge)
                dismiss()
                router.openVehicle(vehicle.id)
                if let user = auth.user { await WidgetSync.refresh(for: user) }
            } catch {
                show(error)
                // 안내를 본 뒤 같은 번호판을 등록함. 더할지 묻는 화면으로
                if error.code == "PLATE_DUPLICATE" { await load() }
            }
        }
    }
}
