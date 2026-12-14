import { Link, useLocation, useNavigate } from 'react-router-dom'
import { Alert, Button, Form, Input } from 'antd'
import { ArrowRightOutlined } from '@ant-design/icons'
import { useMutation } from '@tanstack/react-query'
import { login } from '../api/authApi'
import { getErrorMessage } from '../api/http'
import { startSession } from '../lib/authStorage'

import { AuthLayout } from '../components/AuthLayout'

export function LoginPage() {
  const navigate = useNavigate()
  const { state } = useLocation()
  const [form] = Form.useForm()

  const mutation = useMutation({
    mutationFn: (values: { email: string; password: string }) => login(values.email, values.password),
    onSuccess: (auth) => {
      startSession(auth.accessToken, auth.refreshToken)
      navigate('/urls', { replace: true })
    },
  })

  return (
    <AuthLayout mode="login">
        {state?.notice && !mutation.isError && (
          <Alert type="success" showIcon className="form-feedback" message={state.notice} />
        )}

        {mutation.isError && (
          <Alert
            type="error"
            showIcon
            className="form-feedback"
            message={getErrorMessage(mutation.error, 'Login failed')}
          />
        )}

        <Form
          form={form}
          layout="vertical"
          onFinish={(values) => mutation.mutate(values)}
          requiredMark={false}
        >
          <Form.Item
            label="01 / Email"
            name="email"
            rules={[
              { required: true, message: 'Email is required' },
              { type: 'email', message: 'Enter a valid email' },
            ]}
          >
            <Input placeholder="you@example.com" autoComplete="email" />
          </Form.Item>
          <Form.Item
            label="02 / Password"
            name="password"
            rules={[{ required: true, message: 'Password is required' }]}
          >
            <Input.Password placeholder="Your password" autoComplete="current-password" />
          </Form.Item>
          <Button type="primary" htmlType="submit" className="auth-submit" block loading={mutation.isPending}>
            Sign in <ArrowRightOutlined />
          </Button>
          <Link to="/forgot-password" style={{ display: 'inline-block', marginTop: 12 }}>
            Forgot password?
          </Link>
        </Form>

    </AuthLayout>
  )
}
