"use client";

import { useEffect, useSyncExternalStore } from "react";

let captured: string | null = null; // adres çubuğundan silinse de bu sayfa ömrü boyunca okunabilsin
const subscribe = () => () => {};

function read(): string | null {
  const match = /(?:^#|&)token=([A-Za-z0-9_-]+)/.exec(window.location.hash);
  if (match) captured = match[1];
  return captured;
}

/** E-postadaki bağlantının #token=... değeri. undefined: henüz okunmadı (sunucu/hidrasyon); null: yok. */
export function useHashToken(): string | null | undefined {
  const token = useSyncExternalStore<string | null | undefined>(
    subscribe,
    read,
    () => undefined,
  );
  useEffect(() => {
    if (token && window.location.hash)
      window.history.replaceState(
        null,
        "",
        window.location.pathname + window.location.search,
      );
  }, [token]);
  return token;
}
