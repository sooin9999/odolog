import { useEffect, useState } from 'react'
import { useLocation, useNavigate, useSearchParams } from 'react-router'

/** 메일 링크의 토큰. 읽자마자 history.state 로 옮김. 주소창에 남지 않고 새로고침에는 남게. 없으면 '' */
export function useLinkToken() {
  const [params] = useSearchParams()
  const navigate = useNavigate()
  const location = useLocation()
  const [token] = useState(
    () => params.get('token') ?? (location.state as { token?: string } | null)?.token ?? '',
  )

  useEffect(() => {
    if (params.has('token')) {
      navigate(location.pathname, { replace: true, state: { token } })
    }
  }, [params, token, location.pathname, navigate])

  return token
}
