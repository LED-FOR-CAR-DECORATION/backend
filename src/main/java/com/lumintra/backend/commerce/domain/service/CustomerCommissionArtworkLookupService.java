package com.lumintra.backend.commerce.domain.service;

import com.lumintra.backend.commerce.domain.model.CommissionArtworkSnapshot;

import java.util.List;

/** PERF-07: lets the customer gallery include accepted commission artwork without depending on the commission module. */
public interface CustomerCommissionArtworkLookupService {

    /** Accepted artwork of every COMPLETED commission owned by the customer, newest first. */
    List<CommissionArtworkSnapshot> findAcceptedArtwork(Long customerId);
}
