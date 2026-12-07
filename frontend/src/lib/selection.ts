/**
 * Протягування виділення на «Шахматці»: від клітинки start у напрямку target
 * доходимо до останньої клітинки перед першою недоступною (зайнятий або минулий день).
 */
export function reachableEnd(start: number, target: number, isBlocked: (index: number) => boolean): number {
  const step = target >= start ? 1 : -1;
  let end = start;
  for (let i = start + step; step > 0 ? i <= target : i >= target; i += step) {
    if (isBlocked(i)) break;
    end = i;
  }
  return end;
}
