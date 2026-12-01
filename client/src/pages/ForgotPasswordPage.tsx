import { useState } from 'react'
import { useNavigate } from 'react-router-dom'
import { Alert, Button, Form, Space } from 'antd'
import { ArrowRightOutlined } from '@ant-design/icons'
import { requestPasswordReset, resetPassword } from '../api/authApi'
import { getErrorMessage } from '../api/http'
import { AuthLayout } from '../components/AuthLayout'
import { EmailCodeField, EmailField, NewPasswordFields } from '../components/CredentialFields'

type ResetValues = { code: string; newPassword: string; confirmPassword: string }

export function ForgotPasswordPage() {
  const navigate = useNavigate()
  const [email, setEmail] = useState('')
  const [codeRequested, setCodeRequested] = useState(false)
  const [pending, setPending] = useState<'send' | 'reset' | null>(null)
  const [error, setError] = useState('')

  async function sendCode(address: string) {
    if (pending) return
    setPending('send')
    setError('')
    try {
      await requestPasswordReset(address)
      setEmail(address)
      setCodeRequested(true)
    } catch (failure) {
      setError(getErrorMessage(failure, 'Could not request a password reset code'))
    } finally {
      setPending(null)
    }
  }

  async function submitReset({ code, newPassword }: ResetValues) {
    if (pending) return
    setPending('reset')
    setError('')
    try {
      await resetPassword(email, code, newPassword)
      navigate('/login', { replace: true, state: { notice: 'Password reset. Sign in with your new password.' } })
    } catch (failure) {
      setError(getErrorMessage(failure, 'Could not reset your password'))
    } finally {
      setPending(null)
    }
  }

  return (
    <AuthLayout mode="reset">
      {error && <Alert type="error" showIcon className="form-feedback" message={error} />}
      {codeRequested ? (
        <>
          <Alert
            type="info"
            showIcon
            className="form-feedback"
            message={`If ${email} has an account with a password, a reset code will be sent to that address.`}
          />
          <Form<ResetValues>
            layout="vertical"
            onFinish={submitReset}
            requiredMark={false}
            clearOnDestroy
            disabled={pending !== null}
          >
            <EmailCodeField />
            <NewPasswordFields />
            <Button type="primary" htmlType="submit" className="auth-submit" block loading={pending === 'reset'}>
              Reset password <ArrowRightOutlined />
            </Button>
            <Space wrap>
              <Button type="link" onClick={() => void sendCode(email)} loading={pending === 'send'}>Resend code</Button>
              <Button type="link" onClick={() => {
                setError('')
                setCodeRequested(false)
              }}>Use a different email</Button>
            </Space>
          </Form>
        </>
      ) : (
        <Form<{ email: string }>
          initialValues={{ email }}
          layout="vertical"
          onFinish={({ email: address }) => sendCode(address)}
          requiredMark={false}
          disabled={pending !== null}
        >
          <EmailField />
          <Button type="primary" htmlType="submit" className="auth-submit" block loading={pending === 'send'}>
            Send reset code <ArrowRightOutlined />
          </Button>
        </Form>
      )}
    </AuthLayout>
  )
}
