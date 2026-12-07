import { useCallback, useState } from 'react'

/** 서버(튜토리얼은 연습 판정) 결과에 따라 한 번 보여 주는 효과 */
export type ActionFx = {
  kind: 'wrong-exclusion' | 'stamp' | 'wrong-accusation'
  suspectId: number
  /** 감점 값(음수). 0이면 숫자를 표시하지 않는다 */
  delta: number
  seq: number
}

export function useActionFx() {
  const [fx, setFx] = useState<ActionFx | null>(null)
  // 효과는 CSS에서 한 번 재생하고 끝나므로 지우지 않는다. seq가 바뀌면 다시 재생한다
  const play = useCallback((kind: ActionFx['kind'], suspectId: number, delta = 0) => {
    setFx((prev) => ({ kind, suspectId, delta, seq: (prev?.seq ?? 0) + 1 }))
  }, [])
  return [fx, play] as const
}

export function cardFxClass(fx: ActionFx | null, suspectId: number) {
  if (fx?.suspectId !== suspectId) return ''
  if (fx.kind === 'wrong-exclusion') return `fx-wrong-${fx.seq % 2}`
  return fx.kind === 'stamp' ? 'fx-stamp' : ''
}

/** CSS의 --fx-duration을 밀리초로 읽는다 */
export function fxDurationMs() {
  const raw = getComputedStyle(document.documentElement).getPropertyValue('--fx-duration').trim()
  const value = parseFloat(raw)
  if (Number.isNaN(value)) return 500
  return raw.endsWith('ms') ? value : value * 1000
}
