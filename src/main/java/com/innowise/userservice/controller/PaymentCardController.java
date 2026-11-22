package com.innowise.userservice.controller;

import com.innowise.userservice.dto.CardStatusRequest;
import com.innowise.userservice.dto.PaymentCardResponse;
import com.innowise.userservice.dto.PaymentCardUpdateRequest;
import com.innowise.userservice.service.PaymentCardService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/cards")
@RequiredArgsConstructor
public class PaymentCardController {

    private final PaymentCardService paymentCardService;

    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') or @paymentCardService.isCardOwner(#id, T(java.lang.Long).valueOf(authentication.principal.claims['userId'].toString()))")
    public ResponseEntity<PaymentCardResponse> getById(@PathVariable Long id) {
        return ResponseEntity.ok(paymentCardService.getById(id));
    }

    @GetMapping
    @PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<Page<PaymentCardResponse>> getAll(
            @RequestParam(required = false) String name,
            @RequestParam(required = false) String surname,
            @PageableDefault(size = 20, sort = "id") Pageable pageable) {
        return ResponseEntity.ok(paymentCardService.getAll(name, surname, pageable));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') or @paymentCardService.isCardOwner(#id, T(java.lang.Long).valueOf(authentication.principal.claims['userId'].toString()))")
    public ResponseEntity<PaymentCardResponse> update(@PathVariable Long id,
                                                      @Valid @RequestBody PaymentCardUpdateRequest request) {
        return ResponseEntity.ok(paymentCardService.update(id, request));
    }

    @PatchMapping("/{id}/activate")
    @PreAuthorize("hasRole('ADMIN') or @paymentCardService.isCardOwner(#id, T(java.lang.Long).valueOf(authentication.principal.claims['userId'].toString()))")
    public ResponseEntity<Void> activate(@PathVariable Long id) {
        paymentCardService.activate(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/deactivate")
    @PreAuthorize("hasRole('ADMIN') or @paymentCardService.isCardOwner(#id, T(java.lang.Long).valueOf(authentication.principal.claims['userId'].toString()))")
    public ResponseEntity<Void> deactivate(@PathVariable Long id) {
        paymentCardService.deactivate(id);
        return ResponseEntity.noContent().build();
    }

    @DeleteMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN') or @paymentCardService.isCardOwner(#id, T(java.lang.Long).valueOf(authentication.principal.claims['userId'].toString()))")
    public ResponseEntity<Void> delete(@PathVariable Long id) {
        paymentCardService.delete(id);
        return ResponseEntity.noContent().build();
    }

    @PatchMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN') or @paymentCardService.isCardOwner(#id, T(java.lang.Long).valueOf(authentication.principal.claims['userId'].toString()))")
    public ResponseEntity<Void> updateStatus(@PathVariable Long id,
                                             @Valid @RequestBody CardStatusRequest request) {
        if (Boolean.TRUE.equals(request.getActive())) {
            paymentCardService.activate(id);
        } else {
            paymentCardService.deactivate(id);
        }
        return ResponseEntity.noContent().build();
    }
}