import type { SuspectStatus } from '../api/types'
import type { ActionFx } from '../lib/actionFx'

/** 용의자 카드 위에 겹치는 것: 배제 도장과 떠오르는 감점 숫자 */
export default function CardFx({ fx, suspectId, status }: { fx: ActionFx | null; suspectId: number; status: SuspectStatus }) {
  const wrong = fx?.kind === 'wrong-exclusion' && fx.suspectId === suspectId ? fx : null
  return (
    <>
      {status === 'EXCLUDED_BY_EVIDENCE' && <span className="stamp" aria-hidden="true">배제</span>}
      {wrong && wrong.delta < 0 && <span key={wrong.seq} className="fx-delta" aria-hidden="true">{wrong.delta}</span>}
    </>
  )
}
