import { Form, Input } from 'antd'

export function EmailField({ label = 'Email' }: { label?: string }) {
  return (
    <Form.Item
      label={label}
      name="email"
      rules={[
        { required: true, message: 'Email is required' },
        { type: 'email', message: 'Enter a valid email' },
      ]}
    >
      <Input type="email" placeholder="you@example.com" autoComplete="email" />
    </Form.Item>
  )
}

export function EmailCodeField() {
  return (
    <Form.Item
      label="Verification code"
      name="code"
      rules={[
        { required: true, message: 'Verification code is required' },
        { pattern: /^\d{6}$/, message: 'Enter the six-digit code' },
      ]}
    >
      <Input inputMode="numeric" autoComplete="one-time-code" maxLength={6} />
    </Form.Item>
  )
}

export function NewPasswordField({ name = 'newPassword', label = 'New password' }: { name?: string; label?: string }) {
  return (
    <Form.Item
      label={label}
      name={name}
      rules={[
        { required: true, message: 'Password is required' },
        {
          pattern: /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z\d]).{8,}$/u,
          message: 'Use upper, lower, number, and special character (min 8)',
        },
        {
          validator: (_, value: string | undefined) =>
            value && new TextEncoder().encode(value).length > 72
              ? Promise.reject(new Error('Password must be at most 72 bytes'))
              : Promise.resolve(),
        },
      ]}
    >
      <Input.Password autoComplete="new-password" />
    </Form.Item>
  )
}

export function NewPasswordFields() {
  return (
    <>
      <NewPasswordField />
      <Form.Item
        label="Confirm new password"
        name="confirmPassword"
        dependencies={['newPassword']}
        rules={[
          { required: true, message: 'Confirm your new password' },
          ({ getFieldValue }) => ({
            validator: (_, value) =>
              !value || getFieldValue('newPassword') === value
                ? Promise.resolve()
                : Promise.reject(new Error('Passwords do not match')),
          }),
        ]}
      >
        <Input.Password autoComplete="new-password" />
      </Form.Item>
    </>
  )
}
