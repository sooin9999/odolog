package com.odolog.app.transfer;

import com.odolog.app.common.exception.ErrorCode;
import com.odolog.app.common.exception.type.ConflictException;
import com.odolog.app.maintenance.MaintenanceRecordRepository;
import com.odolog.app.maintenance.ServiceIntervalRepository;
import com.odolog.app.maintenance.domain.CustomServiceType;
import com.odolog.app.maintenance.domain.MaintenanceRecord;
import com.odolog.app.maintenance.domain.ServiceInterval;
import com.odolog.app.maintenance.domain.ServiceType;
import com.odolog.app.user.domain.User;
import com.odolog.app.vehicle.VehicleMemberRepository;
import com.odolog.app.vehicle.VehicleRepository;
import com.odolog.app.vehicle.domain.Vehicle;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 중고로 팔기. 차량 정보와 정비의 날짜·종류·주행거리만 새 주인에게 복사하고 내 차는 지난 차량으로
 * 넘길 것만 골라 새로 적음. 금액·설명·사진·주유·지출·일정은 읽지도 않아 실수로 딸려 갈 수 없음
 * 사용자·차량 행을 잠근 트랜잭션 안에서만 부름
 */
@Component
class SaleHandover {

    private final VehicleRepository vehicleRepository;
    private final VehicleMemberRepository memberRepository;
    private final MaintenanceRecordRepository maintenanceRecordRepository;
    private final ServiceIntervalRepository serviceIntervalRepository;
    private final CustomTypeCopier customTypeCopier;

    SaleHandover(VehicleRepository vehicleRepository, VehicleMemberRepository memberRepository,
                 MaintenanceRecordRepository maintenanceRecordRepository,
                 ServiceIntervalRepository serviceIntervalRepository, CustomTypeCopier customTypeCopier) {
        this.vehicleRepository = vehicleRepository;
        this.memberRepository = memberRepository;
        this.maintenanceRecordRepository = maintenanceRecordRepository;
        this.serviceIntervalRepository = serviceIntervalRepository;
        this.customTypeCopier = customTypeCopier;
    }

    /** 새 주인의 차를 돌려줌. 같은 번호판의 차가 있으면 merge 에 동의했을 때만 그 차에 더함 */
    Vehicle handOver(Vehicle sold, User receiver, boolean includeCustomTypes, boolean merge, LocalDateTime now) {
        // 기록을 읽기 전에 잠금. 기다린 뒤에 앞선 쓰기의 결과가 보이게
        Vehicle existing = vehicleRepository
                .findLockedByOwnerIdAndPlateKey(receiver.getId(), sold.getPlateKey()).orElse(null);
        if (existing != null && !merge) {
            throw new ConflictException(ErrorCode.PLATE_DUPLICATE,
                    "이미 등록하신 차량 번호입니다: " + sold.getPlateNumber());
        }

        Vehicle received = existing == null ? copyVehicle(sold, receiver) : existing;
        int highest = copyRecords(sold, received, receiver, includeCustomTypes);
        // 있던 차만 기록을 따라 올림. 새 차는 판 차의 값 그대로(기록보다 작으면 정정해 낮춘 값)
        if (existing != null) {
            received.liftOdometerTo(highest);
        }

        memberRepository.deleteByVehicleId(sold.getId());
        sold.archive(now);
        return received;
    }

    private Vehicle copyVehicle(Vehicle sold, User receiver) {
        Vehicle copy = new Vehicle(receiver, sold.getPlateNumber(), sold.getManufacturer(), sold.getModelName(),
                sold.getModelYear());
        copy.updateOdometer(sold.getOdometer());
        copy.changePowertrain(sold.getPowertrain());
        copy.changeFuelType(sold.getFuelType());
        copy.changeColor(sold.getColor());
        if (sold.getCustomColor() != null) {
            copy.changeCustomColor(sold.getCustomColor());
        }
        copy.changeBodyType(sold.getBodyType());
        vehicleRepository.save(copy);

        // 권장 주기는 차의 성질. 빠지면 새 주인의 지남 판정이 기본 주기로 돌아감
        for (ServiceInterval interval : serviceIntervalRepository.findByVehicleId(sold.getId())) {
            serviceIntervalRepository.save(new ServiceInterval(copy, interval.getType(),
                    interval.getIntervalKm(), interval.getIntervalMonths()));
        }
        return copy;
    }

    /** 넣은 기록 중 가장 큰 주행거리 반환(없으면 0) */
    private int copyRecords(Vehicle sold, Vehicle received, User receiver, boolean includeCustomTypes) {
        List<MaintenanceRecord> records = new ArrayList<>(
                maintenanceRecordRepository.findByVehicleIdOrderByServiceDateDescIdDesc(sold.getId()).stream()
                        .filter(record -> includeCustomTypes || record.getCustomType() == null)
                        .toList());
        // 오래된 것부터 넣음. 같은 날 두 건의 앞뒤가 뒤집히지 않게
        Collections.reverse(records);
        Map<Long, CustomServiceType> types = customTypeCopier.copyTypesOf(records, receiver);

        // 이미 적어 둔 같은 정비는 건너뜀. 개수로 세어 같은 날 두 번 한 정비는 지킴
        Map<Key, Integer> existing = new HashMap<>();
        for (MaintenanceRecord record :
                maintenanceRecordRepository.findByVehicleIdOrderByServiceDateDescIdDesc(received.getId())) {
            existing.merge(Key.of(record, record.getCustomType()), 1, Integer::sum);
        }

        int highest = 0;
        for (MaintenanceRecord record : records) {
            CustomServiceType type = record.getCustomType() == null ? null
                    : types.get(record.getCustomType().getId());
            Key key = Key.of(record, type);
            int left = existing.getOrDefault(key, 0);
            if (left > 0) {
                existing.put(key, left - 1);
                continue;
            }
            maintenanceRecordRepository.save(new MaintenanceRecord(received, record.getType(), type, null, null,
                    receiver.getCurrency(), record.getServiceOdometer(), record.getServiceDate()));
            if (record.getServiceOdometer() != null) {
                highest = Math.max(highest, record.getServiceOdometer());
            }
        }
        return highest;
    }

    /** 같은 정비인지. 넘기는 세 가지로만 비교 */
    private record Key(ServiceType type, Long customTypeId, LocalDate date, Integer odometer) {

        static Key of(MaintenanceRecord record, CustomServiceType customType) {
            return new Key(record.getType(), customType == null ? null : customType.getId(),
                    record.getServiceDate(), record.getServiceOdometer());
        }
    }
}
