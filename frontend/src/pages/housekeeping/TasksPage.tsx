import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { BellRing, Check, Play, RefreshCw } from 'lucide-react';
import clsx from 'clsx';
import { housekeepingApi } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import type { HousekeepingTask } from '../../api/types';
import { useAuth } from '../../auth/AuthProvider';
import { Button, EmptyState, ErrorNote, Spinner } from '../../components/ui';
import { useToast } from '../../components/toast';
import { housekeepingLabel, longDate } from '../../lib/format';

type Filter = 'ALL' | 'DIRTY' | 'IN_PROGRESS';

/**
 * Інтерфейс покоївки (рис. 4.6 ТЗ, UC-09, UC-10): список номерів, що потребують прибирання,
 * та зміна статусу на «Чистий» після завершення. Розрахований на роботу однією рукою з телефона.
 */
export function TasksPage() {
  const { user } = useAuth();
  const toast = useToast();
  const queryClient = useQueryClient();
  const [filter, setFilter] = useState<Filter>('ALL');
  const tasks = useQuery({ queryKey: ['hk-tasks'], queryFn: housekeepingApi.tasks, refetchInterval: 30_000 });

  const mutate = useMutation({
    mutationFn: ({ task, act }: { task: HousekeepingTask; act: 'start' | 'complete' }) =>
      act === 'start' ? housekeepingApi.start(task.roomId) : housekeepingApi.complete(task.roomId),
    // фонове автооновлення, що стартувало раніше, не повинно перезаписати свіжу відповідь
    onMutate: () => queryClient.cancelQueries({ queryKey: ['hk-tasks'] }),
    onSuccess: (data, { task, act }) => {
      queryClient.setQueryData(['hk-tasks'], data);
      if (act === 'complete') {
        toast.success(
          data.inspectionRequired ? `Номер ${task.number} передано на перевірку` : `Номер ${task.number} чистий і готовий до заселення`,
        );
      }
    },
    onError: (err) => toast.error(errorMessage(err)),
  });

  const data = tasks.data;
  const pending = data?.tasks.filter((t) => t.status !== 'INSPECTION') ?? [];
  const visible = filter === 'ALL' ? pending : pending.filter((t) => t.status === filter);
  const waiting = data?.tasks.filter((t) => t.status === 'INSPECTION') ?? [];

  return (
    <div className="tasks">
      <div className="tasks__head">
        <div className="tasks__heading">
          <h1 className="tasks__title">Прибирання</h1>
          {data && <p className="tasks__date">{longDate(data.date)}</p>}
        </div>
        <button type="button" className="tasks__refresh" aria-label="Оновити список" onClick={() => tasks.refetch()}>
          <RefreshCw size={20} aria-hidden className={clsx(tasks.isFetching && 'spin')} />
        </button>
      </div>

      {data && (
        <div className="tasks__counts" role="group" aria-label="Показати номери">
          <CountButton label="усі" value={pending.length} active={filter === 'ALL'} onClick={() => setFilter('ALL')} />
          <CountButton label="брудні" value={data.dirty} active={filter === 'DIRTY'} tone="dirty" onClick={() => setFilter('DIRTY')} />
          <CountButton label="у роботі" value={data.inProgress} active={filter === 'IN_PROGRESS'} tone="progress" onClick={() => setFilter('IN_PROGRESS')} />
        </div>
      )}

      {tasks.isPending && <Spinner />}
      {tasks.isError && <ErrorNote>{errorMessage(tasks.error)}</ErrorNote>}
      {data && pending.length === 0 && (
        <EmptyState title="Усі номери прибрано">Нові завдання з'являться після виїзду гостей. Список оновлюється автоматично.</EmptyState>
      )}
      {data && pending.length > 0 && visible.length === 0 && (
        <p className="tasks__none">Номерів з таким статусом немає.</p>
      )}

      <ul className="tasks__list">
        {visible.map((t) => {
          const mine = t.assigneeId === user?.id;
          // поки виконується одна дія, решта кнопок заблокована: відповіді не змагаються між собою
          const busy = mutate.isPending && mutate.variables?.task.roomId === t.roomId;
          const locked = mutate.isPending;
          return (
            <li key={t.roomId} className={clsx('task', `task--${t.status}`, t.arrivalToday && 'task--urgent')}>
              {t.arrivalToday && (
                <p className="task__alert">
                  <BellRing size={15} aria-hidden /> Сьогодні заїзд, прибрати першим
                </p>
              )}
              <div className="task__top">
                <span className="task__number">{t.number}</span>
                <div className="task__info">
                  <p className="task__status">
                    {housekeepingLabel[t.status]}
                    {t.cleaningType && (
                      <span className="task__type">
                        {t.cleaningType === 'DEPARTURE' ? ', після виїзду' : ', гість проживає'}
                      </span>
                    )}
                  </p>
                  <p className="task__meta">
                    {t.floor} поверх, {t.categoryName.toLowerCase()}
                  </p>
                  {t.status === 'IN_PROGRESS' && t.assigneeName && (
                    <p className="task__meta">Прибирає {mine ? 'ви' : t.assigneeName}</p>
                  )}
                </div>
              </div>
              <div className={clsx('task__actions', t.status !== 'DIRTY' && 'task__actions--single')}>
                {t.status === 'DIRTY' && (
                  <Button
                    variant="secondary"
                    size="lg"
                    icon={<Play size={18} />}
                    loading={busy && mutate.variables?.act === 'start'}
                    disabled={locked}
                    aria-label={`Почати прибирання номера ${t.number}`}
                    onClick={() => mutate.mutate({ task: t, act: 'start' })}
                  >
                    Почати
                  </Button>
                )}
                <Button
                  size="lg"
                  icon={<Check size={18} />}
                  loading={busy && mutate.variables?.act === 'complete'}
                  disabled={locked}
                  aria-label={`Номер ${t.number} чистий`}
                  onClick={() => mutate.mutate({ task: t, act: 'complete' })}
                >
                  Чистий
                </Button>
              </div>
            </li>
          );
        })}
      </ul>

      {waiting.length > 0 && (
        <section className="tasks__waiting">
          <h2 className="tasks__subtitle">Очікують перевірки адміністратором</h2>
          <ul className="tasks__chips">
            {waiting.map((t) => (
              <li key={t.roomId}>{t.number}</li>
            ))}
          </ul>
        </section>
      )}
    </div>
  );
}

function CountButton({
  label,
  value,
  active,
  tone,
  onClick,
}: {
  label: string;
  value: number;
  active: boolean;
  tone?: 'dirty' | 'progress';
  onClick: () => void;
}) {
  return (
    <button type="button" className={clsx('count', tone && `count--${tone}`)} aria-pressed={active} onClick={onClick}>
      <span className="count__value">{value}</span>
      <span className="count__label">{label}</span>
    </button>
  );
}
