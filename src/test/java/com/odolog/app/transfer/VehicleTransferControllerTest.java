package com.odolog.app.transfer;

import com.odolog.app.common.auth.SessionConst;
import com.odolog.app.transfer.domain.TransferPurpose;
import com.odolog.app.transfer.dto.request.TransferRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/** 이전 API 의 입력 검증과 안 보낸 칸의 기본값. 동작은 VehicleTransferFlowTest */
@WebMvcTest(VehicleTransferController.class)
class VehicleTransferControllerTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private VehicleTransferService transferService;

    private MockHttpSession session;

    @BeforeEach
    void setUp() {
        session = new MockHttpSession();
        session.setAttribute(SessionConst.LOGIN_USER_ID, 1L);
    }

    @Test
    @DisplayName("목적은 꼭 골라야 한다. 빠지거나 모르는 값이면 400 이고 아무 일도 하지 않는다")
    void purposeIsRequired() throws Exception {
        mockMvc.perform(post("/api/vehicles/car/transfer").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@odolog.com\"}"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.field").value("purpose"));
        mockMvc.perform(post("/api/vehicles/car/transfer").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@odolog.com\",\"purpose\":\"GIFT\"}"))
                .andExpect(status().isBadRequest());

        verify(transferService, never()).request(any(), any(), any());
    }

    @Test
    @DisplayName("요청은 세션 사용자로 하고 204")
    void request() throws Exception {
        mockMvc.perform(post("/api/vehicles/car/transfer").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"a@odolog.com\",\"purpose\":\"FAMILY\",\"keepSharing\":true}"))
                .andExpect(status().isNoContent());

        verify(transferService).request(1L, "car",
                new TransferRequest("a@odolog.com", TransferPurpose.FAMILY, null, true));
    }

    @Test
    @DisplayName("합치기에 동의하는 칸을 안 보내면 동의하지 않은 것이다")
    void acceptDoesNotMergeByDefault() throws Exception {
        mockMvc.perform(post("/api/vehicle-transfers/accept").session(session).contentType(MediaType.APPLICATION_JSON)
                        .content("{\"token\":\"tok\"}"))
                .andExpect(status().isOk());

        verify(transferService).accept(1L, "tok", false);
    }
}
