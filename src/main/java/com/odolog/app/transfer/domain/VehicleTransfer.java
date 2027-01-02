package com.odolog.app.transfer.domain;

import com.odolog.app.common.domain.BaseTimeEntity;
import com.odolog.app.vehicle.domain.Vehicle;
import jakarta.persistence.Column;
import jakarta.persistence.Convert;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.ForeignKey;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import org.hibernate.annotations.OnDelete;
import org.hibernate.annotations.OnDeleteAction;

import java.time.LocalDateTime;

/**
 * 차량 이전 요청. 받는 주소로 보낸 링크의 해시. 수락·취소하면 행을 지움
 * 차 한 대에 하나(다시 보내면 앞 링크를 지움). 차가 지워지면 DB 가 함께 지움
 */
@Entity
@Table(
        name = "vehicle_transfers",
        uniqueConstraints = {
                @UniqueConstraint(name = "uk_vehicle_transfers_vehicle", columnNames = "vehicle_id"),
                @UniqueConstraint(name = "uk_vehicle_transfers_token_hash", columnNames = "token_hash")
        })
public class VehicleTransfer extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @OnDelete(action = OnDeleteAction.CASCADE)
    @JoinColumn(name = "vehicle_id", nullable = false, foreignKey = @ForeignKey(name = "fk_vehicle_transfers_vehicle"))
    private Vehicle vehicle;

    /** 받는 주소. 주인이 적은 그대로(가입 여부와 무관) */
    @Column(nullable = false, length = 100)
    private String email;

    @Convert(converter = TransferPurpose.Converter.class)
    @Column(nullable = false, length = 10)
    private TransferPurpose purpose;

    /** 중고로 팔 때 내가 만든 정비 종류와 그 기록도 넘길지. 가족은 늘 넘어감 */
    @Column(name = "include_custom_types", nullable = false)
    private boolean includeCustomTypes;

    /** 가족에게 넘긴 뒤 나도 공유받은 사람으로 남을지. 중고는 늘 false */
    @Column(name = "keep_sharing", nullable = false)
    private boolean keepSharing;

    /** SHA-256 16진수 */
    @Column(name = "token_hash", nullable = false, length = 64)
    private String tokenHash;

    @Column(name = "expires_at", nullable = false)
    private LocalDateTime expiresAt;

    protected VehicleTransfer() {
    }

    public VehicleTransfer(Vehicle vehicle, String email, TransferPurpose purpose, boolean includeCustomTypes,
                           boolean keepSharing, String tokenHash, LocalDateTime expiresAt) {
        this.vehicle = vehicle;
        this.email = email;
        this.purpose = purpose;
        this.includeCustomTypes = purpose == TransferPurpose.FAMILY || includeCustomTypes;
        this.keepSharing = purpose == TransferPurpose.FAMILY && keepSharing;
        this.tokenHash = tokenHash;
        this.expiresAt = expiresAt;
    }

    /** 수락하면 행을 지우므로 만료만 봄 */
    public boolean isUsable(LocalDateTime now) {
        return now.isBefore(expiresAt);
    }

    public Long getId() {
        return id;
    }

    public Vehicle getVehicle() {
        return vehicle;
    }

    public String getEmail() {
        return email;
    }

    public TransferPurpose getPurpose() {
        return purpose;
    }

    public boolean isIncludeCustomTypes() {
        return includeCustomTypes;
    }

    public boolean isKeepSharing() {
        return keepSharing;
    }

    public LocalDateTime getExpiresAt() {
        return expiresAt;
    }
}
