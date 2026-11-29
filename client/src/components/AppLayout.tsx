import { Link, NavLink, Outlet, useLocation, useNavigate } from 'react-router-dom'
import { Button } from 'antd'
import { LinkOutlined, LogoutOutlined, UserOutlined } from '@ant-design/icons'
import { useMutation } from '@tanstack/react-query'
import { logout } from '../api/authApi'
import { clearTokens, getRefreshToken } from '../lib/authStorage'

import { Brand } from './Brand'

export function AppLayout() {
  const navigate = useNavigate()
  const location = useLocation()

  const logoutMutation = useMutation({
    mutationFn: async () => {
      const refreshToken = getRefreshToken()
      if (refreshToken) {
        try {
          await logout(refreshToken)
        } catch {
          // Clear local session even if API logout fails
        }
      }
      clearTokens()
    },
    onSettled: () => navigate('/login', { replace: true }),
  })

  const section = location.pathname.startsWith('/profile') ? 'Profile' : 'Links Management'

  return (
    <div className="workspace">
      <aside className="workspace-sidebar">
        <Link to="/urls" className="workspace-brand brand-link"><Brand /></Link>
        <p className="workspace-sidebar-label editorial-label">Workspace</p>
        <nav className="workspace-nav" aria-label="Workspace">
          <NavLink to="/urls"><LinkOutlined /> Links Management</NavLink>
          <NavLink to="/profile"><UserOutlined /> Profile</NavLink>
        </nav>
      </aside>
      <div className="workspace-main">
        <header className="workspace-header">
          <p className="workspace-breadcrumb editorial-label"><span>Workspace</span> / <strong>{section}</strong></p>
          <Button icon={<LogoutOutlined />} loading={logoutMutation.isPending} onClick={() => logoutMutation.mutate()}>
            Sign out
          </Button>
        </header>
        <main className="workspace-content">
          <Outlet />
        </main>
      </div>
    </div>
  )
}
