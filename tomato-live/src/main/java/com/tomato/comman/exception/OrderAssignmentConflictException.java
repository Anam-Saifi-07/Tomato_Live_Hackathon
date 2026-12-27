package com.tomato.common.exception;

public class OrderAssignmentConflictException extends RuntimeException {

    public OrderAssignmentConflictException(String message) {
        super(message);
    }
}