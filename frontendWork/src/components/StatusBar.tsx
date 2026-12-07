import type { ReactNode } from 'react'

export type StatusItem = { label: string; value: ReactNode; className?: string }

/** 수사 화면과 튜토리얼 맨 위의 한 줄 상태 바. 스크롤해도 화면 위에 남는다. */
export default function StatusBar({ lead, title, extra, items, children }: {
  /** 제목 앞 (뒤로 가기 등) */
  lead?: ReactNode
  /** 좁은 화면에서는 말줄임한다 */
  title: ReactNode
  /** 제목 뒤 (브리핑 버튼 등) */
  extra?: ReactNode
  items: StatusItem[]
  /** 오른쪽 끝 버튼 */
  children?: ReactNode
}) {
  return (
    <header className="status-bar">
      {lead}
      <h1 className="status-title">{title}</h1>
      {extra}
      <dl className="status-items">
        {items.map((item) => (
          <div key={item.label} className={item.className}>
            <dt>{item.label}</dt>
            <dd>{item.value}</dd>
          </div>
        ))}
      </dl>
      {children}
    </header>
  )
}
