import type { Role } from '../api/types';

/**
 * Чи можна після входу повернути користувача на внутрішню адресу, з якої його перенаправило на вхід.
 * Дозволені лише відносні шляхи цього сайту (захист від відкритого перенаправлення на чужі домени)
 * і лише розділи, доступні ролі.
 */
export function canOpen(role: Role, path: string): boolean {
  if (!path.startsWith('/') || path.startsWith('//') || path.startsWith('/\\')) return false;
  const staffAllowed = ['/account/profile', '/housekeeping'];
  switch (role) {
    case 'ADMIN':
      return path.startsWith('/admin') || staffAllowed.some((p) => path.startsWith(p));
    case 'HOUSEKEEPER':
      return staffAllowed.some((p) => path.startsWith(p));
    default:
      return !path.startsWith('/admin') && !path.startsWith('/housekeeping');
  }
}
