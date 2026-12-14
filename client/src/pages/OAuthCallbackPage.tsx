import { useEffect, useRef, useState } from 'react'
import { useNavigate, useSearchParams } from 'react-router-dom'
import { Alert, Card, Spin, Typography } from 'antd'
import { exchangeOAuthLogin } from '../api/authApi'
import { getErrorMessage } from '../api/http'
import { startSession } from '../lib/authStorage'
import type { AuthenticationResponse } from '../types/api'

export function OAuthCallbackPage() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const exchange = useRef<Promise<AuthenticationResponse> | null>(null)
  const [exchangeError, setExchangeError] = useState('')
  const callbackError = params.get('error')

  const errorMessage = callbackError === 'error.google_link_required'
    ? 'This email is already registered. Sign in with your password, then link Google from your Profile.'
    : callbackError || exchangeError

  useEffect(() => {
    if (callbackError) return
    let active = true
    // React StrictMode re-runs this effect, but the session can only be exchanged once.
    exchange.current ??= exchangeOAuthLogin()
    void exchange.current.then(({ accessToken, refreshToken }) => {
      if (!active) return
      startSession(accessToken, refreshToken)
      navigate('/urls', { replace: true })
    }).catch((error: unknown) => {
      if (active) setExchangeError(getErrorMessage(error, 'Google sign-in failed. Sign in again.'))
    })
    return () => { active = false }
  }, [callbackError, navigate])

  if (errorMessage) {
    return (
      <div className="auth-shell">
        <Card className="auth-card" title="Google sign-in failed">
          <Alert type="error" showIcon message={errorMessage} />
          <Typography.Link href="/login" style={{ display: 'inline-block', marginTop: 16 }}>
            Back to login
          </Typography.Link>
        </Card>
      </div>
    )
  }

  return (
    <div className="auth-shell">
      <Spin tip="Completing Google sign-in..." size="large" />
    </div>
  )
}
