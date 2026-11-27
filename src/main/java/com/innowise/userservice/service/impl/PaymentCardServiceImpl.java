package com.innowise.userservice.service.impl;

import com.innowise.userservice.dto.PaymentCardCreateRequest;
import com.innowise.userservice.dto.PaymentCardResponse;
import com.innowise.userservice.dto.PaymentCardUpdateRequest;
import com.innowise.userservice.entity.PaymentCard;
import com.innowise.userservice.entity.User;
import com.innowise.userservice.exception.CardLimitExceededException;
import com.innowise.userservice.exception.CardNotFoundException;
import com.innowise.userservice.exception.ConflictException;
import com.innowise.userservice.mapper.PaymentCardMapper;
import com.innowise.userservice.repository.PaymentCardRepository;
import com.innowise.userservice.repository.UserRepository;
import com.innowise.userservice.repository.specification.PaymentCardSpecification;
import com.innowise.userservice.service.PaymentCardService;
import lombok.RequiredArgsConstructor;
import org.springframework.cache.annotation.CacheEvict;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;

@Service("paymentCardService")
@RequiredArgsConstructor
public class PaymentCardServiceImpl implements PaymentCardService {
    private static final long MAX_CARDS_PER_USER = 5;
    private static final String CARD_NOT_FOUND = "Card not found: ";
    private final PaymentCardRepository cardRepository;
    private final UserRepository userRepository;
    private final PaymentCardMapper cardMapper;

    @Override
    @Transactional
    @CacheEvict(value = "users", key = "#userId")
    public PaymentCardResponse create(Long userId, PaymentCardCreateRequest request) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> new CardNotFoundException("User " + userId + " not found"));
        if (cardRepository.countByUserIdAndActiveTrue(user.getId()) >= MAX_CARDS_PER_USER) {
            throw new CardLimitExceededException("User already has " + MAX_CARDS_PER_USER + " active cards");
        }
        if (cardRepository.existsByNumber(request.getNumber())) {
            throw new ConflictException("Card number already exists");
        }
        PaymentCard card = cardMapper.toEntity(request);
        card.setUser(user);
        return cardMapper.toResponse(cardRepository.save(card));
    }

    @Override
    @Transactional(readOnly = true)
    public PaymentCardResponse getById(Long id) {
        PaymentCard card = cardRepository.findById(id)
                .orElseThrow(() -> new CardNotFoundException(CARD_NOT_FOUND + id));
        return cardMapper.toResponse(card);
    }

    @Override
    @Transactional(readOnly = true)
    public Page<PaymentCardResponse> getAll(String name, String surname, Pageable pageable) {
        Specification<PaymentCard> specification = Specification
                .where(PaymentCardSpecification.userNameLike(name))
                .and(PaymentCardSpecification.userSurnameLike(surname));
        return cardRepository.findAll(specification, pageable).map(cardMapper::toResponse);
    }

    @Override
    @Transactional(readOnly = true)
    public List<PaymentCardResponse> getByUserId(Long userId) {
        if (!userRepository.existsById(userId)) {
            throw new CardNotFoundException("User " + userId + " not found");
        }
        return cardRepository.findByUserId(userId).stream()
                .map(cardMapper::toResponse)
                .toList();
    }

    @Override
    @Transactional
    @CacheEvict(value = "users", allEntries = true)
    public PaymentCardResponse update(Long id, PaymentCardUpdateRequest request) {
        PaymentCard card = cardRepository.findById(id)
                .orElseThrow(() -> new CardNotFoundException(CARD_NOT_FOUND + id));
        if (request.getNumber() != null && !request.getNumber().equals(card.getNumber())
                && cardRepository.existsByNumber(request.getNumber())) {
            throw new ConflictException("Card number already in use");
        }
        cardMapper.updateEntity(request, card);
        return cardMapper.toResponse(cardRepository.save(card));
    }

    @Override
    @Transactional
    @CacheEvict(value = "users", allEntries = true)
    public void activate(Long id) {
        PaymentCard card = cardRepository.findById(id)
                .orElseThrow(() -> new CardNotFoundException(CARD_NOT_FOUND + id));
        if (Boolean.FALSE.equals(card.getActive())
                && cardRepository.countByUserIdAndActiveTrue(card.getUser().getId()) >= MAX_CARDS_PER_USER) {
            throw new CardLimitExceededException("User already has " + MAX_CARDS_PER_USER + " active cards");
        }
        int updated = cardRepository.updateActive(id, true, LocalDateTime.now());
        if (updated == 0) {
            throw new CardNotFoundException(CARD_NOT_FOUND + id);
        }
    }

    @Override
    @Transactional
    @CacheEvict(value = "users", allEntries = true)
    public void deactivate(Long id) {
        int updated = cardRepository.updateActive(id, false, LocalDateTime.now());
        if (updated == 0) {
            throw new CardNotFoundException(CARD_NOT_FOUND + id);
        }
    }

    @Override
    @Transactional
    @CacheEvict(value = "users", allEntries = true)
    public void delete(Long id) {
        if (!cardRepository.existsById(id)) {
            throw new CardNotFoundException(CARD_NOT_FOUND + id);
        }
        cardRepository.deleteById(id);
    }

    @Override
    @Transactional(readOnly = true)
    public boolean isCardOwner(Long cardId, Long userId) {
        return cardRepository.findById(cardId)
                .map(card -> card.getUser().getId().equals(userId))
                .orElse(false);
    }
}
