import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { CheckCheck, RotateCcw } from 'lucide-react';
import { adminApi } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import type { HousekeepingStatus, Room } from '../../api/types';
import { Badge, Button, ErrorNote, Spinner } from '../../components/ui';
import { useToast } from '../../components/toast';
import { cleaningTypeLabel, dateTime, housekeepingLabel, housekeepingTone } from '../../lib/format';

const statuses: HousekeepingStatus[] = ['CLEAN', 'DIRTY', 'IN_PROGRESS', 'INSPECTION', 'OUT_OF_ORDER'];

/**
 * Стан номерного фонду для адміністратора: зміна статусів номерів, перевірка якості прибирання
 * (повернення на повторне прибирання) та журнал змін.
 */
export function HousekeepingBoardPage() {
  const toast = useToast();
  const queryClient = useQueryClient();
  const rooms = useQuery({ queryKey: ['admin-rooms'], queryFn: adminApi.rooms, refetchInterval: 30_000 });
  const log = useQuery({ queryKey: ['hk-log'], queryFn: () => adminApi.housekeepingLog(undefined, 30) });
  const [filter, setFilter] = useState<HousekeepingStatus | 'ALL'>('ALL');

  const refresh = () => {
    queryClient.invalidateQueries({ queryKey: ['admin-rooms'] });
    queryClient.invalidateQueries({ queryKey: ['hk-log'] });
    queryClient.invalidateQueries({ queryKey: ['chessboard'] });
    queryClient.invalidateQueries({ queryKey: ['dashboard'] });
  };

  const setStatus = useMutation({
    mutationFn: ({ room, status }: { room: Room; status: HousekeepingStatus }) => adminApi.setHousekeeping(room.id, status),
    onSuccess: (r) => {
      toast.success(`Номер ${r.number}: ${housekeepingLabel[r.housekeepingStatus!].toLowerCase()}`);
      refresh();
    },
    onError: (err) => toast.error(errorMessage(err)),
  });

  const inspect = useMutation({
    mutationFn: ({ room, approved }: { room: Room; approved: boolean }) => adminApi.inspect(room.id, approved),
    onSuccess: (r, { approved }) => {
      toast.success(approved ? `Номер ${r.number} готовий до заселення` : `Номер ${r.number} повернуто на прибирання`);
      refresh();
    },
    onError: (err) => toast.error(errorMessage(err)),
  });

  const active = rooms.data?.filter((r) => r.active) ?? [];
  const counts = Object.fromEntries(statuses.map((s) => [s, active.filter((r) => r.housekeepingStatus === s).length]));
  const visible = filter === 'ALL' ? active : active.filter((r) => r.housekeepingStatus === filter);

  return (
    <div className="admin-page">
      <div className="admin-page__head">
        <h1 className="admin-page__title">Стан номерів</h1>
      </div>
      <div className="segmented" role="group" aria-label="Фільтр за станом">
        <button type="button" aria-pressed={filter === 'ALL'} onClick={() => setFilter('ALL')}>
          Усі ({active.length})
        </button>
        {statuses.map((s) => (
          <button key={s} type="button" aria-pressed={filter === s} onClick={() => setFilter(s)}>
            {housekeepingLabel[s]} ({counts[s] ?? 0})
          </button>
        ))}
      </div>

      {rooms.isPending && <Spinner />}
      {rooms.isError && <ErrorNote>{errorMessage(rooms.error)}</ErrorNote>}
      <div className="hk-board">
        {visible.map((r) => (
          <article key={r.id} className={`hk-tile hk-tile--${r.housekeepingStatus}`}>
            <div className="hk-tile__head">
              <span className="hk-tile__number">{r.number}</span>
              <div className="hk-tile__badges">
                <Badge tone={housekeepingTone[r.housekeepingStatus!]}>{housekeepingLabel[r.housekeepingStatus!]}</Badge>
                {r.occupied && <Badge tone="pine">Зайнято</Badge>}
              </div>
            </div>
            <p className="muted small">
              {r.categoryName}
              {r.cleaningType && `, ${cleaningTypeLabel[r.cleaningType].toLowerCase()}`}
            </p>
            {r.housekeepingUpdatedAt && <p className="muted small">Оновлено {dateTime(r.housekeepingUpdatedAt)}</p>}
            {r.housekeepingStatus === 'INSPECTION' ? (
              <div className="row hk-tile__actions">
                <Button size="sm" icon={<CheckCheck size={15} />} onClick={() => inspect.mutate({ room: r, approved: true })}>
                  Прийняти
                </Button>
                <Button size="sm" variant="danger" icon={<RotateCcw size={15} />} onClick={() => inspect.mutate({ room: r, approved: false })}>
                  Повторити
                </Button>
              </div>
            ) : (
              <label className="hk-tile__select">
                <span className="sr-only">Змінити стан номера {r.number}</span>
                <select
                  className="select select--sm"
                  value={r.housekeepingStatus ?? 'CLEAN'}
                  onChange={(e) => setStatus.mutate({ room: r, status: e.target.value as HousekeepingStatus })}
                >
                  {statuses.map((s) => (
                    <option key={s} value={s}>
                      {housekeepingLabel[s]}
                    </option>
                  ))}
                </select>
              </label>
            )}
          </article>
        ))}
      </div>

      <section className="admin-card">
        <h2 className="admin-card__title">Журнал змін</h2>
        {log.data && (
          <ol className="timeline">
            {log.data.map((l, i) => {
              const room = rooms.data?.find((r) => r.id === l.roomId);
              return (
                <li key={i} className="timeline__item">
                  <p>
                    Номер {room?.number ?? l.roomId}: {l.fromStatus ? housekeepingLabel[l.fromStatus].toLowerCase() : '—'} →{' '}
                    {housekeepingLabel[l.toStatus].toLowerCase()}
                    {l.note && <span className="muted"> ({l.note})</span>}
                  </p>
                  <p className="muted small">
                    {dateTime(l.createdAt)}, {l.actorName}
                  </p>
                </li>
              );
            })}
          </ol>
        )}
      </section>
    </div>
  );
}
