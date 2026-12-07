import { useEffect, useState, type FormEvent } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Plus, Trash2 } from 'lucide-react';
import { adminApi } from '../../api/endpoints';
import { errorMessage } from '../../api/client';
import type { Category } from '../../api/types';
import { Button, ConfirmDialog, ErrorNote, Field, Modal, Spinner } from '../../components/ui';
import { useToast } from '../../components/toast';

/** Категорії номерів. */
export function CategoriesPage() {
  const toast = useToast();
  const queryClient = useQueryClient();
  const categories = useQuery({ queryKey: ['admin-categories'], queryFn: adminApi.categories });
  const [editing, setEditing] = useState<Category | 'new' | null>(null);
  const [deleting, setDeleting] = useState<Category | null>(null);

  const remove = useMutation({
    mutationFn: (id: number) => adminApi.deleteCategory(id),
    onSuccess: () => {
      toast.success('Категорію видалено');
      setDeleting(null);
      queryClient.invalidateQueries({ queryKey: ['admin-categories'] });
      queryClient.invalidateQueries({ queryKey: ['categories'] });
    },
    onError: (err) => {
      setDeleting(null);
      toast.error(errorMessage(err));
    },
  });

  return (
    <div className="admin-page">
      <div className="admin-page__head">
        <h1 className="admin-page__title">Категорії номерів</h1>
        <Button variant="accent" icon={<Plus size={16} />} onClick={() => setEditing('new')}>
          Додати категорію
        </Button>
      </div>
      {categories.isPending && <Spinner />}
      {categories.isError && <ErrorNote>{errorMessage(categories.error)}</ErrorNote>}
      {categories.data && (
        <div className="table-wrap">
          <table className="table table--stack">
            <thead>
              <tr>
                <th>Порядок</th>
                <th>Назва</th>
                <th>Опис</th>
                <th aria-label="Дії" />
              </tr>
            </thead>
            <tbody>
              {categories.data.map((c) => (
                <tr key={c.id}>
                  <td data-label="Порядок" className="num">{c.sortOrder}</td>
                  <td data-label="Назва">{c.name}</td>
                  <td data-label="Опис" className="muted">{c.description}</td>
                  <td data-label="" className="right">
                    <div className="row" style={{ justifyContent: 'flex-end', gap: 4 }}>
                      <Button size="sm" variant="ghost" onClick={() => setEditing(c)}>
                        Змінити
                      </Button>
                      <button type="button" className="icon-btn" aria-label={`Видалити ${c.name}`} onClick={() => setDeleting(c)}>
                        <Trash2 size={16} />
                      </button>
                    </div>
                  </td>
                </tr>
              ))}
            </tbody>
          </table>
        </div>
      )}
      <CategoryModal category={editing} onClose={() => setEditing(null)} />
      <ConfirmDialog
        open={deleting != null}
        title={`Видалити категорію «${deleting?.name ?? ''}»?`}
        text="Категорію можна видалити, лише якщо до неї не належить жоден номер."
        confirmLabel="Видалити"
        danger
        loading={remove.isPending}
        onClose={() => setDeleting(null)}
        onConfirm={() => deleting && remove.mutate(deleting.id)}
      />
    </div>
  );
}

function CategoryModal({ category, onClose }: { category: Category | 'new' | null; onClose: () => void }) {
  const toast = useToast();
  const queryClient = useQueryClient();
  const existing = category && category !== 'new' ? category : null;
  const [name, setName] = useState('');
  const [description, setDescription] = useState('');
  const [sortOrder, setSortOrder] = useState('0');
  const [key, setKey] = useState<Category | 'new' | null>(null);

  if (category !== key) {
    setKey(category);
    setName(existing?.name ?? '');
    setDescription(existing?.description ?? '');
    setSortOrder(String(existing?.sortOrder ?? 0));
  }

  const save = useMutation({
    mutationFn: () => {
      const payload = { name: name.trim(), description: description.trim(), sortOrder: Number(sortOrder) || 0 };
      return existing ? adminApi.updateCategory(existing.id, payload) : adminApi.createCategory(payload);
    },
    onSuccess: () => {
      toast.success('Категорію збережено');
      queryClient.invalidateQueries({ queryKey: ['admin-categories'] });
      queryClient.invalidateQueries({ queryKey: ['categories'] });
      onClose();
    },
  });

  const resetSave = save.reset;
  useEffect(() => {
    if (category != null) resetSave();
  }, [category, resetSave]);

  const submit = (e: FormEvent) => {
    e.preventDefault();
    if (name.trim()) save.mutate();
  };

  return (
    <Modal
      open={category != null}
      onClose={onClose}
      title={existing ? 'Редагування категорії' : 'Нова категорія'}
      footer={
        <>
          <Button variant="ghost" onClick={onClose}>
            Скасувати
          </Button>
          <Button loading={save.isPending} disabled={!name.trim()} onClick={() => save.mutate()}>
            Зберегти
          </Button>
        </>
      }
    >
      <form className="stack" onSubmit={submit} noValidate>
        {save.isError && <ErrorNote>{errorMessage(save.error)}</ErrorNote>}
        <Field label="Назва" error={!name.trim() && save.isError ? 'Вкажіть назву' : undefined}>
          {(p) => <input {...p} className="input" maxLength={100} value={name} onChange={(e) => setName(e.target.value)} />}
        </Field>
        <Field label="Опис">
          {(p) => <textarea {...p} className="textarea" maxLength={1000} value={description} onChange={(e) => setDescription(e.target.value)} />}
        </Field>
        <Field label="Порядок відображення">
          {(p) => <input {...p} className="input" type="number" min={0} value={sortOrder} onChange={(e) => setSortOrder(e.target.value)} />}
        </Field>
      </form>
    </Modal>
  );
}
