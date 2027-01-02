package com.odolog.app.transfer;

import com.odolog.app.common.exception.ErrorCode;
import com.odolog.app.common.exception.type.ConflictException;
import com.odolog.app.maintenance.MaintenanceRecordRepository;
import com.odolog.app.maintenance.domain.CustomServiceType;
import com.odolog.app.maintenance.domain.MaintenanceRecord;
import com.odolog.app.user.domain.User;
import com.odolog.app.vehicle.VehicleMemberRepository;
import com.odolog.app.vehicle.VehicleRepository;
import com.odolog.app.vehicle.domain.Vehicle;
import com.odolog.app.vehicle.domain.VehicleMember;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 가족에게 넘기기. 차의 주인만 바꿈. 기록·사진은 차를 가리키므로 그대로 따라감
 * 사용자·차량 행을 잠근 트랜잭션 안에서만 부름
 */
@Component
class FamilyHandover {

    private final VehicleRepository vehicleRepository;
    private final VehicleMemberRepository memberRepository;
    private final MaintenanceRecordRepository maintenanceRecordRepository;
    private final CustomTypeCopier customTypeCopier;

    FamilyHandover(VehicleRepository vehicleRepository, VehicleMemberRepository memberRepository,
                   MaintenanceRecordRepository maintenanceRecordRepository, CustomTypeCopier customTypeCopier) {
        this.vehicleRepository = vehicleRepository;
        this.memberRepository = memberRepository;
        this.maintenanceRecordRepository = maintenanceRecordRepository;
        this.customTypeCopier = customTypeCopier;
    }

    Vehicle handOver(Vehicle vehicle, User receiver, boolean keepSharing) {
        // 합치지 않음. 주유·지출까지 겹치면 같은 기록이 두 번 세어짐
        if (vehicleRepository.existsByOwnerIdAndPlateKey(receiver.getId(), vehicle.getPlateKey())) {
            throw new ConflictException(ErrorCode.PLATE_DUPLICATE,
                    "이미 등록하신 차량 번호입니다: " + vehicle.getPlateNumber());
        }

        User previous = vehicle.getOwner();
        List<MaintenanceRecord> records =
                maintenanceRecordRepository.findByVehicleIdOrderByServiceDateDescIdDesc(vehicle.getId());
        Map<Long, CustomServiceType> types = customTypeCopier.copyTypesOf(records, receiver);
        for (MaintenanceRecord record : records) {
            if (record.getCustomType() != null) {
                record.changeType(record.getType(), types.get(record.getCustomType().getId()));
            }
        }
        vehicle.handOverTo(receiver);

        // 새 주인은 공유받은 사람일 수 없음. 나머지 가족은 계속 함께 씀
        memberRepository.deleteByVehicleIdAndUserId(vehicle.getId(), receiver.getId());
        if (keepSharing) {
            memberRepository.save(new VehicleMember(vehicle, previous));
        }
        return vehicle;
    }
}
