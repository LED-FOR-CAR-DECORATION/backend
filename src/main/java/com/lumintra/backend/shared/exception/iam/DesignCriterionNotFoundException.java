package com.lumintra.backend.shared.exception.iam;

public class DesignCriterionNotFoundException extends RuntimeException {

    public DesignCriterionNotFoundException(Long criterionId) {
        super("Design criterion not found with id: " + criterionId);
    }
}
