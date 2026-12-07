import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Mail } from 'lucide-react';
import { adminApi } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import type { SystemStatus } from '../../api/types';
import { Badge, Button, ErrorNote, Spinner } from '../../components/ui';
import { useToast } from '../../components/toast';
import { dateTime } from '../../lib/format';

function mailState(s: SystemStatus): string {
  if (s.mailMode === 'file') return 'листи зберігаються у файли (outbox), гостям не надсилаються';
  if (s.mailMode !== 'smtp') return 'лише запис у журнал';
  const server = s.smtp.server ?? 'SMTP';
  if (s.smtp.connected === null) return `${server}, з'єднання ще не перевірено`;
  return s.smtp.connected ? `${server}, підключено` : `${server}, помилка: ${s.smtp.error}`;
}

function uptime(seconds: number): string {
  const d = Math.floor(seconds / 86400);
  const h = Math.floor((seconds % 86400) / 3600);
  const m = Math.floor((seconds % 3600) / 60);
  return d > 0 ? `${d} д ${h} год` : h > 0 ? `${h} год ${m} хв` : `${m} хв`;
}

/** Моніторинг стану серверного середовища та продуктивності API, централізований журнал помилок. */
export function SystemPage() {
  const status = useQuery({ queryKey: ['system'], queryFn: adminApi.system, refetchInterval: 10_000 });
  const s = status.data;
  const toast = useToast();
  const queryClient = useQueryClient();
  const testEmail = useMutation({
    mutationFn: adminApi.sendTestEmail,
    onSuccess: (res) => toast.success(res.message),
    onError: (err) => toast.error(errorMessage(err)),
    onSettled: () => queryClient.invalidateQueries({ queryKey: ['system'] }),
  });

  return (
    <div className="admin-page">
      <div className="admin-page__head">
        <h1 className="admin-page__title">Стан системи</h1>
        {s && <Badge tone={s.status === 'UP' ? 'green' : 'berry'}>{s.status === 'UP' ? 'Працює штатно' : 'Є проблеми'}</Badge>}
      </div>
      {status.isPending && <Spinner />}
      {status.isError && <ErrorNote>{errorMessage(status.error)}</ErrorNote>}
      {s && (
        <>
          <div className="today">
            <div className="today__metric">
              <span className="today__value">{s.avgResponseMs} мс</span>
              <span className="today__label">середній час відповіді API</span>
            </div>
            <div className="today__metric">
              <span className="today__value">{s.totalRequests}</span>
              <span className="today__label">запитів з моменту запуску</span>
            </div>
            <div className="today__metric">
              <span className={`today__value ${s.serverErrors ? 'text-berry' : ''}`}>{s.serverErrors}</span>
              <span className="today__label">помилок сервера (5xx)</span>
            </div>
            <div className="today__metric">
              <span className="today__value">{s.clientErrors}</span>
              <span className="today__label">відхилених запитів (4xx)</span>
            </div>
            <div className="today__metric">
              <span className="today__value">{uptime(s.uptimeSeconds)}</span>
              <span className="today__label">час роботи</span>
            </div>
          </div>

          <div className="admin-grid-2">
            <section className="admin-card">
              <h2 className="admin-card__title">Серверне середовище</h2>
              <dl className="def-list">
                <div className="def-row"><dt>База даних</dt><dd>{s.databaseUp ? `доступна, ${s.databaseLatencyMs} мс` : 'недоступна'}</dd></div>
                <div className="def-row"><dt>Версія СУБД</dt><dd>{s.databaseVersion}</dd></div>
                <div className="def-row"><dt>Режим БД</dt><dd>{s.embeddedDatabase ? 'вбудований PostgreSQL' : 'зовнішній PostgreSQL'}</dd></div>
                <div className="def-row"><dt>Пам'ять JVM</dt><dd>{s.heapUsedMb} / {s.heapMaxMb} МБ</dd></div>
                <div className="def-row"><dt>Вільно на диску</dt><dd>{(s.diskFreeMb / 1024).toFixed(1)} / {(s.diskTotalMb / 1024).toFixed(1)} ГБ</dd></div>
                <div className="def-row"><dt>Процесори</dt><dd>{s.processors}{s.systemLoad >= 0 ? `, навантаження ${s.systemLoad.toFixed(2)}` : ''}</dd></div>
                <div className="def-row"><dt>ОС</dt><dd>{s.osName}</dd></div>
                <div className="def-row"><dt>Java</dt><dd>{s.javaVersion}</dd></div>
                <div className="def-row">
                  <dt>Пошта</dt>
                  <dd className={s.mailMode === 'smtp' && s.smtp.connected === false ? 'text-berry' : undefined}>{mailState(s)}</dd>
                </div>
              </dl>
              <Button
                variant="secondary"
                size="sm"
                icon={<Mail size={16} aria-hidden />}
                loading={testEmail.isPending}
                onClick={() => testEmail.mutate()}
              >
                Надіслати тестовий лист собі
              </Button>
            </section>
            <section className="admin-card">
              <h2 className="admin-card__title">Найповільніші ендпоінти</h2>
              <div className="table-wrap">
                <table className="table">
                  <thead>
                    <tr>
                      <th>Ендпоінт</th>
                      <th className="right">Запитів</th>
                      <th className="right">Сер., мс</th>
                      <th className="right">Макс., мс</th>
                    </tr>
                  </thead>
                  <tbody>
                    {s.slowestEndpoints.map((e) => (
                      <tr key={e.endpoint}>
                        <td className="mono-code small">{e.endpoint}</td>
                        <td className="right num">{e.count}</td>
                        <td className="right num">{e.avgMs.toFixed(1)}</td>
                        <td className="right num">{e.maxMs}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            </section>
          </div>

          <section className="admin-card">
            <h2 className="admin-card__title">Останні помилки API</h2>
            {s.recentErrors.length === 0 ? (
              <p className="muted">Помилок сервера не зафіксовано. Повні журнали — у файлах logs/hotel.log та logs/hotel-errors.log.</p>
            ) : (
              <div className="table-wrap">
                <table className="table">
                  <thead>
                    <tr>
                      <th>Час</th>
                      <th>Запит</th>
                      <th>Помилка</th>
                      <th>Request ID</th>
                    </tr>
                  </thead>
                  <tbody>
                    {s.recentErrors.map((e, i) => (
                      <tr key={i}>
                        <td className="small">{dateTime(e.timestamp)}</td>
                        <td className="mono-code small">
                          {e.method} {e.path}
                        </td>
                        <td>
                          {e.exception}
                          <div className="muted small">{e.message}</div>
                        </td>
                        <td className="mono-code small">{e.requestId}</td>
                      </tr>
                    ))}
                  </tbody>
                </table>
              </div>
            )}
          </section>
        </>
      )}
    </div>
  );
}
