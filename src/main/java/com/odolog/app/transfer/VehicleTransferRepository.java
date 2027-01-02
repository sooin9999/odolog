package com.odolog.app.transfer;

import com.odolog.app.transfer.domain.VehicleTransfer;
import jakarta.persistence.LockModeType;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Modifying;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.Optional;

public interface VehicleTransferRepository extends JpaRepository<VehicleTransfer, Long> {

    /** 행 잠금. 같은 링크를 두 번 눌러도 한 번만 들어감. 차량 행을 잠근 뒤에 부름 */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<VehicleTransfer> findByTokenHash(String tokenHash);

    /** 수락이 먼저 잠글 차와 주인. 잠금 없이 */
    record Target(Long vehicleId, Long ownerId) {
    }

    @Query("select new com.odolog.app.transfer.VehicleTransferRepository$Target(t.vehicle.id, t.vehicle.owner.id)"
            + " from VehicleTransfer t where t.tokenHash = :tokenHash and t.expiresAt > :now")
    Optional<Target> findUsableTarget(@Param("tokenHash") String tokenHash, @Param("now") LocalDateTime now);

    /** 수락 화면의 안내. 차와 주인을 같이 읽음 */
    @Query("select t from VehicleTransfer t join fetch t.vehicle v join fetch v.owner"
            + " where t.tokenHash = :tokenHash and t.expiresAt > :now")
    Optional<VehicleTransfer> findUsableWithVehicle(@Param("tokenHash") String tokenHash,
                                                    @Param("now") LocalDateTime now);

    Optional<VehicleTransfer> findByVehicleIdAndExpiresAtAfter(Long vehicleId, LocalDateTime now);

    /** 취소·다시 보내기·수락. DELETE 한 문장 */
    @Modifying(flushAutomatically = true)
    @Query("delete from VehicleTransfer t where t.vehicle.id = :vehicleId")
    int deleteByVehicleId(@Param("vehicleId") Long vehicleId);
}
