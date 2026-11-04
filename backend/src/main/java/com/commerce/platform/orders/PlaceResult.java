package com.commerce.platform.orders;

/** guestAccessToken: yalnızca misafir siparişinde, düz hâliyle bir kez döner (veritabanında özeti durur). */
public record PlaceResult(OrderView order, String guestAccessToken) {}
