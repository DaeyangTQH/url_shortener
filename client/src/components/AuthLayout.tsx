import type { ReactNode } from 'react'
import { Link, NavLink } from 'react-router-dom'
import { ArrowRightOutlined, GoogleOutlined } from '@ant-design/icons'
import { Button, Divider } from 'antd'
import { QRCodeSVG } from 'qrcode.react'
import { Brand } from './Brand'
import { GOOGLE_AUTHORIZATION_URL } from '../api/authApi'

const headings = {
  login: ['01 / Sign in', 'Sign in to Doodle QR', 'Sign in to manage your links and QR codes.'],
  register: ['02 / Register', 'Create your account', 'Set up your Doodle QR workspace.'],
  verify: ['02 / Register', 'Verify your email', 'Enter the six-digit code sent to your email to activate your account.'],
  reset: ['01 / Account recovery', 'Reset your password', 'Use an email verification code to choose a new password.'],
}

export function AuthLayout({ mode, children }: { mode: keyof typeof headings; children: ReactNode }) {
  const isLogin = mode === 'login'
  const isSignIn = isLogin || mode === 'reset'
  const [kicker, title, description] = headings[mode]

  return (
    <div className="auth-page">
      <header className="auth-header">
        <div className="auth-strip editorial-label">Link workspace <span>Account access / {isSignIn ? '01' : '02'}</span></div>
        <div className="auth-nav-bar">
          <Link to="/" className="brand-link"><Brand /></Link>
          <nav className="auth-nav" aria-label="Account access">
            <NavLink to="/login">Sign in</NavLink>
            <NavLink to="/register">Register</NavLink>
          </nav>
        </div>
      </header>

      <main className="auth-grid">
        <section className="auth-editorial" aria-label="About Doodle QR">
          <div className="auth-section-bar editorial-label"><span>01 / Link workspace</span><span>Doodle QR</span></div>
          <p className="editorial-label auth-kicker">{isSignIn ? 'Welcome back' : 'Start here'}</p>
          <p className="auth-hero-title">
            {isSignIn ? 'Short links.' : 'Make every'}<br />
            <span className={isSignIn ? 'hero-underlined' : 'hero-inverted'}>
              {isSignIn ? 'Easy sharing.' : 'link count.'}
            </span>
          </p>
          <p className="auth-intro">{isSignIn
            ? 'Create short links, see how often they’re opened, and share them as QR codes.'
            : 'Create an account to manage your short links and share them with scannable QR codes.'}</p>

          <figure className="auth-specimen">
            <figcaption className="editorial-label auth-specimen-label"><span>02 / QR specimen</span><span>Workspace URL</span></figcaption>
            <div className="auth-specimen-body">
              <div className="qr-specimen-frame">
                <QRCodeSVG value={window.location.origin} size={136} level="M" marginSize={4} title="Doodle QR workspace URL" />
              </div>
              <dl className="auth-specimen-index">
                <div><dt>01</dt><dd>Shorten a URL</dd></div>
                <div><dt>02</dt><dd>Share as a link or QR</dd></div>
                <div><dt>03</dt><dd>See how often it’s opened</dd></div>
              </dl>
            </div>
          </figure>
        </section>

        <section className="auth-panel" aria-labelledby="auth-title">
          <div className="auth-panel-heading">
            <p className="editorial-label auth-kicker">{kicker}</p>
            <h1 id="auth-title">{title}</h1>
            <p>{description}</p>
          </div>
          {(isLogin || mode === 'register') && (
            <>
              <Button block className="auth-google" icon={<GoogleOutlined />} href={GOOGLE_AUTHORIZATION_URL}>
                Continue with Google
              </Button>
              <Divider plain className="editorial-label auth-divider">Or use email</Divider>
            </>
          )}
          {children}
          <div className="auth-switch">
            <span>{isLogin ? 'New to Doodle QR?' : 'Already have an account?'}</span>
            <Link to={isLogin ? '/register' : '/login'}>{isLogin ? 'Create an account' : 'Sign in'} <ArrowRightOutlined /></Link>
          </div>
        </section>
      </main>

      <footer className="auth-footer editorial-label"><span>Doodle QR</span><span>Short links / QR codes</span></footer>
    </div>
  )
}
