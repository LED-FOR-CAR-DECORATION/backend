package com.lumintra.backend.commission.application;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.lumintra.backend.commission.infrastructure.persistence.entity.CommissionRequestEntity;

/**
 * Resolves the effective free revision allowance for a commission request using additive (SUM) semantics:
 * {@code baseTierMaxRevisions + subscriptionBonusRevisions + lateBonusRevisions}.
 *
 * <p>Uses the immutable tier base {@code maxRevisions} recorded in {@code priceBreakdownJson} when available
 * so subsequent revision checks never double-count the subscription bonus that was already persisted on
 * {@code commission.maxRevisions}, while still honoring any higher bonus granted if the customer purchases
 * or upgrades a subscription after submitting the commission.</p>
 */
final class CommissionRevisionAllowanceResolver {

    private CommissionRevisionAllowanceResolver() {}

    static int resolveAtSubmission(int baseTierMaxRevisions, int subscriptionBonusRevisions) {
        return Math.max(0, baseTierMaxRevisions) + Math.max(0, subscriptionBonusRevisions);
    }

    static int resolveEffectiveMaxRevisions(
            CommissionRequestEntity commission,
            int subscriptionBonusRevisions,
            ObjectMapper objectMapper) {
        int currentMax = Math.max(0, commission.getMaxRevisions());
        int safeBonus = Math.max(0, subscriptionBonusRevisions);
        if (safeBonus == 0) {
            return currentMax;
        }
        Integer snapshotBaseMax =
                extractSnapshotBaseMaxRevisions(commission.getPriceBreakdownJson(), objectMapper);
        int lateBonus = commission.getLateBonusRevisions();
        int baseMax = snapshotBaseMax != null ? Math.max(0, snapshotBaseMax) : currentMax - lateBonus;
        return Math.max(currentMax, baseMax + safeBonus + lateBonus);
    }

    private static Integer extractSnapshotBaseMaxRevisions(
            String priceBreakdownJson, ObjectMapper objectMapper) {
        if (priceBreakdownJson == null || priceBreakdownJson.isBlank() || objectMapper == null) {
            return null;
        }
        try {
            JsonNode root = objectMapper.readTree(priceBreakdownJson);
            JsonNode maxRevisionsNode = root.get("maxRevisions");
            if (maxRevisionsNode != null && maxRevisionsNode.isIntegralNumber()) {
                return maxRevisionsNode.asInt();
            }
        } catch (JsonProcessingException ignored) {
            return null;
        }
        return null;
    }
}
