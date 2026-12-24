import { useEffect, useState } from "react";
import { clsx } from "clsx";
import { twMerge } from "tailwind-merge";

export function cn(...inputs) {
  return twMerge(clsx(inputs));
}

// Live clock hook so open/closed salon badges and schedules update automatically.
export function useLiveNow(intervalMs = 60000) {
  const [now, setNow] = useState(() => new Date());

  useEffect(() => {
    const id = setInterval(() => setNow(new Date()), intervalMs);
    return () => clearInterval(id);
  }, [intervalMs]);

  return now;
}

const FAV_KEY = "gullygroom-favorites-v1";
const LEGACY_FAV_KEY = "barberbooking-favorites-v1";
const favListeners = new Set();

function readFavorites() {
  if (typeof window === "undefined") return [];
  try {
    const raw = localStorage.getItem(FAV_KEY) ?? localStorage.getItem(LEGACY_FAV_KEY);
    const parsed = raw ? JSON.parse(raw) : [];
    const list = Array.isArray(parsed)
      ? parsed.filter((x) => Number.isFinite(x) || (typeof x === "string" && x.trim().length > 0))
      : [];
    if (raw && !localStorage.getItem(FAV_KEY)) {
      localStorage.setItem(FAV_KEY, JSON.stringify(list));
      localStorage.removeItem(LEGACY_FAV_KEY);
    }
    return list;
  } catch {
    return [];
  }
}

// Synced saved/favorite salon IDs persisted in browser localStorage.
export function useLocalFavorites(persist) {
  const [favorites, setFavorites] = useState(() => (persist ? readFavorites() : []));

  useEffect(() => {
    if (!persist) return;
    const sync = () => setFavorites(readFavorites());
    favListeners.add(sync);
    const onStorage = (e) => {
      if (e.key === FAV_KEY) sync();
    };
    window.addEventListener("storage", onStorage);
    return () => {
      favListeners.delete(sync);
      window.removeEventListener("storage", onStorage);
    };
  }, [persist]);

  const toggleFavorite = (shopId) => {
    const current = persist ? readFavorites() : favorites;
    const next = current.includes(shopId)
      ? current.filter((id) => id !== shopId)
      : [...current, shopId];
    try {
      if (!persist) return setFavorites(next);
      localStorage.setItem(FAV_KEY, JSON.stringify(next));
    } catch {
      // Ignore storage quota errors in restricted browsers.
    }
    favListeners.forEach((fn) => fn());
  };

  return {
    favorites,
    isFavorite: (shopId) => favorites.includes(shopId),
    toggleFavorite,
  };
}
