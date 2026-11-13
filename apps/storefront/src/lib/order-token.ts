"use client";

import { useEffect, useSyncExternalStore } from "react";

const storageKey = (number: string) => `order-token:${number}`;
const subscribe = () => () => {};

export function rememberOrderToken(number: string, token: string) {
  try {
    sessionStorage.setItem(storageKey(number), token);
  } catch {
    /* gizli mod vb.: anahtar yalnızca bu sayfa açıkken geçerli kalır */
  }
}

/** Misafir erişim anahtarı: önce adres çubuğundaki #token=..., yoksa bu sekmede saklanan. undefined: henüz okunmadı (sunucu/hidrasyon). */
export function useOrderToken(number: string): string | null | undefined {
  const token = useSyncExternalStore<string | null | undefined>(
    subscribe,
    () => {
      const match = /(?:^#|&)token=([A-Za-z0-9_-]+)/.exec(window.location.hash);
      if (match) rememberOrderToken(number, match[1]);
      try {
        return sessionStorage.getItem(storageKey(number));
      } catch {
        return match ? match[1] : null;
      }
    },
    () => undefined,
  );
  useEffect(() => {
    // Dış sistemi (adres çubuğu/geçmiş) günceller: token görünür kalmasın.
    if (token && window.location.hash)
      window.history.replaceState(
        null,
        "",
        window.location.pathname + window.location.search,
      );
  }, [token]);
  return token;
}
