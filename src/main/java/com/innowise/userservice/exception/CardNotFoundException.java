package com.innowise.userservice.exception;

public class CardNotFoundException extends ResourceNotFoundException {
    public CardNotFoundException(String message) { super(message); }
}
