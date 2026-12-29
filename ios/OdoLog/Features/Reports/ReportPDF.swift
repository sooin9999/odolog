import SwiftUI

/// 연간 리포트를 A4 PDF 로. 웹의 인쇄 모양과 같은 순서, 글자는 그림이 아니라 글자로 들어감
enum ReportPDF {
    /// A4(pt)
    static let page = CGSize(width: 595, height: 842)
    static let margin: CGFloat = 40
    static let footer: CGFloat = 28
    static var contentWidth: CGFloat { page.width - margin * 2 }
    static var contentHeight: CGFloat { page.height - margin * 2 - footer }

    /// 나누지 않는 한 덩어리
    struct Block {
        let view: AnyView
        /// 앞 덩어리와의 간격. 쪽의 맨 위에서는 없음
        var gap: CGFloat = 0
        /// 제목만 쪽 끝에 남지 않게 다음 덩어리와 같은 쪽에
        var keepsWithNext = false
        /// 표의 행. 쪽이 바뀌면 표 머리를 되풀이
        var isTableRow = false
    }

    /// 만들지 못하면 nil. 화면을 떠나 취소돼도 nil
    static func make(_ report: AnnualReport, formatter f: Formatter) async -> URL? {
        let head = AnyView(ServiceHead())
        var blocks = blocks(report, head: head, formatter: f)

        var heights: [CGFloat] = []
        for (index, block) in blocks.enumerated() {
            heights.append(height(of: block.view, formatter: f))
            // 행이 많은 해에 화면이 멈추지 않게
            if index % 20 == 19 { await Task.yield() }
            if Task.isCancelled { return nil }
        }
        // 마지막 묶음(다음 정비)은 한 쪽에 들어가면 나누지 않음
        if let start = blocks.lastIndex(where: { $0.keepsWithNext }) {
            let section = start..<blocks.count
            if section.reduce(0, { $0 + blocks[$1].gap + heights[$1] }) <= contentHeight {
                for index in section.dropLast() { blocks[index].keepsWithNext = true }
            }
        }
        let headHeight = height(of: head, formatter: f)
        let pages = paginate(blocks, heights: heights, headHeight: headHeight, limit: contentHeight)

        // 앞서 만든 파일을 쌓아 두지 않음(번호판이 이름에 있음)
        let folder = FileManager.default.temporaryDirectory.appending(path: "report-pdf")
        try? FileManager.default.removeItem(at: folder)
        try? FileManager.default.createDirectory(at: folder, withIntermediateDirectories: true)
        let name = fileName(report)
        let url = folder.appending(path: "\(name).pdf")

        var box = CGRect(origin: .zero, size: page)
        guard let context = CGContext(url as CFURL, mediaBox: &box, [kCGPDFContextTitle: name] as CFDictionary) else { return nil }
        for (index, items) in pages.enumerated() {
            let sheet = Sheet(items: items.map { item in
                Sheet.Item(view: item.repeatsHead ? head : blocks[item.block].view, gap: item.gap)
            }, number: index + 1, total: pages.count)
            renderer(sheet, formatter: f).render { _, draw in
                context.beginPDFPage(nil)
                draw(context)
                context.endPDFPage()
            }
            await Task.yield()
            if Task.isCancelled { return nil }
        }
        context.closePDF()
        return FileManager.default.fileExists(atPath: url.path) ? url : nil
    }

    // MARK: 쪽 나누기

    struct Placed: Equatable {
        let block: Int
        let gap: CGFloat
        /// 이 자리에 덩어리 대신 표 머리
        var repeatsHead = false
    }

    static func paginate(_ blocks: [Block], heights: [CGFloat], headHeight: CGFloat, limit: CGFloat) -> [[Placed]] {
        var pages: [[Placed]] = [[]]
        var used: CGFloat = 0
        for (index, block) in blocks.enumerated() {
            var needed = block.gap + heights[index]
            var last = index
            while blocks[last].keepsWithNext, last + 1 < blocks.count {
                last += 1
                needed += blocks[last].gap + heights[last]
            }
            let isTop = pages[pages.count - 1].isEmpty
            // 앞의 제목이 이미 자리를 확인했으면 그 뒤는 늘 들어감
            if !isTop, used + needed > limit {
                pages.append([])
                used = 0
                if block.isTableRow {
                    pages[pages.count - 1].append(Placed(block: index, gap: 0, repeatsHead: true))
                    used = headHeight
                }
            }
            let gap = pages[pages.count - 1].isEmpty ? 0 : block.gap
            pages[pages.count - 1].append(Placed(block: index, gap: gap))
            used += gap + heights[index]
        }
        return pages
    }

    // MARK: 내용

    private static func blocks(_ report: AnnualReport, head: AnyView, formatter f: Formatter) -> [Block] {
        var blocks = [
            Block(view: AnyView(Heading(report: report)), keepsWithNext: true),
            Block(view: AnyView(Costs(report: report)), gap: 18),
            Block(view: AnyView(Months(report: report)), gap: 28),
            Block(view: AnyView(SectionTitle(text: String(localized: "정비 이력", bundle: .app))), gap: 28, keepsWithNext: true),
        ]
        if report.services.isEmpty {
            blocks.append(Block(view: AnyView(Note(text: String(localized: "이 해에 적은 정비가\u{00A0}없습니다.", bundle: .app))), gap: 8))
        } else {
            blocks.append(Block(view: head, gap: 8, keepsWithNext: true))
            blocks += report.services.map { Block(view: AnyView(ServiceRow(service: $0)), isTableRow: true) }
        }
        blocks.append(Block(view: AnyView(SectionTitle(
            text: String(localized: "다음에 해야 할 정비", bundle: .app),
            note: String(localized: "\(f.date(report.today)) 기준입니다.", bundle: .app)
        )), gap: 28, keepsWithNext: true))
        if report.nextServices.isEmpty {
            blocks.append(Block(view: AnyView(Note(text: String(localized: "정비를 적으면 다음 시점을\u{00A0}계산합니다.", bundle: .app))), gap: 8))
        } else {
            blocks += report.nextServices.enumerated().map { index, next in
                Block(view: AnyView(NextRow(next: next)), gap: index == 0 ? 8 : 0)
            }
        }
        return blocks
    }

    /// 웹의 PDF 파일 이름과 같은 순서. 파일 이름에 못 쓰는 글자는 빼고, 255바이트 한도 안으로
    static func fileName(_ report: AnnualReport) -> String {
        let vehicle = report.vehicle
        let app = String(localized: "오도로그", bundle: .app)
        let full = "\(app) \(report.year) \(vehicle.manufacturer) \(vehicle.modelName) \(vehicle.plateNumber)"
            .components(separatedBy: CharacterSet(charactersIn: "/\\:")).joined(separator: "-")
        var name = ""
        for character in full {
            guard name.utf8.count + character.utf8.count <= 200 else { break }
            name.append(character)
        }
        return name
    }

    private static func height(of view: AnyView, formatter f: Formatter) -> CGFloat {
        var height: CGFloat = 0
        renderer(view.frame(width: contentWidth, alignment: .leading), formatter: f)
            .render { size, _ in height = size.height }
        return height.rounded(.up)
    }

    /// 따로 그리는 화면이라 앱의 환경을 물려받지 않음. 종이는 늘 밝은 색·기본 글자 크기
    private static func renderer(_ view: some View, formatter f: Formatter) -> ImageRenderer<some View> {
        let renderer = ImageRenderer(content: view
            .environment(\.colorScheme, .light)
            .environment(\.dynamicTypeSize, .large)
            .environment(\.locale, f.locale)
            .environment(\.formatter, f))
        // 1배면 1pt 보다 얇은 선이 0 으로 반올림돼 군데군데 사라짐
        renderer.scale = 3
        return renderer
    }
}

// MARK: - 종이 위의 조각. 글자 크기는 종이 기준이라 타입 스케일 대신 pt

private struct Sheet: View {
    struct Item {
        let view: AnyView
        let gap: CGFloat
    }

    let items: [Item]
    let number: Int
    let total: Int

    var body: some View {
        VStack(alignment: .leading, spacing: 0) {
            ForEach(items.indices, id: \.self) { index in
                items[index].view
                    .frame(width: ReportPDF.contentWidth, alignment: .leading)
                    .padding(.top, items[index].gap)
            }
            Spacer(minLength: 0)
            HStack {
                Text("오도로그", bundle: .app)
                Spacer()
                Text(verbatim: "\(number) / \(total)").monospacedDigit()
            }
            .font(.system(size: 8))
            .foregroundStyle(Odo.muted)
        }
        .padding(ReportPDF.margin)
        .frame(width: ReportPDF.page.width, height: ReportPDF.page.height, alignment: .top)
        .background(.white)
    }
}

private struct Heading: View {
    let report: AnnualReport

    var body: some View {
        VStack(alignment: .leading, spacing: 5) {
            Text(verbatim: report.vehicle.plateNumber)
                .font(.system(size: 9, weight: .medium))
                .foregroundStyle(Odo.muted)
            Text(verbatim: String(localized: "\(String(report.year))년 차량 리포트", bundle: .app))
                .font(.system(size: 22, weight: .semibold))
                .foregroundStyle(Odo.strong)
            Text(verbatim: "\(report.vehicle.manufacturer) \(report.vehicle.modelName)")
                .font(.system(size: 11))
                .foregroundStyle(Odo.muted)
            if report.recordCount == 0 {
                Note(text: String(localized: "\(String(report.year))년에 적은 기록이\u{00A0}없습니다.", bundle: .app))
                    .padding(.top, 6)
            }
            PaperLine(strong: true).padding(.top, 9)
        }
        .fixedSize(horizontal: false, vertical: true)
    }
}

private struct Costs: View {
    let report: AnnualReport
    @Environment(\.formatter) private var f

    var body: some View {
        let total = f.moneyParts(report.totalCost, currency: report.currency)
        VStack(alignment: .leading, spacing: 14) {
            VStack(alignment: .leading, spacing: 4) {
                Text(verbatim: String(localized: "총 유지비", bundle: .app))
                    .font(.system(size: 10))
                    .foregroundStyle(Odo.muted)
                HStack(alignment: .firstTextBaseline, spacing: 6) {
                    Text(verbatim: total.value)
                        .font(.system(size: 30, weight: .semibold))
                        .foregroundStyle(Odo.strong)
                    Text(verbatim: total.unit)
                        .font(.system(size: 10, weight: .medium))
                        .foregroundStyle(Odo.muted)
                }
                // 말없이 빼지 않음
                if report.otherCurrencyCount > 0 {
                    Note(text: String(localized: "통화가 \(report.currency) 가 아닌 기록 \(f.count(report.otherCurrencyCount))건은 금액 합계와 차트에서\u{00A0}뺐습니다.", bundle: .app))
                }
            }
            PaperLine()
            HStack(alignment: .top, spacing: 16) {
                figure(GarageEnergy(powertrains: [report.vehicle.powertrain]).word, money(report.fuelCost))
                figure(String(localized: "정비", bundle: .app), money(report.maintenanceCost))
                figure(String(localized: "기타 지출", bundle: .app), money(report.expenseCost))
            }
            PaperLine()
            HStack(alignment: .top, spacing: 16) {
                VStack(alignment: .leading, spacing: 4) {
                    figure(String(localized: "주행 거리", bundle: .app), report.distance.map { f.distance($0.km) } ?? "—")
                    // 전년도 기록부터 잴 수 있어 어디서 어디까지인지 밝힘
                    if let distance = report.distance {
                        Note(text: String(localized: "\(f.date(distance.from).unbroken) 기록부터 \(f.date(distance.to).unbroken)\u{00A0}기록까지", bundle: .app))
                    } else {
                        Note(text: String(localized: "주행거리 기록이 모자라거나 값이 줄어 계산할 수\u{00A0}없습니다.", bundle: .app))
                    }
                }
                figure(String(localized: "\(f.units.distanceUnit)당 비용", bundle: .app),
                       report.distance?.costPerKm.map { f.costPerDistance($0, currency: report.currency) } ?? "—")
            }
        }
        .monospacedDigit()
        .fixedSize(horizontal: false, vertical: true)
    }

    private func money(_ minor: Int) -> String { f.money(minor, currency: report.currency) }

    private func figure(_ label: String, _ value: String) -> some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(verbatim: label)
                .font(.system(size: 9))
                .foregroundStyle(Odo.muted)
            Text(verbatim: value)
                .font(.system(size: 14, weight: .semibold))
                .foregroundStyle(Odo.strong)
        }
        .frame(maxWidth: .infinity, alignment: .leading)
    }
}

/// 월별 유지비. 화면의 차트는 나타날 때 자라나서 종이에는 빈 채로 찍힘
private struct Months: View {
    let report: AnnualReport
    @Environment(\.formatter) private var f

    private let height: CGFloat = 110
    private let axis: CGFloat = 44

    var body: some View {
        let peak = report.monthly.map(\.cost).max() ?? 0
        let ceiling = niceMax(Money.fromMinor(peak, report.currency))
        VStack(alignment: .leading, spacing: 18) {
            SectionTitle(text: String(localized: "월별 유지비", bundle: .app))
            VStack(spacing: 5) {
                ZStack(alignment: .bottom) {
                    VStack(spacing: 0) {
                        ForEach([ceiling, ceiling / 2, 0], id: \.self) { tick in
                            HStack(spacing: 8) {
                                Text(verbatim: peak > 0 || tick == 0 ? f.compact(tick) : "")
                                    .font(.system(size: 8))
                                    .foregroundStyle(Odo.muted)
                                    .frame(width: axis - 8, alignment: .trailing)
                                PaperLine()
                            }
                            .frame(height: 0)
                            if tick != 0 { Spacer(minLength: 0) }
                        }
                    }
                    slots { entry in
                        let ratio = Money.fromMinor(entry.cost, report.currency) / ceiling
                        UnevenRoundedRectangle(topLeadingRadius: 3, topTrailingRadius: 3)
                            .fill(Odo.primary)
                            .frame(width: 16, height: entry.cost > 0 ? max(height * ratio, 2) : 0)
                            .overlay(alignment: .top) {
                                // 종이는 눌러 볼 수 없어 달마다 값을 적음
                                if entry.cost > 0 {
                                    Text(verbatim: f.compact(Money.fromMinor(entry.cost, report.currency)))
                                        .font(.system(size: 7.5))
                                        .foregroundStyle(Odo.foreground)
                                        .fixedSize()
                                        .padding(.bottom, 3)
                                        .frame(height: 0, alignment: .bottom)
                                }
                            }
                    }
                }
                .frame(height: height)
                slots { entry in
                    Text(verbatim: f.month(entry.month))
                        .font(.system(size: 8))
                        .foregroundStyle(Odo.muted)
                        .fixedSize()
                }
            }
            .monospacedDigit()
        }
    }

    private func slots(@ViewBuilder _ content: @escaping (HomeSummary.MonthlyCost) -> some View) -> some View {
        HStack(alignment: .bottom, spacing: 0) {
            ForEach(report.monthly) { entry in
                content(entry).frame(maxWidth: .infinity)
            }
        }
        .padding(.leading, axis)
    }
}

private struct SectionTitle: View {
    let text: String
    var note: String?

    var body: some View {
        VStack(alignment: .leading, spacing: 3) {
            Text(verbatim: text)
                .font(.system(size: 13, weight: .semibold))
                .foregroundStyle(Odo.strong)
            if let note { Note(text: note) }
        }
    }
}

/// 표의 칸 폭. 머리와 행이 따로 그려져 같은 값을 써야 줄이 맞음
private struct ServiceColumns: View {
    let date: String
    let item: String
    let odometer: String
    let cost: String
    var isHead = false

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 12) {
            Text(verbatim: date).frame(width: 78, alignment: .leading)
            Text(verbatim: item)
                .foregroundStyle(isHead ? Odo.muted : Odo.strong)
                .frame(maxWidth: .infinity, alignment: .leading)
            Text(verbatim: odometer).frame(width: 84, alignment: .trailing)
            Text(verbatim: cost)
                .foregroundStyle(isHead ? Odo.muted : Odo.strong)
                .frame(width: 104, alignment: .trailing)
        }
        .font(.system(size: 10, weight: isHead ? .medium : .regular))
        .monospacedDigit()
        .foregroundStyle(Odo.muted)
        .padding(.vertical, 6)
        .overlay(alignment: .bottom) { PaperLine(strong: isHead) }
        .fixedSize(horizontal: false, vertical: true)
    }
}

private struct ServiceHead: View {
    var body: some View {
        ServiceColumns(
            date: String(localized: "날짜", bundle: .app),
            item: String(localized: "항목", bundle: .app),
            odometer: String(localized: "주행거리", bundle: .app),
            cost: String(localized: "금액", bundle: .app),
            isHead: true
        )
    }
}

private struct ServiceRow: View {
    let service: AnnualReport.ServiceLine
    @Environment(\.formatter) private var f

    var body: some View {
        ServiceColumns(
            date: f.date(service.date),
            item: ServiceType.name(of: service.type, custom: service.customTypeName),
            // 모르는 값은 0 과 구분
            odometer: service.odometer.map(f.distance) ?? "—",
            cost: service.cost.map { f.money($0, currency: service.currency) } ?? "—"
        )
    }
}

private struct NextRow: View {
    let next: NextServiceResponse
    @Environment(\.formatter) private var f

    var body: some View {
        HStack(alignment: .firstTextBaseline, spacing: 8) {
            Text(verbatim: next.name).foregroundStyle(Odo.strong)
            if next.overdue {
                badge(String(localized: "지남", bundle: .app), strong: true)
            } else if next.dueSoon {
                badge(String(localized: "곧", bundle: .app), strong: false)
            }
            Spacer(minLength: 12)
            Text(verbatim: f.remaining(overdue: next.overdue, km: next.remainingKm, days: next.remainingDays))
                .foregroundStyle(Odo.foreground)
                .multilineTextAlignment(.trailing)
        }
        .font(.system(size: 10))
        .monospacedDigit()
        .padding(.vertical, 6)
        .overlay(alignment: .bottom) { PaperLine() }
        .fixedSize(horizontal: false, vertical: true)
    }

    private func badge(_ text: String, strong: Bool) -> some View {
        Text(verbatim: text)
            .font(.system(size: 8, weight: strong ? .medium : .regular))
            .foregroundStyle(strong ? Odo.strong : Odo.foreground)
            .padding(.horizontal, 5)
            .padding(.vertical, 1)
            .overlay(RoundedRectangle(cornerRadius: 2, style: .continuous).strokeBorder(strong ? Odo.strong.opacity(0.4) : Odo.borderStrong, lineWidth: 0.7))
            .fixedSize()
    }
}

private struct Note: View {
    let text: String

    var body: some View {
        Text(verbatim: text)
            .font(.system(size: 9))
            .foregroundStyle(Odo.muted)
            .fixedSize(horizontal: false, vertical: true)
    }
}

private struct PaperLine: View {
    var strong = false

    var body: some View {
        Rectangle()
            .fill(strong ? Odo.borderStrong : Odo.border)
            .frame(height: 0.7)
    }
}
