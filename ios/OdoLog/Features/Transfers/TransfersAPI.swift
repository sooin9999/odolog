import Foundation

/// 넘기는 목적. 무엇이 넘어가는지를 정함. 순서가 고르는 줄의 순서
enum TransferPurpose: String, CaseIterable, Identifiable {
    case sale = "SALE"
    case family = "FAMILY"

    var id: String { rawValue }

    var name: String {
        switch self {
        case .sale: String(localized: "중고로 팔아요", bundle: .app)
        case .family: String(localized: "가족에게 넘겨요", bundle: .app)
        }
    }

    var detail: String {
        switch self {
        case .sale: String(localized: "차량 정보와 권장 주기, 정비의 날짜·종류·주행거리만\u{00A0}보냅니다.\n금액·메모·사진·주유·지출·일정은 보내지\u{00A0}않습니다.", bundle: .app)
        case .family: String(localized: "금액과 사진까지 모든 기록을 그대로\u{00A0}넘깁니다.", bundle: .app)
        }
    }
}

nonisolated struct TransferRequest: Encodable {
    let email: String
    let purpose: String
    /// 중고만. 내가 만든 정비 종류와 그 기록도 함께
    let includeCustomTypes: Bool
    /// 가족만. 넘긴 뒤 공유받은 사람으로 남음
    let keepSharing: Bool
}

/// 넘어가는 기록 수
nonisolated struct TransferContents: Decodable {
    /// 만든 종류의 기록도 포함
    let maintenanceRecords: Int
    let customTypeRecords: Int
    let fuelRecords: Int
    let expenses: Int
    let renewals: Int

    /// 중고로 넘어가는 것만. 서버의 안내와 같은 계산(웹 soldContents)
    func sold(includingCustomTypes: Bool) -> TransferContents {
        TransferContents(
            maintenanceRecords: maintenanceRecords - (includingCustomTypes ? 0 : customTypeRecords),
            customTypeRecords: includingCustomTypes ? customTypeRecords : 0,
            fuelRecords: 0, expenses: 0, renewals: 0
        )
    }
}

nonisolated struct TransferStatusResponse: Decodable {
    /// 수락을 기다리는 요청. 없으면 nil
    let pending: Pending?
    let contents: TransferContents

    nonisolated struct Pending: Decodable {
        let email: String
        let purpose: String
        /// 'yyyy-MM-ddTHH:mm:ss' 서버 시각. 날짜만 씀
        let expiresAt: String
    }
}

/// 수락 화면의 안내
nonisolated struct TransferPreview: Decodable {
    let purpose: String
    let manufacturer: String
    let modelName: String
    let plateNumber: String
    let ownerNickname: String
    /// 내가 보낸 요청의 링크를 연 경우
    let mine: Bool
    /// 내 차에 같은 번호판이 있음. 중고는 그 차에 더할지 묻고 가족은 수락할 수 없음
    let plateTaken: Bool
    /// 가족 기록의 통화. 중고는 금액이 없어 nil
    let currency: String?
    /// 실제로 받는 수
    let contents: TransferContents
}

nonisolated struct TransferTokenRequest: Encodable {
    let token: String
}

nonisolated struct TransferAcceptRequest: Encodable {
    let token: String
    /// 같은 번호판의 내 차에 정비 이력을 더하는 데 동의
    let mergeIntoExisting: Bool
}

/// 차량 이전. 요청·취소는 주인만, 수락은 받은 사람
enum TransfersAPI {
    private static func base(_ vehicleId: String) -> String { "/api/vehicles/\(vehicleId)/transfer" }

    static func get(_ vehicleId: String) async throws(APIError) -> TransferStatusResponse {
        try await APIClient.shared.get(base(vehicleId))
    }

    /// 가입된 주소든 아니든 204
    static func request(_ vehicleId: String, _ request: TransferRequest) async throws(APIError) {
        try await APIClient.shared.send("POST", base(vehicleId), json: request)
    }

    static func cancel(_ vehicleId: String) async throws(APIError) {
        try await APIClient.shared.send("DELETE", base(vehicleId))
    }

    /// 토큰은 URL 이 아니라 본문으로(주소는 로그에 남음)
    static func preview(token: String) async throws(APIError) -> TransferPreview {
        try await APIClient.shared.post("/api/vehicle-transfers/preview", body: TransferTokenRequest(token: token))
    }

    static func accept(token: String, merge: Bool) async throws(APIError) -> VehicleResponse {
        try await APIClient.shared.post("/api/vehicle-transfers/accept", body: TransferAcceptRequest(token: token, mergeIntoExisting: merge))
    }
}
