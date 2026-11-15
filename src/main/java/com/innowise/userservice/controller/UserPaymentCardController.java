package com.innowise.userservice.controller;

import com.innowise.userservice.dto.PaymentCardCreateRequest;
import com.innowise.userservice.dto.PaymentCardResponse;
import com.innowise.userservice.service.PaymentCardService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/users/{userId}/cards")
@RequiredArgsConstructor
public class UserPaymentCardController {
    private final PaymentCardService paymentCardService;

    @PostMapping
    @PreAuthorize("hasRole('ADMIN') or #userId == authentication.principal.claims['user_id']")
    public ResponseEntity<PaymentCardResponse> create(@PathVariable Long userId,
                                                      @Valid @RequestBody PaymentCardCreateRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(paymentCardService.create(userId, request));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN') or #userId == authentication.principal.claims['user_id']")
    public ResponseEntity<List<PaymentCardResponse>> getByUserId(@PathVariable Long userId) {
        return ResponseEntity.ok(paymentCardService.getByUserId(userId));
    }
}
