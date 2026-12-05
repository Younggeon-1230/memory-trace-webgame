import { closingFlow, closingNotes } from '../../tutorial/tutorialData'

/** 연습을 마친 뒤의 정리 화면 */
export default function TutorialSummary({ onFinish }: { onFinish: () => void }) {
  return (
    <section className="tutorial-summary">
      <ol className="tutorial-flow">
        {closingFlow.map((step) => <li key={step}>{step}</li>)}
      </ol>
      {closingNotes.map((note) => <p key={note}>{note}</p>)}
      <button type="button" className="primary-link full" onClick={onFinish}>첫 사건 시작하기</button>
    </section>
  )
}
