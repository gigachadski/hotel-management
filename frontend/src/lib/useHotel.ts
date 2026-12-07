import { useQuery } from '@tanstack/react-query';
import { publicApi } from '../api/endpoints';

/** Загальна інформація про готель (назва, адреса, правила). */
export function useHotel() {
  return useQuery({ queryKey: ['hotel'], queryFn: publicApi.hotel, staleTime: Infinity });
}
