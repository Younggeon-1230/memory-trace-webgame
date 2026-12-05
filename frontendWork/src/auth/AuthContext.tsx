import { createContext, useCallback, useContext, useEffect, useMemo, useState, type ReactNode } from 'react'
import { api, type User } from '../api'

type AuthValue = {
  user: User | null
  /** 첫 로그인 상태 확인이 끝났는지 */
  ready: boolean
  /** 로그인하고 이동할 곳을 돌려준다. 처음 로그인이면 튜토리얼이 목적지다 */
  login: (loginId: string, password: string, from?: string) => Promise<string>
  /** 방금 로그인해서 이동할 곳. 세션을 복원한 경우에는 null */
  landing: string | null
  clearLanding: () => void
  completeTutorial: () => Promise<void>
  logout: () => Promise<void>
}

const AuthContext = createContext<AuthValue | null>(null)

export function AuthProvider({ children }: { children: ReactNode }) {
  const [user, setUser] = useState<User | null>(null)
  const [ready, setReady] = useState(false)
  const [landing, setLanding] = useState<string | null>(null)

  useEffect(() => {
    api.me().then(setUser).catch(() => setUser(null)).finally(() => setReady(true))
  }, [])

  // 튜토리얼 여부는 로그인에 성공한 이때 한 번만 판단한다 (docs/tutorial_design.md 4)
  const login = useCallback(async (loginId: string, password: string, from?: string) => {
    const loggedIn = await api.login({ loginId, password })
    const next = loggedIn.tutorialCompleted ? from ?? '/cases' : '/tutorial'
    setLanding(next)
    setUser(loggedIn)
    return next
  }, [])

  const clearLanding = useCallback(() => setLanding(null), [])

  const completeTutorial = useCallback(async () => {
    await api.completeTutorial()
    setUser((u) => (u ? { ...u, tutorialCompleted: true } : u))
  }, [])

  const logout = useCallback(async () => {
    await api.logout().catch(() => undefined)
    setLanding(null)
    setUser(null)
  }, [])

  const value = useMemo(
    () => ({ user, ready, login, logout, landing, clearLanding, completeTutorial }),
    [user, ready, login, logout, landing, clearLanding, completeTutorial],
  )
  return <AuthContext.Provider value={value}>{children}</AuthContext.Provider>
}

// oxlint-disable-next-line react/only-export-components
export function useAuth() {
  const ctx = useContext(AuthContext)
  if (!ctx) throw new Error('AuthProvider 안에서만 사용할 수 있습니다.')
  return ctx
}
