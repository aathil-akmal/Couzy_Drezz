/**
 * Cart badge count store. Phase 1 only owns the reset path required when a
 * session ends; Phase 3 will update the count from server cart responses.
 */
type Listener = () => void;

let count = 0;
const listeners = new Set<Listener>();

const emit = () => {
  listeners.forEach((listener) => listener());
};

export function getCartBadgeCount(): number {
  return count;
}

export function setCartBadgeCount(next: number): void {
  const safe = Number.isFinite(next) ? Math.max(0, Math.floor(next)) : 0;
  if (safe === count) {
    return;
  }
  count = safe;
  emit();
}

export function resetCartBadge(): void {
  if (count === 0) {
    return;
  }
  count = 0;
  emit();
}

export function subscribeCartBadge(listener: Listener): () => void {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}
