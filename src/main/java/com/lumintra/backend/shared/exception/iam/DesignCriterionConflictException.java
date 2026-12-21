package com.lumintra.backend.shared.exception.iam;

public class DesignCriterionConflictException extends RuntimeException {

    public DesignCriterionConflictException(String name) {
        super("The criterion \"" + name + "\" already exists.");
    }
}
