package com.odolog.app.transfer;

import com.odolog.app.common.exception.ErrorCode;
import com.odolog.app.common.exception.type.ConflictException;
import com.odolog.app.common.validation.InputLimits;
import com.odolog.app.maintenance.CustomServiceTypeRepository;
import com.odolog.app.maintenance.domain.CustomServiceType;
import com.odolog.app.maintenance.domain.MaintenanceRecord;
import com.odolog.app.user.domain.User;
import org.springframework.stereotype.Component;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 기록이 가리키는 만든 정비 종류를 새 주인에게 복사. 앞 주인의 종류는 그대로(다른 차도 씀)
 * 새 주인에게 같은 이름이 있으면 그것을 쓰고 주기는 건드리지 않음(가져오기와 같은 규칙)
 */
@Component
class CustomTypeCopier {

    private final CustomServiceTypeRepository customServiceTypeRepository;

    CustomTypeCopier(CustomServiceTypeRepository customServiceTypeRepository) {
        this.customServiceTypeRepository = customServiceTypeRepository;
    }

    /** 앞 주인의 종류 id → 새 주인의 종류. 새 주인의 행을 잠근 뒤에 부름(상한) */
    Map<Long, CustomServiceType> copyTypesOf(List<MaintenanceRecord> records, User receiver) {
        Map<Long, CustomServiceType> copies = new HashMap<>();
        long owned = customServiceTypeRepository.countByOwnerId(receiver.getId());
        for (MaintenanceRecord record : records) {
            CustomServiceType source = record.getCustomType();
            if (source == null || copies.containsKey(source.getId())) {
                continue;
            }
            CustomServiceType copy = customServiceTypeRepository
                    .findByOwnerIdAndName(receiver.getId(), source.getName()).orElse(null);
            if (copy == null) {
                if (owned >= InputLimits.MAX_CUSTOM_SERVICE_TYPES) {
                    throw new ConflictException(ErrorCode.SERVICE_TYPE_LIMIT,
                            "정비 종류는 %d개까지 만들 수 있습니다.".formatted(InputLimits.MAX_CUSTOM_SERVICE_TYPES));
                }
                copy = customServiceTypeRepository.save(new CustomServiceType(receiver, source.getName(),
                        source.getIntervalKm(), source.getIntervalMonths()));
                owned++;
            }
            copies.put(source.getId(), copy);
        }
        return copies;
    }
}
