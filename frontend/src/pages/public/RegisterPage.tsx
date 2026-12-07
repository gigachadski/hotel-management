import { useRef, useState } from 'react';
import { Link, useLocation, useNavigate } from 'react-router';
import { useForm } from 'react-hook-form';
import { zodResolver } from '@hookform/resolvers/zod';
import { z } from 'zod';
import { authApi } from '../../api/endpoints';
import { errorCode, errorMessage, fieldErrors } from '../../api/client';
import { useAuth } from '../../auth/AuthProvider';
import { AuthShell } from '../../components/AuthShell';
import { Button, ErrorNote, Field, PasswordChecklist } from '../../components/ui';
import { useToast } from '../../components/toast';
import { emailSchema, nameSchema, passwordSchema, phoneSchema } from '../../lib/validation';

const schema = z
  .object({
    firstName: nameSchema("ім'я"),
    lastName: nameSchema('прізвище'),
    email: emailSchema,
    phone: phoneSchema,
    password: passwordSchema,
    confirmPassword: z.string().min(1, 'Повторіть пароль'),
    acceptTerms: z.boolean().refine((v) => v, 'Необхідно погодитися з умовами'),
  })
  .refine((d) => d.password === d.confirmPassword, { path: ['confirmPassword'], message: 'Паролі не збігаються' });

type FormInput = z.input<typeof schema>;
type FormOutput = z.output<typeof schema>;

/** Реєстрація нового гостя (UC-01, ТЗ 4.1.2.1). */
export function RegisterPage() {
  const { acceptAuth } = useAuth();
  const navigate = useNavigate();
  const location = useLocation();
  const toast = useToast();
  const from = (location.state as { from?: string } | null)?.from;
  const [formError, setFormError] = useState<string | null>(null);
  const formRef = useRef<HTMLFormElement>(null);

  const {
    register,
    handleSubmit,
    watch,
    setError,
    formState: { errors, isSubmitting, isValid, submitCount },
  } = useForm<FormInput, unknown, FormOutput>({
    resolver: zodResolver(schema),
    mode: 'onTouched',
    defaultValues: { acceptTerms: false },
    // фокус ставимо самі — на перше помилкове поле в порядку розташування на сторінці
    shouldFocusError: false,
  });

  const password = watch('password') ?? '';

  const focusFirstError = () =>
    requestAnimationFrame(() => formRef.current?.querySelector<HTMLElement>('[aria-invalid="true"]')?.focus());

  const onSubmit = async (values: FormOutput) => {
    setFormError(null);
    try {
      const auth = await authApi.register({
        email: values.email,
        password: values.password,
        firstName: values.firstName,
        lastName: values.lastName,
        phone: values.phone,
        acceptTerms: values.acceptTerms,
      });
      acceptAuth(auth);
      toast.success('Обліковий запис створено. Ласкаво просимо!');
      navigate(from ?? '/account/profile', { replace: true });
    } catch (err) {
      const fields = fieldErrors(err);
      Object.entries(fields).forEach(([name, message]) => setError(name as keyof FormInput, { message }));
      if (errorCode(err) === 'EMAIL_TAKEN') {
        // зайнята адреса — помилка конкретного поля, а не всієї форми
        setError('email', { message: errorMessage(err) });
      } else {
        setFormError(errorMessage(err));
      }
      focusFirstError();
    }
  };

  return (
    <AuthShell title="Реєстрація" subtitle={<>Вже маєте обліковий запис? <Link to="/login" state={location.state}>Увійдіть</Link></>}>
      <form ref={formRef} className="stack" onSubmit={handleSubmit(onSubmit, focusFirstError)} noValidate>
        {formError && <ErrorNote>{formError}</ErrorNote>}
        <div className="form-grid">
          <Field label="Ім'я" error={errors.firstName?.message}>
            {(p) => <input {...p} className="input" autoComplete="given-name" {...register('firstName')} />}
          </Field>
          <Field label="Прізвище" error={errors.lastName?.message}>
            {(p) => <input {...p} className="input" autoComplete="family-name" {...register('lastName')} />}
          </Field>
        </div>
        <Field label="Електронна пошта" error={errors.email?.message}>
          {(p) => <input {...p} className="input" type="email" autoComplete="email" {...register('email')} />}
        </Field>
        <Field label="Номер телефону" error={errors.phone?.message} hint="Наприклад, +380 50 123 45 67">
          {(p) => <input {...p} className="input" type="tel" autoComplete="tel" {...register('phone')} />}
        </Field>
        <Field label="Пароль" error={errors.password?.message}>
          {(p) => <input {...p} className="input" type="password" autoComplete="new-password" {...register('password')} />}
        </Field>
        <PasswordChecklist value={password} />
        <Field label="Повторіть пароль" error={errors.confirmPassword?.message}>
          {(p) => (
            <input {...p} className="input" type="password" autoComplete="new-password" {...register('confirmPassword')} />
          )}
        </Field>
        <div>
          <label className="checkbox">
            <input
              type="checkbox"
              aria-invalid={Boolean(errors.acceptTerms)}
              aria-describedby={errors.acceptTerms ? 'accept-terms-error' : undefined}
              {...register('acceptTerms')}
            />
            <span>Погоджуюся з умовами надання послуг та обробкою персональних даних</span>
          </label>
          {errors.acceptTerms && (
            <p id="accept-terms-error" className="field__error">
              {errors.acceptTerms.message}
            </p>
          )}
        </div>
        <Button type="submit" size="lg" block loading={isSubmitting} disabled={submitCount > 0 && !isValid}>
          Створити обліковий запис
        </Button>
      </form>
    </AuthShell>
  );
}
