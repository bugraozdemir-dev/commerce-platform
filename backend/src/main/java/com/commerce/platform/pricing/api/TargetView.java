package com.commerce.platform.pricing.api;

import com.commerce.platform.pricing.application.PromotionEngine.TargetType;
import java.util.UUID;

/** Yanıtta hedef: tür, kimlik ve görünen ad (kayıt bulunamazsa name null). */
public record TargetView(TargetType type, UUID id, String name) {}
