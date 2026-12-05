import type { ReactNode } from 'react'

/** 오박사의 안내. hint는 방금 한 행동에 대한 짧은 반응이다. */
export default function ProfessorGuide({ lines, hint, children }: { lines: string[]; hint: string; children?: ReactNode }) {
  return (
    <section className="tutorial-guide" aria-live="polite">
      <strong>오박사</strong>
      {lines.map((line) => <p key={line}>{line}</p>)}
      {hint && <p className="tutorial-hint">{hint}</p>}
      {children}
    </section>
  )
}
