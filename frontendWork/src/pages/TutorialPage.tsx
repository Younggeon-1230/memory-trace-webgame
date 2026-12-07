import { useEffect, useState } from 'react'
import { useLocation, useNavigate } from 'react-router-dom'
import { useAuth } from '../auth/AuthContext'
import CardFx from '../components/CardFx'
import Modal from '../components/Modal'
import SceneImage from '../components/SceneImage'
import StatusBar from '../components/StatusBar'
import SuspectFile from '../components/SuspectFile'
import ProfessorGuide from '../components/tutorial/ProfessorGuide'
import TutorialSummary from '../components/tutorial/TutorialSummary'
import type { Suspect } from '../api/types'
import {
  culpritId, hints, playSteps, stepLines, tutorialCase, tutorialClue, tutorialDictionaryText, tutorialSuspects,
  type TutorialStep,
} from '../tutorial/tutorialData'
import { cardFxClass, useActionFx } from '../lib/actionFx'

export default function TutorialPage() {
  // 같은 화면에서 [게임 방법]을 다시 누르면 처음부터 시작한다
  return <TutorialRun key={useLocation().key} />
}

/** 연습 사건 한 번. 진행 상태는 이 화면에만 있고, 게임 API를 부르지 않는다. */
function TutorialRun() {
  const { user, completeTutorial, clearLanding } = useAuth()
  const navigate = useNavigate()
  // 들어올 때의 값으로 최초 진행인지 다시 보기인지 정한다
  const [firstRun] = useState(() => !user?.tutorialCompleted)
  const [step, setStep] = useState<TutorialStep>('intro')
  const [tab, setTab] = useState<'notebook' | 'dictionary'>('notebook')
  const [collected, setCollected] = useState(false)
  const [selected, setSelected] = useState(false)
  const [excludedId, setExcludedId] = useState<number | null>(null)
  const [accuseOpen, setAccuseOpen] = useState(false)
  const [hint, setHint] = useState('')
  const [fileId, setFileId] = useState<number | null>(null)
  const [openedIds, setOpenedIds] = useState<number[]>([])
  const [fx, playFx] = useActionFx()

  useEffect(() => clearLanding(), [clearLanding])

  const goTo = (next: TutorialStep, message = '') => {
    setStep(next)
    setHint(message)
  }

  // 저장에 실패해도 화면을 막지 않는다. 기록이 없으면 다음 로그인에 다시 안내한다
  const markCompleted = () => {
    if (firstRun) completeTutorial().catch(() => undefined)
  }

  const leave = () => {
    markCompleted()
    navigate('/cases')
  }

  const investigate = () => {
    if (step === 'intro') return
    if (collected) return setSelected(true)
    setCollected(true)
    setTab('notebook')
    goTo('notebook')
  }

  const clickScene = () => {
    if (step === 'investigate') setHint(hints.lookAtScene)
  }

  const openTab = (next: 'notebook' | 'dictionary') => {
    setTab(next)
    if (step === 'notebook' && next === 'dictionary') return setHint(hints.openClue)
    if (step === 'dictionary' && next === 'dictionary') return setHint(hints.backToNotebook)
    if (step === 'dictionary' && next === 'notebook' && tab === 'dictionary') return goTo('file')
    setHint('')
  }

  const clickClue = () => {
    if (step === 'notebook') {
      setSelected(true)
      return goTo('dictionary', hints.openDictionary)
    }
    if (step === 'dictionary') return setHint(hints.openDictionary)
    setSelected((on) => !on)
    setHint('')
  }

  const openFile = (suspectId: number) => {
    setFileId(suspectId)
    setOpenedIds((ids) => (ids.includes(suspectId) ? ids : [...ids, suspectId]))
  }

  // 파일 단계는 두 용의자의 파일을 모두 읽고 닫으면 끝난다
  const closeFile = () => {
    setFileId(null)
    if (step !== 'file') return
    if (openedIds.length === tutorialSuspects.length) goTo('exclude')
    else setHint(hints.openOtherFile)
  }

  const exclude = (suspect: Suspect) => {
    if (!selected) return setHint(hints.selectClueFirst)
    // 틀려도 감점 없이 다시 해 본다
    if (suspect.types.includes('fire')) {
      // 감점이 없으므로 숫자 없이 효과만
      playFx('wrong-exclusion', suspect.caseSuspectId)
      return setHint(hints.wrongExclusion)
    }
    playFx('stamp', suspect.caseSuspectId)
    setExcludedId(suspect.caseSuspectId)
    setSelected(false)
    goTo('accuse', hints.rightExclusion)
  }

  const accuse = (suspect: Suspect) => {
    setAccuseOpen(false)
    if (step !== 'accuse') return setHint(collected ? hints.excludeBeforeAccuse : hints.investigateBeforeAccuse)
    if (suspect.caseSuspectId !== culpritId) return
    goTo('done')
    markCompleted()
  }

  const suspects: Suspect[] = tutorialSuspects.map((s) => (
    s.caseSuspectId === excludedId ? { ...s, status: 'EXCLUDED_BY_EVIDENCE', basisClueId: 1 } : s
  ))
  const remaining = suspects.filter((s) => s.status === 'ACTIVE')
  const fileSuspect = suspects.find((s) => s.caseSuspectId === fileId)
  const area = tutorialClue.area
  const progress = step === 'intro' ? '시작 전' : step === 'done' ? '완료' : `${playSteps.indexOf(step) + 1}/${playSteps.length}`

  return (
    <main className="page tutorial-page">
      <StatusBar
        title={`《${tutorialCase.title}》`}
        items={[
          { label: '진행', value: progress },
          { label: '조사', value: `${collected ? 1 : 0}/1` },
          { label: '남은 지목', value: '2회' },
        ]}
      >
        {step !== 'done' && (
          <>
            <button type="button" className="outline-button small" onClick={leave}>{firstRun ? '건너뛰기' : '나가기'}</button>
            {step !== 'intro' && <button type="button" className="primary-link accuse-button" onClick={() => setAccuseOpen(true)}>지목하기</button>}
          </>
        )}
      </StatusBar>

      <div className="tutorial-head">
        <p className="eyebrow"><span /> TRAINING CASE</p>
        <p className="muted small">조작을 익히는 연습입니다. 점수와 기록은 남지 않습니다.</p>
      </div>

      <ProfessorGuide lines={stepLines[step]} hint={hint} spaced={step === 'intro'}>
        {step === 'intro' && <button type="button" className="primary-link" onClick={() => goTo('investigate')}>연습 시작</button>}
      </ProfessorGuide>

      {step === 'done' ? (
        <TutorialSummary onFinish={() => navigate('/cases')} />
      ) : (
        <>
          <div className="game-main">
            <section className="scene" aria-label="연습 현장">
              <div className="scene-frame" onClick={clickScene}>
                <SceneImage src={tutorialCase.sceneImagePath} alt={`${tutorialCase.title} 현장`} className="scene-img" />
                <button
                  type="button"
                  className={`hotspot ${collected ? 'is-collected' : ''} ${step === 'investigate' ? 'show-hint tutorial-focus' : ''}`}
                  style={{ left: `${area.x * 100}%`, top: `${area.y * 100}%`, width: `${area.w * 100}%`, height: `${area.h * 100}%` }}
                  onClick={(e) => { e.stopPropagation(); investigate() }}
                  aria-label={collected ? `조사 완료: ${tutorialClue.name}` : '조사하지 않은 곳'}
                >
                  {collected && <span className="hotspot-tag">{tutorialClue.code} ✓</span>}
                </button>
              </div>
            </section>

            <aside className="side-panel">
              <div className="side-panel-inner">
                <div className="tabs" role="tablist">
                  <button type="button" role="tab" aria-selected={tab === 'notebook'} className={step === 'dictionary' && tab === 'dictionary' ? 'tutorial-focus' : ''} onClick={() => openTab('notebook')}>증거 수첩 ({collected ? 1 : 0})</button>
                  <button type="button" role="tab" aria-selected={tab === 'dictionary'} className={step === 'dictionary' && tab === 'notebook' ? 'tutorial-focus' : ''} onClick={() => openTab('dictionary')}>흔적 사전 (1)</button>
                </div>
                {tab === 'notebook' ? (
                  <div className="tab-body">
                    {!collected && <p className="muted">아직 수집한 단서가 없습니다.</p>}
                    {collected && (
                      <button
                        type="button"
                        className={`clue-card ${selected ? 'is-selected' : ''} ${step === 'notebook' || (step === 'exclude' && !selected) ? 'tutorial-focus' : ''}`}
                        onClick={clickClue}
                        aria-pressed={selected}
                      >
                        <span className="clue-head">
                          <span className="case-code">{tutorialClue.code}</span>
                          <strong>{tutorialClue.name}</strong>
                          {selected && <span className="pill is-solved">증거로 선택</span>}
                        </span>
                        <span className="clue-summary">{tutorialClue.summary}</span>
                        {selected && <span className="clue-detail">{tutorialClue.detailText}</span>}
                      </button>
                    )}
                  </div>
                ) : (
                  <div className="tab-body">
                    <ol className="dict-list"><li>{tutorialDictionaryText}</li></ol>
                  </div>
                )}
              </div>
            </aside>
          </div>

          <section className="suspect-row tutorial-suspects" aria-label="용의자">
            {suspects.map((s) => {
              const out = s.status !== 'ACTIVE'
              return (
                <article key={s.caseSuspectId} className={`suspect-card ${out ? 'is-out' : ''} ${cardFxClass(fx, s.caseSuspectId)}`}>
                  <CardFx fx={fx} suspectId={s.caseSuspectId} status={s.status} />
                  <img className="sprite" src={s.spritePath} alt="" width={96} height={96} />
                  <div className="suspect-body">
                    <strong className="suspect-name">{s.nameKo}</strong>
                    {out ? <span className="pill is-out-pill">증거로 배제</span> : <span className="suspect-sus">{s.suspicionText}</span>}
                    {step !== 'intro' && (
                      <div className="suspect-actions">
                        <button
                          type="button"
                          className={`outline-button small ${step === 'file' && !openedIds.includes(s.caseSuspectId) ? 'tutorial-focus' : ''}`}
                          onClick={() => openFile(s.caseSuspectId)}
                        >파일</button>
                        {!out && step === 'exclude' && (
                          <button type="button" className="dark-button small" onClick={() => exclude(s)}>배제</button>
                        )}
                      </div>
                    )}
                  </div>
                </article>
              )
            })}
          </section>
        </>
      )}

      {fileSuspect && <SuspectFile suspect={fileSuspect} basisName={fileSuspect.basisClueId ? tutorialClue.name : undefined} onClose={closeFile} />}

      {accuseOpen && (
        <Modal title="메타몽은 누구로 변신했나?" eyebrow="FINAL ACCUSATION · 연습" onClose={() => setAccuseOpen(false)}>
          <p className="modal-text">용의선상에 남은 용의자 중 한 명을 지목하세요. 연습에서는 감점이 없습니다.</p>
          <div className="accuse-grid">
            {remaining.map((s) => (
              <button key={s.caseSuspectId} type="button" className="accuse-option" onClick={() => accuse(s)}>
                <img src={s.spritePath} alt="" width={72} height={72} />
                <span>{s.nameKo}</span>
              </button>
            ))}
          </div>
        </Modal>
      )}
    </main>
  )
}
