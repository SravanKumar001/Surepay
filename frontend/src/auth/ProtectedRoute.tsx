import type { ReactNode } from 'react'
import { Navigate } from 'react-router'
import { useAuth } from './AuthContext'

export function ProtectedRoute({ children }: { children: ReactNode }) {
  const { state } = useAuth()

  if (state.status === 'loading') {
    return null
  }
  if (state.status === 'anonymous') {
    return <Navigate to="/login" replace />
  }
  return children
}

export function AnonymousRoute({ children }: { children: ReactNode }) {
  const { state } = useAuth()

  if (state.status === 'loading') {
    return null
  }
  if (state.status === 'authenticated') {
    return <Navigate to="/app" replace />
  }
  return children
}
