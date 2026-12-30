package com.odolog.app.garage;

import com.odolog.app.fuel.FuelRecordRepository;
import com.odolog.app.fuel.FuelRecordService;
import com.odolog.app.fuel.dto.request.FuelRecordRegisterRequest;
import com.odolog.app.fuel.dto.request.FuelRecordUpdateRequest;
import com.odolog.app.maintenance.MaintenanceRecordRepository;
import com.odolog.app.maintenance.MaintenanceRecordService;
import com.odolog.app.maintenance.domain.ServiceType;
import com.odolog.app.maintenance.dto.request.MaintenanceRecordRegisterRequest;
import com.odolog.app.maintenance.dto.request.MaintenanceRecordUpdateRequest;
import com.odolog.app.user.UserRepository;
import com.odolog.app.user.domain.User;
import com.odolog.app.vehicle.VehicleRepository;
import com.odolog.app.vehicle.VehicleService;
import com.odolog.app.vehicle.dto.request.UpdateOdometerRequest;
import com.odolog.app.vehicle.dto.request.VehicleRegisterRequest;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;

import java.math.BigDecimal;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 기록을 고치거나 지우면 그 기록이 올린 차량 주행거리도 따라가는지. 주유·정비를 함께 봐서 실제 DB 로
 * 이 클래스에 @Transactional 금지. 요청마다 트랜잭션이 따로여야 함
 */
@SpringBootTest
class OdometerFollowsRecordsTest {

    private static final LocalDate DAY = LocalDate.of(2026, 1, 2);

    @Autowired
    private VehicleService vehicleService;
    @Autowired
    private FuelRecordService fuelRecordService;
    @Autowired
    private MaintenanceRecordService maintenanceRecordService;
    @Autowired
    private FuelRecordRepository fuelRecordRepository;
    @Autowired
    private MaintenanceRecordRepository maintenanceRecordRepository;
    @Autowired
    private VehicleRepository vehicleRepository;
    @Autowired
    private UserRepository userRepository;

    private Long userId;
    private String carId;

    @BeforeEach
    void setUp() {
        userId = userRepository.save(new User("follow@odolog.com", "encoded-pw", "차주")).getId();
        carId = vehicleService.register(userId,
                new VehicleRegisterRequest("12가3456", "기아", "카니발", 2020, 100)).getPublicId();
    }

    @AfterEach
    void tearDown() {
        fuelRecordRepository.deleteAll();
        maintenanceRecordRepository.deleteAll();
        vehicleRepository.deleteAll();
        userRepository.deleteAll();
    }

    private String fuel(int odometer) {
        return fuelRecordService.register(userId, carId,
                new FuelRecordRegisterRequest(DAY, odometer, new BigDecimal("40.00"), 60000, null)).id();
    }

    private void changeFuel(String id, int odometer) {
        fuelRecordService.update(userId, carId, id,
                new FuelRecordUpdateRequest(null, odometer, null, null, null, null, null, null));
    }

    private String service(int odometer) {
        return maintenanceRecordService.register(userId, carId,
                new MaintenanceRecordRegisterRequest(ServiceType.ENGINE_OIL, null, null, odometer, DAY)).getPublicId();
    }

    private void changeService(String id, Integer odometer, Boolean clear) {
        maintenanceRecordService.update(userId, carId, id,
                new MaintenanceRecordUpdateRequest(null, null, null, odometer, null, null, clear));
    }

    private void state(int odometer, Boolean force) {
        vehicleService.updateOdometer(userId, carId, new UpdateOdometerRequest(odometer, force));
    }

    private int odometer() {
        return vehicleRepository.findByPublicId(carId).orElseThrow().getOdometer();
    }

    @Test
    @DisplayName("주유를 500 으로 적었다 450 으로 고치면 차량도 450, 다시 올리면 따라 오르고, 지우면 처음 값으로")
    void fuelCorrectionIsFollowed() {
        String id = fuel(500);
        assertThat(odometer()).isEqualTo(500);

        changeFuel(id, 450);
        assertThat(odometer()).isEqualTo(450);
        changeFuel(id, 600);
        assertThat(odometer()).isEqualTo(600);

        fuelRecordService.delete(userId, carId, id);
        assertThat(odometer()).isEqualTo(100);
    }

    @Test
    @DisplayName("정비도 같다 — 낮추기·비우기·지우기")
    void maintenanceCorrectionIsFollowed() {
        String id = service(500);
        changeService(id, 450, null);
        assertThat(odometer()).isEqualTo(450);
        changeService(id, null, true);
        assertThat(odometer()).isEqualTo(100);

        String other = service(700);
        maintenanceRecordService.delete(userId, carId, other);
        assertThat(odometer()).isEqualTo(100);
    }

    @Test
    @DisplayName("남은 기록 중 가장 큰 값까지만 내려간다 — 주유와 정비를 함께 본다")
    void fallsBackToHighestRemainingRecord() {
        service(400);
        fuel(300);
        String wrong = fuel(5000);

        changeFuel(wrong, 350);
        assertThat(odometer()).isEqualTo(400);
    }

    @Test
    @DisplayName("가장 큰 기록이 아니면 고치거나 지워도 차량 값은 그대로다")
    void lowerRecordDoesNotMoveVehicle() {
        String old = fuel(300);
        fuel(500);

        changeFuel(old, 250);
        assertThat(odometer()).isEqualTo(500);
        fuelRecordService.delete(userId, carId, old);
        assertThat(odometer()).isEqualTo(500);
    }

    @Test
    @DisplayName("직접 적은 주행거리 아래로는 내려가지 않는다 — 기록과 값이 같아도")
    void statedOdometerIsFloor() {
        String id = fuel(500);
        state(500, null);

        changeFuel(id, 450);
        assertThat(odometer()).isEqualTo(500);
        fuelRecordService.delete(userId, carId, id);
        assertThat(odometer()).isEqualTo(500);
    }

    @Test
    @DisplayName("정정으로 물린 큰 기록은 되살아나지 않는다 — 그 뒤 기록을 고쳐도")
    void correctedAwayRecordStaysAway() {
        fuel(50_000);
        state(200, true);
        String next = fuel(300);

        changeFuel(next, 250);
        assertThat(odometer()).isEqualTo(250);
    }
}
