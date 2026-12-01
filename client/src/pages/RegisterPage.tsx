import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { Alert, Button, Form, Input, Space } from 'antd'
import { ArrowRightOutlined } from '@ant-design/icons'
import { isAxiosError } from 'axios'
import { register, resendRegistrationCode, verifyRegistration } from '../api/authApi'
import { getErrorMessage } from '../api/http'
import { AuthLayout } from '../components/AuthLayout'
import { EmailCodeField, EmailField, NewPasswordField } from '../components/CredentialFields'

type RegistrationValues = { username: string; email: string; password: string }
type VerificationValues = { email: string; code: string; password: string }

export function RegisterPage() {
  const [verificationEmail, setVerificationEmail] = useState<string | null>(null)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')

  async function submit({ username, email, password }: RegistrationValues) {
    if (pending) return
    setPending(true)
    setError('')
    try {
      await register(username, email, password)
      setVerificationEmail(email)
    } catch (failure) {
      if (isAxiosError(failure) && failure.response?.status === 503) {
        setError('We could not send a verification code. Use Resend code to try again.')
        setVerificationEmail(email)
      } else {
        setError(getErrorMessage(failure, 'Registration failed'))
      }
    } finally {
      setPending(false)
    }
  }

  if (verificationEmail !== null) {
    return (
      <VerifyRegistrationEmail
        email={verificationEmail}
        initialError={error}
        onBack={() => {
          setError('')
          setVerificationEmail(null)
        }}
      />
    )
  }

  return (
    <AuthLayout mode="register">
      {error && <Alert type="error" showIcon className="form-feedback" message={error} />}
      <Form<RegistrationValues> layout="vertical" onFinish={submit} requiredMark={false} clearOnDestroy disabled={pending}>
        <Form.Item
          label="01 / Username"
          name="username"
          rules={[
            { required: true, message: 'Username is required' },
            { min: 3, max: 50, message: 'Username must be 3-50 characters' },
          ]}
        >
          <Input placeholder="haichan" autoComplete="username" />
        </Form.Item>
        <EmailField label="02 / Email" />
        <NewPasswordField name="password" label="03 / Password" />
        <Button type="primary" htmlType="submit" className="auth-submit" block loading={pending}>
          Create account <ArrowRightOutlined />
        </Button>
        <Button
          type="link"
          onClick={() => {
            setError('')
            setVerificationEmail('')
          }}
        >
          Already registered? Verify email
        </Button>
      </Form>
    </AuthLayout>
  )
}

function VerifyRegistrationEmail({ email, initialError, onBack }: { email: string; initialError: string; onBack: () => void }) {
  const navigate = useNavigate()
  const [form] = Form.useForm<VerificationValues>()
  const [pending, setPending] = useState<'verify' | 'resend' | null>(null)
  const [error, setError] = useState(initialError)
  const [notice, setNotice] = useState('')

  async function verify(values: VerificationValues) {
    if (pending) return
    setPending('verify')
    setError('')
    setNotice('')
    try {
      await verifyRegistration(values.email, values.code, values.password)
      navigate('/login', { replace: true, state: { notice: 'Email verified. You can now sign in.' } })
    } catch (failure) {
      setError(getErrorMessage(failure, 'Email verification failed'))
    } finally {
      setPending(null)
    }
  }

  async function resend() {
    if (pending) return
    setError('')
    setNotice('')
    setPending('resend')
    try {
      const values = await form.validateFields(['email']).catch(() => null)
      if (!values) return
      await resendRegistrationCode(values.email)
      form.resetFields(['code'])
      setNotice('If the address is awaiting verification, check your inbox for a new code.')
    } catch (failure) {
      setError(getErrorMessage(failure, 'Could not request a new code'))
    } finally {
      setPending(null)
    }
  }

  return (
    <AuthLayout mode="verify">
      {error && <Alert type="error" showIcon className="form-feedback" message={error} />}
      {notice && <Alert type="info" showIcon className="form-feedback" message={notice} />}
      <Form<VerificationValues>
        form={form}
        initialValues={{ email }}
        layout="vertical"
        onFinish={verify}
        requiredMark={false}
        clearOnDestroy
        disabled={pending !== null}
      >
        <EmailField />
        <EmailCodeField />
        <Form.Item label="Registration password" name="password" rules={[{ required: true }]}>
          <Input.Password autoComplete="current-password" />
        </Form.Item>
        <Button type="primary" htmlType="submit" className="auth-submit" block loading={pending === 'verify'}>
          Verify email <ArrowRightOutlined />
        </Button>
        <Space wrap>
          <Button type="link" onClick={() => void resend()} loading={pending === 'resend'}>Resend code</Button>
          <Button type="link" onClick={onBack}>Back to registration</Button>
        </Space>
      </Form>
    </AuthLayout>
  )
}
