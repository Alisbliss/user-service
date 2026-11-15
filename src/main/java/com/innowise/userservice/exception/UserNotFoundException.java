package com.innowise.userservice.exception;

public class UserNotFoundException extends ResourceNotFoundException {
    public UserNotFoundException(String message) { super(message); }
}
