package com.commerce.platform.checkout.api;

import com.commerce.platform.orders.OrderView;

/** guestAccessToken: yalnızca misafirde döner; siparişi sorgulamak için saklanmalı (e-postada da var). */
public record ConfirmResponse(OrderView order, String guestAccessToken) {}
