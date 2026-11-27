package com.flashsale.engine.controller;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.flashsale.engine.config.SecurityConfig;
import com.flashsale.engine.domain.enums.OrderStatus;
import com.flashsale.engine.dto.request.PurchaseRequest;
import com.flashsale.engine.dto.response.PurchaseResponse;
import com.flashsale.engine.exception.GlobalExceptionHandler;
import com.flashsale.engine.exception.OutOfStockException;
import com.flashsale.engine.service.ReservationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.WebMvcTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.web.servlet.MockMvc;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Web layer slice test for {@link ReservationController}.
 * Uses {@code @WebMvcTest} to load only the web layer (no full Spring context).
 */
@WebMvcTest(ReservationController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@DisplayName("ReservationController — Web Layer Tests")
class ReservationControllerTest {

    @Autowired private MockMvc     mockMvc;
    @Autowired private ObjectMapper mapper;

    @MockBean private ReservationService reservationService;

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("POST /purchase returns 202 Accepted on successful reservation")
    void purchase_validRequest_returns202() throws Exception {
        PurchaseRequest request = new PurchaseRequest();
        request.setIdempotencyKey(UUID.randomUUID().toString());
        request.setCustomerId("cust-1");
        request.setQuantity(2);

        PurchaseResponse response = PurchaseResponse.builder()
                .orderId(UUID.randomUUID())
                .idempotencyKey(request.getIdempotencyKey())
                .customerId("cust-1")
                .flashSaleId(1L)
                .productCode("TEST-001")
                .quantity(2)
                .unitPrice(BigDecimal.valueOf(150))
                .totalAmount(BigDecimal.valueOf(300))
                .status(OrderStatus.PENDING)
                .reservedAt(Instant.now())
                .isDuplicate(false)
                .build();

        when(reservationService.reserve(eq(1L), any())).thenReturn(response);

        mockMvc.perform(post("/api/v1/sales/1/purchase")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(request)))
                .andExpect(status().isAccepted())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.isDuplicate").value(false))
                .andExpect(jsonPath("$.quantity").value(2));
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("POST /purchase returns 409 Conflict when out of stock")
    void purchase_outOfStock_returns409() throws Exception {
        PurchaseRequest request = new PurchaseRequest();
        request.setIdempotencyKey(UUID.randomUUID().toString());
        request.setCustomerId("cust-1");
        request.setQuantity(1);

        when(reservationService.reserve(eq(1L), any())).thenThrow(new OutOfStockException(1L));

        mockMvc.perform(post("/api/v1/sales/1/purchase")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(request)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.error").value("Conflict"));
    }

    @Test
    @DisplayName("POST /purchase returns 401 for unauthenticated request")
    void purchase_unauthenticated_returns401() throws Exception {
        PurchaseRequest request = new PurchaseRequest();
        request.setIdempotencyKey(UUID.randomUUID().toString());
        request.setCustomerId("cust-1");
        request.setQuantity(1);

        mockMvc.perform(post("/api/v1/sales/1/purchase")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(request)))
                .andExpect(status().isUnauthorized());
    }

    @Test
    @WithMockUser(roles = "CUSTOMER")
    @DisplayName("POST /purchase returns 400 when idempotency key is missing")
    void purchase_missingIdempotencyKey_returns400() throws Exception {
        PurchaseRequest request = new PurchaseRequest();
        // No idempotency key
        request.setCustomerId("cust-1");
        request.setQuantity(1);

        mockMvc.perform(post("/api/v1/sales/1/purchase")
                        .with(csrf())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(mapper.writeValueAsString(request)))
                .andExpect(status().isBadRequest());
    }
}
