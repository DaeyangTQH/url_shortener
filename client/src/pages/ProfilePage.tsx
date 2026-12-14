import { useEffect, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { Alert, App as AntApp, Button, Card, Descriptions, Form, Input, Modal, Space, Spin, Tag, Typography } from 'antd'
import { useQuery, useQueryClient } from '@tanstack/react-query'
import { GOOGLE_AUTHORIZATION_URL } from '../api/authApi'
import {
  changePassword,
  getMyProfile,
  requestGoogleLinkCode,
  requestPasswordSetupCode,
  setupPassword,
  startGoogleLink,
} from '../api/userApi'
import { getErrorMessage } from '../api/http'
import { EmailCodeField, NewPasswordFields } from '../components/CredentialFields'
import { clearTokens } from '../lib/authStorage'

type SecurityAction = 'setup' | 'change' | 'linkGoogle'
type SecurityValues = { code: string; newPassword: string; currentPassword: string; confirmPassword: string }
const securityTitles: Record<SecurityAction, string> = {
  setup: 'Add password',
  change: 'Change password',
  linkGoogle: 'Link Google',
}
const profileKey = ['profile']

export function ProfilePage() {
  const navigate = useNavigate()
  const queryClient = useQueryClient()
  const { message } = AntApp.useApp()
  const [params, setParams] = useSearchParams()
  const [linkResult] = useState(() => params.get('googleLink'))
  const [action, setAction] = useState<SecurityAction | null>(null)
  const returnedFromGoogle = params.has('googleLink')
  const query = useQuery({
    queryKey: profileKey,
    queryFn: getMyProfile,
  })

  useEffect(() => {
    if (!returnedFromGoogle) return
    const nextParams = new URLSearchParams(params)
    nextParams.delete('googleLink')
    setParams(nextParams, { replace: true })
    void queryClient.invalidateQueries({ queryKey: profileKey })
  }, [params, queryClient, returnedFromGoogle, setParams])

  if (query.isLoading) {
    return <Spin />
  }

  if (query.isError || !query.data) {
    return <Alert type="error" showIcon message={getErrorMessage(query.error, 'Failed to load profile')} />
  }

  const profile = query.data

  function finishPasswordChange(updatedAction: SecurityAction) {
    if (updatedAction === 'change') {
      clearTokens()
      void navigate('/login', { replace: true, state: { notice: 'Password changed. Sign in again.' } })
      return
    }

    setAction(null)
    void queryClient.invalidateQueries({ queryKey: profileKey })
    void message.success('Password added.')
  }

  return (
    <Space orientation="vertical" size="large" style={{ width: '100%' }}>
      <Typography.Title level={3}>Profile</Typography.Title>
      <Card>
        <Descriptions bordered column={1}>
          <Descriptions.Item label="Username">{profile.username}</Descriptions.Item>
          <Descriptions.Item label="Email">{profile.email}</Descriptions.Item>
          <Descriptions.Item label="Role">{profile.roleName}</Descriptions.Item>
          <Descriptions.Item label="Status">
            <Tag color={profile.status === 'ACTIVE' ? 'green' : 'orange'}>{profile.status}</Tag>
          </Descriptions.Item>
          <Descriptions.Item label="Email verified">
            {profile.emailVerified ? 'Yes' : 'No'}
          </Descriptions.Item>
        </Descriptions>
      </Card>
      <Card title="Security">
        {(linkResult === 'success' || linkResult === 'failed') && (
          <Alert
            type={linkResult === 'success' ? 'success' : 'error'}
            showIcon
            className="form-feedback"
            message={linkResult === 'success'
              ? 'Google account linked.'
              : 'Could not link Google. Try again using a Google account with the same verified email.'}
          />
        )}
        <Descriptions column={1}>
          <Descriptions.Item label="Password">{profile.hasPassword ? 'Set' : 'Not set'}</Descriptions.Item>
          <Descriptions.Item label="Google account">{profile.googleLinked ? 'Linked' : 'Not linked'}</Descriptions.Item>
        </Descriptions>
        <Space wrap>
          {profile.hasPassword && <Button onClick={() => setAction('change')}>Change password</Button>}
          {!profile.hasPassword && profile.googleLinked && <Button onClick={() => setAction('setup')}>Add password</Button>}
          {profile.hasPassword && !profile.googleLinked && <Button onClick={() => setAction('linkGoogle')}>Link Google</Button>}
        </Space>
      </Card>
      {action && (
        <SecurityDialog key={action} action={action} email={profile.email} onClose={() => setAction(null)} onSaved={finishPasswordChange} />
      )}
    </Space>
  )
}

function SecurityDialog({
  action,
  email,
  onClose,
  onSaved,
}: {
  action: SecurityAction
  email: string
  onClose: () => void
  onSaved: (action: SecurityAction) => void
}) {
  const [form] = Form.useForm<SecurityValues>()
  const [codeSent, setCodeSent] = useState(false)
  const [pending, setPending] = useState<'send' | 'save' | null>(null)
  const [error, setError] = useState('')
  const needsCode = action !== 'change'
  const canSubmit = !needsCode || codeSent

  async function sendCode() {
    if (pending) return
    setPending('send')
    setError('')
    try {
      await (action === 'setup' ? requestPasswordSetupCode() : requestGoogleLinkCode())
      form.resetFields(['code'])
      setCodeSent(true)
    } catch (failure) {
      setError(getErrorMessage(failure, 'Could not send a verification code'))
    } finally {
      setPending(null)
    }
  }

  async function save({ code, currentPassword, newPassword }: SecurityValues) {
    if (pending || !canSubmit) return
    setPending('save')
    setError('')
    try {
      if (action === 'linkGoogle') {
        const googleUrl = new URL(GOOGLE_AUTHORIZATION_URL, window.location.href)
        googleUrl.searchParams.set('intent', 'link')
        await startGoogleLink(code, currentPassword)
        form.resetFields()
        window.location.assign(googleUrl.href)
        return
      }
      if (action === 'setup') {
        await setupPassword(code, newPassword)
      } else {
        await changePassword(currentPassword, newPassword)
      }
      onSaved(action)
    } catch (failure) {
      setError(getErrorMessage(failure, `Could not ${securityTitles[action].toLowerCase()}`))
    } finally {
      setPending(null)
    }
  }

  return (
    <Modal
      open
      title={securityTitles[action]}
      footer={null}
      closable={!pending}
      keyboard={!pending}
      onCancel={() => {
        if (!pending) onClose()
      }}
    >
      {error && <Alert type="error" showIcon className="form-feedback" message={error} />}
      <Form<SecurityValues> form={form} layout="vertical" onFinish={save} clearOnDestroy disabled={pending !== null}>
        {needsCode && (
          <>
            <Typography.Paragraph role="status">
              {codeSent ? `Check your inbox at ${email} for the verification code.` : `Send a verification code to ${email}.`}
            </Typography.Paragraph>
            <Form.Item>
              <Button onClick={() => void sendCode()} loading={pending === 'send'}>
                {codeSent ? 'Resend code' : 'Send code'}
              </Button>
            </Form.Item>
          </>
        )}
        {canSubmit && (
          <>
            {needsCode && <EmailCodeField />}
            {action !== 'setup' && (
              <Form.Item
                label="Current password"
                name="currentPassword"
                rules={[{ required: true, message: 'Enter your current password' }]}
              >
                <Input.Password autoComplete="current-password" />
              </Form.Item>
            )}
            {action !== 'linkGoogle' && <NewPasswordFields />}
            <Space>
              <Button onClick={onClose}>Cancel</Button>
              <Button type="primary" htmlType="submit" loading={pending === 'save'}>
                {action === 'linkGoogle' ? 'Choose Google account' : 'Save password'}
              </Button>
            </Space>
          </>
        )}
      </Form>
    </Modal>
  )
}
