package com.commerce.platform.cart.application;

import com.commerce.platform.cart.api.CartResponse;

/** newGuestKey doluysa çerez yazılmalı; clearGuestKey true ise çerez silinmeli. */
public record CartResult(CartResponse cart, String newGuestKey, boolean clearGuestKey) {}
