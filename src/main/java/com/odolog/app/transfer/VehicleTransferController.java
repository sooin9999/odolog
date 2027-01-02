package com.odolog.app.transfer;

import com.odolog.app.common.auth.LoginUser;
import com.odolog.app.transfer.dto.request.TransferRequest;
import com.odolog.app.transfer.dto.request.TransferTokenRequest;
import com.odolog.app.transfer.dto.response.TransferPreviewResponse;
import com.odolog.app.transfer.dto.response.TransferStatusResponse;
import com.odolog.app.vehicle.dto.response.VehicleResponse;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 차량 이전. 주인의 셋(조회·요청·취소)과 받은 사람의 둘(안내·수락) */
@Tag(name = "transfers")
@RestController
public class VehicleTransferController {

    private final VehicleTransferService transferService;

    public VehicleTransferController(VehicleTransferService transferService) {
        this.transferService = transferService;
    }

    @GetMapping("/api/vehicles/{vehicleId}/transfer")
    public ResponseEntity<TransferStatusResponse> find(@PathVariable String vehicleId, @LoginUser Long requesterId) {
        return ResponseEntity.ok(transferService.find(requesterId, vehicleId));
    }

    /** 받는 주소가 가입돼 있든 아니든 204 */
    @PostMapping("/api/vehicles/{vehicleId}/transfer")
    public ResponseEntity<Void> request(@PathVariable String vehicleId, @Valid @RequestBody TransferRequest request,
                                        @LoginUser Long requesterId) {
        transferService.request(requesterId, vehicleId, request);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/api/vehicles/{vehicleId}/transfer")
    public ResponseEntity<Void> cancel(@PathVariable String vehicleId, @LoginUser Long requesterId) {
        transferService.cancel(requesterId, vehicleId);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/api/vehicle-transfers/preview")
    public ResponseEntity<TransferPreviewResponse> preview(@Valid @RequestBody TransferTokenRequest request,
                                                           @LoginUser Long requesterId) {
        return ResponseEntity.ok(transferService.preview(requesterId, request.token()));
    }

    /** 받은 차를 돌려줌. 화면이 그 차로 감 */
    @PostMapping("/api/vehicle-transfers/accept")
    public ResponseEntity<VehicleResponse> accept(@Valid @RequestBody TransferTokenRequest request,
                                                  @LoginUser Long requesterId) {
        return ResponseEntity.ok(transferService.accept(requesterId, request.token(), request.merges()));
    }
}
