import { Link } from 'react-router';
import { EmptyState } from '../../components/ui';

export function NotFoundPage() {
  return (
    <div className="container page">
      <EmptyState
        title="Сторінку не знайдено"
        action={
          <Link to="/" className="btn btn--primary btn--md">
            На головну
          </Link>
        }
      >
        Можливо, посилання застаріло або містить помилку.
      </EmptyState>
    </div>
  );
}
