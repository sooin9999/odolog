package com.odolog.app.transfer;

import com.odolog.app.common.auth.LoginAttemptLimiter;
import com.odolog.app.common.exception.ErrorCode;
import com.odolog.app.common.exception.type.InvalidRequestException;
import com.odolog.app.common.exception.type.ResourceNotFoundException;
import com.odolog.app.common.exception.type.TooManyRequestsException;
import com.odolog.app.expense.ExpenseRepository;
import com.odolog.app.fuel.FuelRecordRepository;
import com.odolog.app.maintenance.MaintenanceRecordRepository;
import com.odolog.app.renewal.RenewalRepository;
import com.odolog.app.share.VehicleInvitationRepository;
import com.odolog.app.transfer.domain.TransferPurpose;
import com.odolog.app.transfer.domain.VehicleTransfer;
import com.odolog.app.transfer.dto.request.TransferRequest;
import com.odolog.app.transfer.dto.response.TransferContents;
import com.odolog.app.transfer.dto.response.TransferPreviewResponse;
import com.odolog.app.transfer.dto.response.TransferStatusResponse;
import com.odolog.app.user.LinkToken;
import com.odolog.app.user.UserRepository;
import com.odolog.app.user.UserService;
import com.odolog.app.user.domain.User;
import com.odolog.app.vehicle.VehicleRepository;
import com.odolog.app.vehicle.VehicleService;
import com.odolog.app.vehicle.domain.Vehicle;
import com.odolog.app.vehicle.dto.response.VehicleResponse;
import org.springframework.stereotype.Service;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.LocalDateTime;

/**
 * 차량 이전. 주인이 목적을 정해 주소로 요청 → 받은 사람이 링크를 열고 로그인해 수락
 * 여기는 요청·취소·안내·수락의 순서까지. 수락한 뒤의 일은 목적마다 SaleHandover·FamilyHandover
 * 잠금 순서는 사용자 행(id 순) → 차량 행 → 요청 행
 */
@Service
@Transactional(readOnly = true)
public class VehicleTransferService {

    /** 링크 유효 기간(일). 공유 초대와 같음 */
    public static final int VALID_DAYS = 7;

    /** 한 계정이 보내는 이전 메일 폭주 방지. 세션 사용자 id 기준 */
    static final String RATE_LIMIT_PREFIX = "vehicle-transfer:";
    static final String DAILY_LIMIT_PREFIX = "vehicle-transfer-day:";
    public static final int DAILY_REQUESTS = 10;

    private final VehicleService vehicleService;
    private final VehicleRepository vehicleRepository;
    private final VehicleTransferRepository transferRepository;
    private final VehicleInvitationRepository invitationRepository;
    private final MaintenanceRecordRepository maintenanceRecordRepository;
    private final FuelRecordRepository fuelRecordRepository;
    private final ExpenseRepository expenseRepository;
    private final RenewalRepository renewalRepository;
    private final UserRepository userRepository;
    private final UserService userService;
    private final SaleHandover saleHandover;
    private final FamilyHandover familyHandover;
    private final VehicleTransferMailer mailer;
    private final LoginAttemptLimiter rateLimiter;
    private final TransactionTemplate transactionTemplate;

    public VehicleTransferService(VehicleService vehicleService, VehicleRepository vehicleRepository,
                                  VehicleTransferRepository transferRepository,
                                  VehicleInvitationRepository invitationRepository,
                                  MaintenanceRecordRepository maintenanceRecordRepository,
                                  FuelRecordRepository fuelRecordRepository, ExpenseRepository expenseRepository,
                                  RenewalRepository renewalRepository, UserRepository userRepository,
                                  UserService userService, SaleHandover saleHandover, FamilyHandover familyHandover,
                                  VehicleTransferMailer mailer, LoginAttemptLimiter rateLimiter,
                                  PlatformTransactionManager transactionManager) {
        this.vehicleService = vehicleService;
        this.vehicleRepository = vehicleRepository;
        this.transferRepository = transferRepository;
        this.invitationRepository = invitationRepository;
        this.maintenanceRecordRepository = maintenanceRecordRepository;
        this.fuelRecordRepository = fuelRecordRepository;
        this.expenseRepository = expenseRepository;
        this.renewalRepository = renewalRepository;
        this.userRepository = userRepository;
        this.userService = userService;
        this.saleHandover = saleHandover;
        this.familyHandover = familyHandover;
        this.mailer = mailer;
        this.rateLimiter = rateLimiter;
        this.transactionTemplate = new TransactionTemplate(transactionManager);
    }

    /** 주인만. 기다리는 요청과 차에 쌓인 기록 수 */
    public TransferStatusResponse find(Long requesterId, String vehicleId) {
        Vehicle vehicle = vehicleService.findOwnedVehicle(requesterId, vehicleId);
        TransferStatusResponse.Pending pending = transferRepository
                .findByVehicleIdAndExpiresAtAfter(vehicle.getId(), LocalDateTime.now())
                .map(transfer -> new TransferStatusResponse.Pending(transfer.getEmail(), transfer.getPurpose(),
                        transfer.isIncludeCustomTypes(), transfer.isKeepSharing(), transfer.getExpiresAt()))
                .orElse(null);
        return new TransferStatusResponse(pending, contentsOf(vehicle));
    }

    /**
     * 주소로 이전 링크. 가입된 주소든 아니든 같은 동작이라 응답이 존재를 말하지 않음(규칙 15)
     * 다시 보내면 앞 링크는 지움
     */
    @Transactional
    public void request(Long requesterId, String vehicleId, TransferRequest request) {
        rateLimiter.acquire(RATE_LIMIT_PREFIX + requesterId,
                ErrorCode.TOO_MANY_TRANSFER_REQUESTS, "차량 이전 요청이 너무 많습니다.");
        try {
            rateLimiter.acquireDaily(DAILY_LIMIT_PREFIX + requesterId, DAILY_REQUESTS,
                    ErrorCode.MAIL_REQUEST_DAILY_LIMIT, "차량 이전 요청은 하루 " + DAILY_REQUESTS + "번까지입니다.");
        } catch (TooManyRequestsException e) {
            // 하루 한도로 거절된 시도는 10분 한도에서 되돌림. 내일 첫 시도가 오늘 누른 횟수로 막히지 않게
            rateLimiter.refund(RATE_LIMIT_PREFIX + requesterId);
            throw e;
        }
        mailer.requireCapacity();

        // 첫 조회가 차량 행 잠금. 수락·취소·차량 삭제와 한 줄로 세움
        Vehicle vehicle = vehicleService.findOwnedVehicleForUpdate(requesterId, vehicleId);
        User owner = vehicle.getOwner();

        // 같은 주소인지는 DB 가 판단. 자기 주소라 알려도 됨
        boolean self = userRepository.findByEmail(request.email())
                .map(user -> user.getId().equals(requesterId))
                .orElse(false);
        if (self) {
            throw new InvalidRequestException(ErrorCode.TRANSFER_SELF, "자기 차는 자신에게 넘길 수 없습니다.", "email");
        }

        transferRepository.deleteByVehicleId(vehicle.getId());
        String token = LinkToken.generate();
        transferRepository.save(new VehicleTransfer(vehicle, request.email(), request.purpose(),
                request.includesCustomTypes(), request.keepsSharing(), LinkToken.hash(token),
                LocalDateTime.now().plusDays(VALID_DAYS)));
        mailer.sendRequest(request.email(), token, owner.getNickname(),
                vehicle.getManufacturer() + " " + vehicle.getModelName(), VALID_DAYS, owner.getLanguage());
    }

    /** 주인이 거둠. 이미 수락했으면 내 차가 아니거나 지난 차량이라 앞에서 걸림 */
    @Transactional
    public void cancel(Long requesterId, String vehicleId) {
        Vehicle vehicle = vehicleService.findOwnedVehicleForUpdate(requesterId, vehicleId);
        if (transferRepository.deleteByVehicleId(vehicle.getId()) == 0) {
            throw new ResourceNotFoundException(ErrorCode.TRANSFER_NOT_FOUND, "기다리는 이전 요청이 없습니다: " + vehicleId);
        }
    }

    /** 수락 화면의 안내. 링크를 가진 로그인 사용자에게만 */
    public TransferPreviewResponse preview(Long requesterId, String token) {
        VehicleTransfer transfer = transferRepository
                .findUsableWithVehicle(LinkToken.hash(token), LocalDateTime.now())
                .orElseThrow(VehicleTransferService::invalidLink);
        Vehicle vehicle = transfer.getVehicle();
        boolean mine = vehicle.getOwner().getId().equals(requesterId);
        boolean family = transfer.getPurpose() == TransferPurpose.FAMILY;

        return new TransferPreviewResponse(transfer.getPurpose(), vehicle.getManufacturer(), vehicle.getModelName(),
                vehicle.getPlateNumber(), vehicle.getOwner().getNickname(), mine,
                !mine && vehicleRepository.existsByOwnerIdAndPlateKey(requesterId, vehicle.getPlateKey()),
                family ? vehicle.getOwner().getCurrency() : null,
                family ? contentsOf(vehicle) : soldContentsOf(vehicle, transfer.isIncludeCustomTypes()));
    }

    /**
     * 수락. 링크는 한 번만. 새 주인의 차를 돌려줌
     * 차와 주인을 잠금 없이 먼저 찾고, 새 트랜잭션에서 사용자 둘 → 차량 순서로 잠금
     */
    @Transactional(propagation = Propagation.NOT_SUPPORTED)
    public VehicleResponse accept(Long requesterId, String token, boolean merge) {
        String tokenHash = LinkToken.hash(token);
        VehicleTransferRepository.Target target = transferRepository
                .findUsableTarget(tokenHash, LocalDateTime.now())
                .orElseThrow(VehicleTransferService::invalidLink);
        if (target.ownerId().equals(requesterId)) {
            throw new InvalidRequestException(ErrorCode.TRANSFER_SELF, "자기 차의 이전 요청은 수락할 수 없습니다.");
        }

        return transactionTemplate.execute(status -> {
            // 탈퇴·가져오기도 사용자 행부터 잠금. 둘이 서로 주고받아도 엇갈리지 않게 id 순
            User first = userService.findByIdForUpdate(Math.min(target.ownerId(), requesterId));
            User second = userService.findByIdForUpdate(Math.max(target.ownerId(), requesterId));
            User receiver = first.getId().equals(requesterId) ? first : second;
            Vehicle vehicle = vehicleRepository.findLockedById(target.vehicleId())
                    .orElseThrow(VehicleTransferService::invalidLink);
            // 잠금을 기다리는 사이 쓰였거나 취소된 링크 거름
            VehicleTransfer transfer = transferRepository.findByTokenHash(tokenHash)
                    .filter(found -> found.isUsable(LocalDateTime.now()))
                    .orElseThrow(VehicleTransferService::invalidLink);

            Vehicle received = switch (transfer.getPurpose()) {
                case SALE -> saleHandover.handOver(vehicle, receiver, transfer.isIncludeCustomTypes(), merge,
                        LocalDateTime.now());
                case FAMILY -> familyHandover.handOver(vehicle, receiver, transfer.isKeepSharing());
            };
            // 앞 주인이 보낸 공유 초대가 새 주인의 차를 열지 않게
            invitationRepository.deleteByVehicleId(vehicle.getId());
            transferRepository.deleteByVehicleId(vehicle.getId());
            return VehicleResponse.of(received, requesterId);
        });
    }

    private TransferContents contentsOf(Vehicle vehicle) {
        Long id = vehicle.getId();
        return new TransferContents(maintenanceRecordRepository.countByVehicleId(id),
                maintenanceRecordRepository.countByVehicleIdAndCustomTypeIsNotNull(id),
                fuelRecordRepository.countByVehicleId(id), expenseRepository.countByVehicleId(id),
                renewalRepository.countByVehicleId(id));
    }

    /** 중고로 받는 것만. 넘기지 않는 기록은 몇 건인지도 알리지 않음 */
    private TransferContents soldContentsOf(Vehicle vehicle, boolean includeCustomTypes) {
        long all = maintenanceRecordRepository.countByVehicleId(vehicle.getId());
        long custom = maintenanceRecordRepository.countByVehicleIdAndCustomTypeIsNotNull(vehicle.getId());
        return includeCustomTypes ? new TransferContents(all, custom, 0, 0, 0)
                : new TransferContents(all - custom, 0, 0, 0, 0);
    }

    /** 만료·사용·취소를 가르지 않음. 로그인한 채로 여는 링크라 401(세션 만료로 읽힘) 대신 404 */
    private static ResourceNotFoundException invalidLink() {
        return new ResourceNotFoundException(ErrorCode.TRANSFER_LINK_INVALID, "차량 이전 링크가 만료되었거나 이미 사용되었습니다.");
    }
}
