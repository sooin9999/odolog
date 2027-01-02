package com.odolog.app.transfer;

import com.odolog.app.account.AccountWithdrawalService;
import com.odolog.app.account.dto.request.WithdrawRequest;
import com.odolog.app.common.exception.ErrorCode;
import com.odolog.app.common.exception.type.ApiException;
import com.odolog.app.expense.ExpenseRepository;
import com.odolog.app.expense.domain.Expense;
import com.odolog.app.expense.domain.ExpenseCategory;
import com.odolog.app.fuel.FuelRecordRepository;
import com.odolog.app.fuel.FuelRecordService;
import com.odolog.app.fuel.domain.FuelRecord;
import com.odolog.app.fuel.dto.request.FuelRecordRegisterRequest;
import com.odolog.app.garage.VehicleListService;
import com.odolog.app.garage.VehicleRemovalService;
import com.odolog.app.maintenance.CustomServiceTypeRepository;
import com.odolog.app.maintenance.MaintenanceRecordRepository;
import com.odolog.app.maintenance.ServiceIntervalRepository;
import com.odolog.app.maintenance.domain.CustomServiceType;
import com.odolog.app.maintenance.domain.MaintenanceRecord;
import com.odolog.app.maintenance.domain.ServiceInterval;
import com.odolog.app.maintenance.domain.ServiceType;
import com.odolog.app.renewal.RenewalRepository;
import com.odolog.app.renewal.domain.Renewal;
import com.odolog.app.renewal.domain.RenewalKind;
import com.odolog.app.share.VehicleInvitationRepository;
import com.odolog.app.share.domain.VehicleInvitation;
import com.odolog.app.summary.HomeSummaryService;
import com.odolog.app.summary.dto.response.HomeSummaryResponse;
import com.odolog.app.transfer.domain.TransferPurpose;
import com.odolog.app.transfer.dto.request.TransferRequest;
import com.odolog.app.transfer.dto.response.TransferContents;
import com.odolog.app.transfer.dto.response.TransferPreviewResponse;
import com.odolog.app.user.UserRepository;
import com.odolog.app.user.domain.User;
import com.odolog.app.vehicle.VehicleMemberRepository;
import com.odolog.app.vehicle.VehicleRepository;
import com.odolog.app.vehicle.VehicleService;
import com.odolog.app.vehicle.domain.Vehicle;
import com.odolog.app.vehicle.domain.VehicleMember;
import com.odolog.app.vehicle.dto.request.VehicleRegisterRequest;
import com.odolog.app.vehicle.dto.response.VehicleResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.PageRequest;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doAnswer;

/**
 * 차량 이전을 실제 DB 로. 중고는 정비의 세 가지만 넘어가는지, 가족은 전부 따라가는지
 * 이 클래스에 @Transactional 금지. 서비스 설정이 무시됨
 */
@SpringBootTest
class VehicleTransferFlowTest {

    private static final LocalDate DAY = LocalDate.of(2026, 5, 1);

    @Autowired
    private VehicleTransferService transferService;
    @Autowired
    private VehicleService vehicleService;
    @Autowired
    private VehicleListService vehicleListService;
    @Autowired
    private VehicleRemovalService vehicleRemovalService;
    @Autowired
    private AccountWithdrawalService accountWithdrawalService;
    @Autowired
    private FuelRecordService fuelRecordService;
    @Autowired
    private HomeSummaryService homeSummaryService;
    @Autowired
    private UserRepository userRepository;
    @Autowired
    private VehicleRepository vehicleRepository;
    @Autowired
    private VehicleMemberRepository memberRepository;
    @Autowired
    private VehicleInvitationRepository invitationRepository;
    @Autowired
    private VehicleTransferRepository transferRepository;
    @Autowired
    private MaintenanceRecordRepository maintenanceRecordRepository;
    @Autowired
    private ServiceIntervalRepository serviceIntervalRepository;
    @Autowired
    private CustomServiceTypeRepository customServiceTypeRepository;
    @Autowired
    private FuelRecordRepository fuelRecordRepository;
    @Autowired
    private ExpenseRepository expenseRepository;
    @Autowired
    private RenewalRepository renewalRepository;
    @Autowired
    private com.odolog.app.common.auth.LoginAttemptLimiter rateLimiter;

    // 메일 대신 링크 토큰을 받음
    @MockitoBean
    private VehicleTransferMailer mailer;

    private final List<String> sentTokens = new ArrayList<>();

    private User seller;
    private User buyer;
    private User family;
    private Vehicle car;

    /** 모든 종류의 기록이 하나씩, 정비는 기본 종류 하나와 만든 종류 하나 */
    @BeforeEach
    void setUp() {
        seller = userRepository.save(new User("seller@odolog.com", new BCryptPasswordEncoder().encode("password1234"), "파는이"));
        buyer = userRepository.save(new User("buyer@odolog.com", "hash", "사는이"));
        family = userRepository.save(new User("family@odolog.com", "hash", "함께쓰던이"));
        car = vehicleService.register(seller.getId(), new VehicleRegisterRequest("12가 3456", "현대", "아반떼", 2023, 50000));
        memberRepository.save(new VehicleMember(car, family));
        invitationRepository.save(new VehicleInvitation(car, "late@odolog.com", "h", LocalDateTime.now().plusDays(1)));

        CustomServiceType dashcam = customServiceTypeRepository.save(new CustomServiceType(seller, "블랙박스 점검", null, 12));
        maintenanceRecordRepository.save(new MaintenanceRecord(car, ServiceType.ENGINE_OIL, "단골 정비소", 90000, "KRW",
                40000, DAY));
        maintenanceRecordRepository.save(new MaintenanceRecord(car, ServiceType.OTHER, dashcam, "메모", 5000, "KRW",
                null, DAY));
        serviceIntervalRepository.save(new ServiceInterval(car, ServiceType.ENGINE_OIL, 7000, null));
        fuelRecordRepository.save(new FuelRecord(car, DAY, 41000, new BigDecimal("40"), 70000, "KRW", null));
        expenseRepository.save(new Expense(car, ExpenseCategory.INSURANCE, 600000, "KRW", DAY, null));
        renewalRepository.save(new Renewal(car, RenewalKind.TAX, null, DAY, 12));

        doAnswer(invocation -> sentTokens.add(invocation.getArgument(1)))
                .when(mailer).sendRequest(anyString(), anyString(), anyString(), anyString(), anyInt(), any());
    }

    @AfterEach
    void tearDown() {
        rateLimiter.recordSuccess(VehicleTransferService.RATE_LIMIT_PREFIX + seller.getId());
        renewalRepository.deleteAll();
        expenseRepository.deleteAll();
        fuelRecordRepository.deleteAll();
        serviceIntervalRepository.deleteAll();
        maintenanceRecordRepository.deleteAll();
        customServiceTypeRepository.deleteAll();
        transferRepository.deleteAll();
        invitationRepository.deleteAll();
        memberRepository.deleteAll();
        vehicleRepository.deleteAll();
        userRepository.deleteAll();
    }

    @Test
    @DisplayName("중고: 정비의 날짜·종류·주행거리만 넘어가고 금액·설명·주유·지출·일정은 넘어가지 않는다")
    void saleCopiesOnlyServiceHistory() {
        VehicleResponse received = accept(buyer, request(TransferPurpose.SALE, true, false), false);

        assertThat(received.role()).isEqualTo(VehicleResponse.OWNER);
        assertThat(received.id()).isNotEqualTo(car.getPublicId());
        assertThat(received.plateNumber()).isEqualTo("12가 3456");
        assertThat(received.odometer()).isEqualTo(50000);
        Long id = idOf(received);

        List<MaintenanceRecord> records = maintenanceRecordRepository.findByVehicleIdOrderByServiceDateDescIdDesc(id);
        assertThat(records).hasSize(2).allSatisfy(record -> {
            assertThat(record.getCost()).isNull();
            assertThat(record.getDescription()).isNull();
            assertThat(record.getServiceDate()).isEqualTo(DAY);
        });
        assertThat(records).filteredOn(record -> record.getType() == ServiceType.ENGINE_OIL).singleElement()
                .satisfies(record -> assertThat(record.getServiceOdometer()).isEqualTo(40000));
        assertThat(records).filteredOn(record -> record.getCustomType() != null).singleElement()
                .satisfies(record -> assertThat(record.getCustomType().getName()).isEqualTo("블랙박스 점검"));
        assertThat(customServiceTypeRepository.countByOwnerId(buyer.getId())).isEqualTo(1);
        assertThat(customServiceTypeRepository.countByOwnerId(seller.getId())).isEqualTo(1);
        assertThat(serviceIntervalRepository.findByVehicleId(id)).singleElement()
                .satisfies(interval -> assertThat(interval.getIntervalKm()).isEqualTo(7000));
        assertThat(fuelRecordRepository.countByVehicleId(id)).isZero();
        assertThat(expenseRepository.countByVehicleId(id)).isZero();
        assertThat(renewalRepository.countByVehicleId(id)).isZero();
    }

    @Test
    @DisplayName("중고: 만든 종류를 넘기지 않으면 그 종류와 기록이 함께 빠지고, 안내의 건수도 같다")
    void saleWithoutCustomTypes() {
        String token = request(TransferPurpose.SALE, false, false);

        TransferPreviewResponse preview = transferService.preview(buyer.getId(), token);
        assertThat(preview.contents()).isEqualTo(new TransferContents(1, 0, 0, 0, 0));
        assertThat(preview.currency()).isNull();

        Long id = idOf(accept(buyer, token, false));
        assertThat(maintenanceRecordRepository.findByVehicleIdOrderByServiceDateDescIdDesc(id)).singleElement()
                .satisfies(record -> assertThat(record.getType()).isEqualTo(ServiceType.ENGINE_OIL));
        assertThat(customServiceTypeRepository.countByOwnerId(buyer.getId())).isZero();
    }

    @Test
    @DisplayName("중고: 판 차는 목록·알림에서 사라지고 지난 차량에 기록째 남으며, 쓴 돈은 홈 합계에 그대로다")
    void soldCarBecomesPast() {
        HomeSummaryResponse before = homeSummaryService.summarize(seller.getId(), LocalDate.now(), "KRW");
        assertThat(before.upcomingTotal()).isPositive();

        accept(buyer, request(TransferPurpose.SALE, true, false), false);

        assertThat(listOf(seller)).isEmpty();
        assertThat(listOf(family)).isEmpty();
        assertThat(invitationRepository.count()).isZero();
        assertThat(vehicleListService.findArchived(seller.getId())).singleElement().satisfies(past -> {
            assertThat(past.id()).isEqualTo(car.getPublicId());
            assertThat(past.archived()).isTrue();
        });
        assertThat(vehicleListService.findArchived(buyer.getId())).isEmpty();

        HomeSummaryResponse after = homeSummaryService.summarize(seller.getId(), LocalDate.now(), "KRW");
        assertThat(after.vehicleCount()).isZero();
        assertThat(after.totalCost()).isEqualTo(before.totalCost()).isEqualTo(765000);
        assertThat(after.upcoming()).isEmpty();
        assertThat(after.renewals()).isEmpty();
        assertThat(after.recent()).isNotEmpty().allSatisfy(row -> assertThat(row.vehicleName()).isEqualTo("현대 아반떼"));
        HomeSummaryService.Upcoming mail = homeSummaryService.findUpcoming(seller.getId(), LocalDate.now());
        assertThat(mail.services()).isEmpty();
        assertThat(mail.renewals()).isEmpty();
    }

    @Test
    @DisplayName("지난 차량은 보기와 삭제만 된다. 같은 번호판은 다시 등록할 수 있다")
    void pastCarIsReadOnly() {
        accept(buyer, request(TransferPurpose.SALE, true, false), false);
        String id = car.getPublicId();

        assertThat(vehicleService.findAccessibleVehicle(seller.getId(), id).isArchived()).isTrue();
        assertCode(ErrorCode.VEHICLE_ARCHIVED, () -> fuelRecordService.register(seller.getId(), id,
                new FuelRecordRegisterRequest(DAY, 60000, new BigDecimal("40"), 60000, null)));
        assertCode(ErrorCode.VEHICLE_ARCHIVED, () -> {
            transferService.request(seller.getId(), id,
                    new TransferRequest("x@odolog.com", TransferPurpose.FAMILY, null, null));
            return null;
        });

        vehicleService.register(seller.getId(), new VehicleRegisterRequest("12가3456", "현대", "아반떼", 2023, 60000));
        assertThat(listOf(seller)).hasSize(1);

        vehicleRemovalService.delete(seller.getId(), id);
        assertThat(vehicleListService.findArchived(seller.getId())).isEmpty();
        // 산 사람의 차는 따로라 그대로
        assertThat(listOf(buyer)).hasSize(1);
    }

    @Test
    @DisplayName("중고: 같은 번호판의 차가 있으면 동의했을 때만, 이미 적은 정비를 빼고 그 차에 더한다")
    void saleMergesOnlyWithConsent() {
        Vehicle mine = vehicleService.register(buyer.getId(), new VehicleRegisterRequest("12가3456", "현대", "AVANTE", 2023, 30000));
        maintenanceRecordRepository.save(new MaintenanceRecord(mine, ServiceType.ENGINE_OIL, "내 메모", 80000, "KRW", 40000, DAY));
        String token = request(TransferPurpose.SALE, true, false);

        assertThat(transferService.preview(buyer.getId(), token).plateTaken()).isTrue();
        assertCode(ErrorCode.PLATE_DUPLICATE, () -> accept(buyer, token, false));
        // 거절된 수락은 아무것도 바꾸지 않고 링크도 남음
        assertThat(vehicleRepository.findById(car.getId()).orElseThrow().isArchived()).isFalse();

        VehicleResponse received = accept(buyer, token, true);

        assertThat(received.id()).isEqualTo(mine.getPublicId());
        assertThat(received.modelName()).isEqualTo("AVANTE");
        List<MaintenanceRecord> records = maintenanceRecordRepository.findByVehicleIdOrderByServiceDateDescIdDesc(mine.getId());
        assertThat(records).hasSize(2);
        assertThat(records).filteredOn(record -> record.getType() == ServiceType.ENGINE_OIL).singleElement()
                .satisfies(record -> assertThat(record.getCost()).isEqualTo(80000));
    }

    @Test
    @DisplayName("가족: 같은 차가 모든 기록과 함께 넘어가고, 함께 쓰던 사람은 남는다")
    void familyMovesEverything() {
        String token = request(TransferPurpose.FAMILY, false, true);
        TransferPreviewResponse preview = transferService.preview(buyer.getId(), token);
        assertThat(preview.contents()).isEqualTo(new TransferContents(2, 1, 1, 1, 1));
        assertThat(preview.currency()).isEqualTo("KRW");

        VehicleResponse received = accept(buyer, token, false);

        assertThat(received.id()).isEqualTo(car.getPublicId());
        assertThat(received.role()).isEqualTo(VehicleResponse.OWNER);
        List<MaintenanceRecord> records = maintenanceRecordRepository.findByVehicleIdOrderByServiceDateDescIdDesc(car.getId());
        assertThat(records).extracting(MaintenanceRecord::getCost).containsExactlyInAnyOrder(90000, 5000);
        assertThat(fuelRecordRepository.countByVehicleId(car.getId())).isEqualTo(1);
        assertThat(expenseRepository.countByVehicleId(car.getId())).isEqualTo(1);
        assertThat(renewalRepository.countByVehicleId(car.getId())).isEqualTo(1);
        // 기록은 새 주인의 종류를 가리킴. 앞 주인이 자기 종류를 지우거나 탈퇴해도 안전
        Long typeId = customServiceTypeRepository.findByOwnerIdAndName(buyer.getId(), "블랙박스 점검").orElseThrow().getId();
        assertThat(maintenanceRecordRepository.findByCustomTypeId(typeId)).hasSize(1);

        assertThat(listOf(family)).extracting(VehicleResponse::ownerNickname).containsExactly("사는이");
        assertThat(listOf(seller)).extracting(VehicleResponse::role).containsExactly(VehicleResponse.MEMBER);
        assertThat(vehicleListService.findArchived(seller.getId())).isEmpty();
        // 앞 주인이 보낸 공유 초대는 거둠
        assertThat(invitationRepository.count()).isZero();
    }

    @Test
    @DisplayName("가족: 함께 쓰던 사람이 새 주인이 되면 공유가 풀리고, 남지 않기로 한 앞 주인은 차를 못 본다")
    void familyMemberBecomesOwner() {
        VehicleResponse received = accept(family, request(TransferPurpose.FAMILY, false, false), false);

        assertThat(received.role()).isEqualTo(VehicleResponse.OWNER);
        assertThat(memberRepository.count()).isZero();
        assertCode(ErrorCode.VEHICLE_NOT_FOUND,
                () -> vehicleService.findAccessibleVehicle(seller.getId(), car.getPublicId()));
    }

    @Test
    @DisplayName("가족: 같은 번호판의 차가 있으면 더하기에 동의해도 수락할 수 없다")
    void familyIsBlockedBySamePlate() {
        vehicleService.register(buyer.getId(), new VehicleRegisterRequest("12가3456", "현대", "아반떼", 2023, 100));
        String token = request(TransferPurpose.FAMILY, false, false);

        assertCode(ErrorCode.PLATE_DUPLICATE, () -> accept(buyer, token, true));
        assertThat(listOf(seller)).hasSize(1);
    }

    @Test
    @DisplayName("링크는 한 번만. 취소하거나 다시 보내면 앞 링크는 못 쓰고, 자기 자신에게는 보낼 수 없다")
    void linkLifecycle() {
        String first = request(TransferPurpose.FAMILY, false, false);
        String second = request(TransferPurpose.SALE, false, false);
        assertCode(ErrorCode.TRANSFER_LINK_INVALID, () -> accept(buyer, first, false));
        assertThat(transferService.find(seller.getId(), car.getPublicId()).pending().purpose()).isEqualTo(TransferPurpose.SALE);

        transferService.cancel(seller.getId(), car.getPublicId());
        assertCode(ErrorCode.TRANSFER_LINK_INVALID, () -> accept(buyer, second, false));
        assertCode(ErrorCode.TRANSFER_NOT_FOUND, () -> {
            transferService.cancel(seller.getId(), car.getPublicId());
            return null;
        });

        String third = request(TransferPurpose.SALE, false, false);
        assertCode(ErrorCode.TRANSFER_SELF, () -> accept(seller, third, false));
        accept(buyer, third, false);
        assertCode(ErrorCode.TRANSFER_LINK_INVALID, () -> accept(family, third, false));

        Vehicle other = vehicleService.register(seller.getId(), new VehicleRegisterRequest("99나9999", "기아", "레이", 2020, 0));
        assertCode(ErrorCode.TRANSFER_SELF, () -> {
            transferService.request(seller.getId(), other.getPublicId(),
                    new TransferRequest("SELLER@odolog.com", TransferPurpose.SALE, null, null));
            return null;
        });
    }

    @Test
    @DisplayName("이전을 기다리는 차를 지우거나 지난 차량이 있는 채로 탈퇴해도 막히지 않고, 산 사람의 차는 남는다")
    void removalAndWithdrawal() {
        request(TransferPurpose.FAMILY, false, false);
        vehicleRemovalService.delete(seller.getId(), car.getPublicId());
        assertThat(transferRepository.count()).isZero();

        car = vehicleService.register(seller.getId(), new VehicleRegisterRequest("12가3456", "현대", "아반떼", 2023, 50000));
        accept(buyer, request(TransferPurpose.SALE, true, false), false);
        Vehicle waiting = vehicleService.register(seller.getId(), new VehicleRegisterRequest("99나9999", "기아", "레이", 2020, 0));
        transferService.request(seller.getId(), waiting.getPublicId(),
                new TransferRequest("x@odolog.com", TransferPurpose.FAMILY, null, null));

        accountWithdrawalService.withdraw(seller.getId(), new WithdrawRequest("password1234"));

        assertThat(userRepository.findById(seller.getId())).isEmpty();
        assertThat(transferRepository.count()).isZero();
        assertThat(vehicleRepository.count()).isEqualTo(1);
        assertThat(listOf(buyer)).hasSize(1);
    }

    @Test
    @DisplayName("같은 링크를 둘이 동시에 수락해도 한 사람만 받는다")
    void concurrentAccept() throws Exception {
        String token = request(TransferPurpose.SALE, true, false);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            List<Callable<String>> both = List.of(() -> outcome(buyer, token), () -> outcome(family, token));
            List<String> results = new ArrayList<>();
            for (Future<String> result : pool.invokeAll(both)) {
                results.add(result.get());
            }
            assertThat(results).containsExactlyInAnyOrder("ok", "TRANSFER_LINK_INVALID");
        } finally {
            pool.shutdownNow();
        }
        assertThat(vehicleRepository.count()).isEqualTo(2);
    }

    private String outcome(User user, String token) {
        try {
            accept(user, token, false);
            return "ok";
        } catch (ApiException e) {
            return e.getCode().name();
        }
    }

    private String request(TransferPurpose purpose, boolean includeCustomTypes, boolean keepSharing) {
        transferService.request(seller.getId(), car.getPublicId(),
                new TransferRequest("someone@odolog.com", purpose, includeCustomTypes, keepSharing));
        return sentTokens.get(sentTokens.size() - 1);
    }

    private VehicleResponse accept(User user, String token, boolean merge) {
        return transferService.accept(user.getId(), token, merge);
    }

    private List<VehicleResponse> listOf(User user) {
        return vehicleListService.findMyVehicles(user.getId(), PageRequest.of(0, 20)).getContent();
    }

    private Long idOf(VehicleResponse response) {
        return vehicleRepository.findByPublicId(response.id()).orElseThrow().getId();
    }

    private static void assertCode(ErrorCode code, Callable<?> action) {
        assertThatThrownBy(action::call).isInstanceOfSatisfying(ApiException.class,
                e -> assertThat(e.getCode()).isEqualTo(code));
    }
}
