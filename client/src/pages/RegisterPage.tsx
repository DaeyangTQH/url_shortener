import { useNavigate } from 'react-router-dom'
import { Alert, Button, Form, Input } from 'antd'
import { ArrowRightOutlined } from '@ant-design/icons'
import { useMutation } from '@tanstack/react-query'
import { register } from '../api/authApi'
import { getErrorMessage } from '../api/http'
import { setTokens } from '../lib/authStorage'
import { AuthLayout } from '../components/AuthLayout'

export function RegisterPage() {
  const navigate = useNavigate()
  const [form] = Form.useForm()

  const mutation = useMutation({
    mutationFn: (values: { username: string; email: string; password: string }) =>
      register(values.username, values.email, values.password),
    onSuccess: (auth) => {
      setTokens(auth.accessToken, auth.refreshToken)
      navigate('/urls', { replace: true })
    },
  })

  return (
    <AuthLayout mode="register">

        {mutation.isError && (
          <Alert
            type="error"
            showIcon
            className="form-feedback"
            message={getErrorMessage(mutation.error, 'Registration failed')}
          />
        )}

        <Form
          form={form}
          layout="vertical"
          onFinish={(values) => mutation.mutate(values)}
          requiredMark={false}
        >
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
          <Form.Item
            label="02 / Email"
            name="email"
            rules={[
              { required: true, message: 'Email is required' },
              { type: 'email', message: 'Enter a valid email' },
            ]}
          >
            <Input placeholder="you@example.com" autoComplete="email" />
          </Form.Item>
          <Form.Item
            label="03 / Password"
            name="password"
            rules={[
              { required: true, message: 'Password is required' },
              {
                pattern: /^(?=.*[a-z])(?=.*[A-Z])(?=.*\d)(?=.*[^A-Za-z\d]).{8,}$/,
                message: 'Use upper, lower, number, and special character (min 8)',
              },
            ]}
          >
            <Input.Password placeholder="Create a password" autoComplete="new-password" />
          </Form.Item>
          <Button type="primary" htmlType="submit" className="auth-submit" block loading={mutation.isPending}>
            Create account <ArrowRightOutlined />
          </Button>
        </Form>

    </AuthLayout>
  )
}
