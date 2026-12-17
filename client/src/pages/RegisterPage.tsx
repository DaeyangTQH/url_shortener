import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { Alert, Button, Form, Input, Space } from 'antd'
import { ArrowRightOutlined } from '@ant-design/icons'
import { isAxiosError } from 'axios'
import { sendRegistrationCode, verifyRegistration } from '../api/authApi'
import { getErrorMessage } from '../api/http'
import { AuthLayout } from '../components/AuthLayout'
import { EmailCodeField, EmailField, NewPasswordField } from '../components/CredentialFields'

type VerificationValues = { code: string; username: string; password: string }

export function RegisterPage() {
  const [verificationEmail, setVerificationEmail] = useState<string | null>(null)
  const [pending, setPending] = useState(false)
  const [error, setError] = useState('')

  async function submit({ email }: { email: string }) {
    if (pending) return
    setPending(true)
    setError('')
    try {
      await sendRegistrationCode(email)
      setVerificationEmail(email)
    } catch (failure) {
      if (isAxiosError(failure) && failure.response?.status === 429) {
        setError('A code was requested recently. Use it below or wait a minute before resending.')
        setVerificationEmail(email)
      } else {
        setError(getErrorMessage(failure, 'Could not send a verification code'))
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
      <Form<{ email: string }> layout="vertical" onFinish={submit} requiredMark={false} clearOnDestroy disabled={pending}>
        <EmailField />
        <Button type="primary" htmlType="submit" className="auth-submit" block loading={pending}>
          Send verification code <ArrowRightOutlined />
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
      await verifyRegistration(email, values.code, values.username, values.password)
      navigate('/login', { replace: true, state: { notice: 'Account created. You can now sign in.' } })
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
      await sendRegistrationCode(email)
      form.resetFields(['code'])
      setNotice('A new code was sent. Check your inbox.')
    } catch (failure) {
      setError(getErrorMessage(failure, 'Could not request a new code'))
    } finally {
      setPending(null)
    }
  }

  return (
    <AuthLayout mode="verify">
      <p>Enter the verification code sent to <strong>{email}</strong> to create your account.</p>
      {error && <Alert type="error" showIcon className="form-feedback" message={error} />}
      {notice && <Alert type="info" showIcon className="form-feedback" message={notice} />}
      <Form<VerificationValues>
        form={form}
        layout="vertical"
        onFinish={verify}
        requiredMark={false}
        clearOnDestroy
        disabled={pending !== null}
      >
        <EmailCodeField />
        <Form.Item
          label="Username"
          name="username"
          rules={[
            { required: true, message: 'Username is required' },
            { min: 3, max: 50, message: 'Username must be 3-50 characters' },
          ]}
        >
          <Input placeholder="haichan" autoComplete="username" />
        </Form.Item>
        <NewPasswordField name="password" label="Password" />
        <Button type="primary" htmlType="submit" className="auth-submit" block loading={pending === 'verify'}>
          Create account <ArrowRightOutlined />
        </Button>
        <Space wrap>
          <Button type="link" onClick={() => void resend()} loading={pending === 'resend'}>Resend code</Button>
          <Button type="link" onClick={onBack}>Change email</Button>
        </Space>
      </Form>
    </AuthLayout>
  )
}
