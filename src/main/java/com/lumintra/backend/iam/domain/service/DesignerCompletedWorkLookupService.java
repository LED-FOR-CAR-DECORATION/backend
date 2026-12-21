package com.lumintra.backend.iam.domain.service;

/** Implemented by the commission module so IAM can grant skill points for finished work. */
public interface DesignerCompletedWorkLookupService {

    long countCompletedCommissions(Long designerId);
}
