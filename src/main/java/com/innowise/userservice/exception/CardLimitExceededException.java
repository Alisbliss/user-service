package com.innowise.userservice.exception;

public class CardLimitExceededException extends BusinessException{
    public CardLimitExceededException(String message) {
        super(message);
    }
}
