// 튜토리얼 전용 가상 사건 《오박사의 사라진 간식》 (docs/tutorial_design.md 6~10장).
// 점수·기록이 없는 학습용이라 브라우저에서 판정한다. 본 사건의 데이터나 서버 판정과는 관계가 없다.

import type { Suspect } from '../api/types'

export const tutorialCase = {
  title: '오박사의 사라진 간식',
  sceneImagePath: '/scenes/tutorial_scene.webp',
}

export const tutorialClue = {
  code: 'T1',
  name: '그을린 포장 끈',
  summary: '간식 상자를 묶고 있던 끈의 끝부분이 작게 그을려 있다.',
  detailText: '주변에는 불을 낼 만한 장비나 다른 발화원은 보이지 않는다.',
  /** 조사 지점. 이미지 크기에 대한 비율 */
  area: { x: 0.5024, y: 0.7333, w: 0.1406, h: 0.1328 },
}

export const tutorialDictionaryText = '직접적인 불꽃 흔적이 남았다면 불꽃 타입이 아닌 포켓몬은 용의자에서 제외할 수 있다.'

/** 본 게임의 용의자 파일을 그대로 쓰기 위해 같은 모양으로 둔다. 값은 PokéAPI 기준(2026-12-07 확인), 도감 설명은 식스테일 moon · 나옹 lets-go-pikachu */
export const tutorialSuspects: Suspect[] = [
  {
    caseSuspectId: 37, pokemonId: 37, nameKo: '식스테일', spritePath: '/sprites/37.png',
    heightM: 0.6, weightKg: 9.9, types: ['fire'], color: 'brown', shape: 'quadruped', traits: [],
    pokedexText: '입에서 도깨비불 같은 불꽃을 내뱉어서 유령으로 착각하는 사람도 있다.',
    suspicionText: '간식 상자 근처를 맴돌았다', status: 'ACTIVE', basisClueId: null,
  },
  {
    caseSuspectId: 52, pokemonId: 52, nameKo: '나옹', spritePath: '/sprites/52.png',
    heightM: 0.4, weightKg: 4.2, types: ['normal'], color: 'yellow', shape: 'quadruped', traits: [],
    pokedexText: '밤에 더 기운이 넘치는 것 같다. 둥글고 빛나는 것을 좋아해서 발견하면 줍지 않고는 못 배긴다.',
    suspicionText: '간식을 아주 좋아한다', status: 'ACTIVE', basisClueId: null,
  },
]

/** 메타몽이 변신했던 모습 */
export const culpritId = 37

export type TutorialStep = 'intro' | 'investigate' | 'notebook' | 'dictionary' | 'file' | 'exclude' | 'accuse' | 'done'

/** 상태 바의 진행 표시에 세는 단계 (시작·완료 화면 제외) */
export const playSteps: TutorialStep[] = ['investigate', 'notebook', 'dictionary', 'file', 'exclude', 'accuse']

export const stepLines: Record<TutorialStep, string[]> = {
  intro: [
    '어서 오너라! 본격적인 수사 전에 아주 간단한 연습부터 해보자꾸나.',
    '메타몽이 어떤 포켓몬의 모습으로 변했었는지, 현장에 남은 흔적을 보고 추리하면 된단다',
  ],
  investigate: ['먼저 현장을 살펴보자꾸나.', '수상한 곳을 눌러 단서를 찾아보렴.'],
  notebook: ['잘했구나! 발견한 단서는 증거 수첩에 기록된단다.', '방금 찾은 단서를 한번 확인해 보렴.'],
  dictionary: ['흔적 사전에는 증거를 어떤 기준으로 판단할 수 있는지가 적혀 있단다.', '흔적 사전을 읽고 다시 증거 수첩으로 돌아오렴.'],
  file: ['용의자 파일에서 각 포켓몬의 타입을 확인해 보렴.', '단서와 맞지 않는 포켓몬이 보일 거란다.'],
  exclude: ['이제 이 증거와 맞지 않는 용의자를 찾아보자꾸나.', '증거를 선택한 뒤, 맞지 않는 포켓몬의 [배제] 버튼을 눌러 보렴.'],
  accuse: ['이제 한 명만 남았구나.', '메타몽이 변신했던 모습이라고 생각하는 포켓몬을 지목해 보렴.'],
  done: ['훌륭하구나! 이제 실제 사건에서도 어떻게 추리해야 하는지 알겠지?'],
}

export const hints = {
  lookAtScene: '반짝이는 테두리가 있는 곳을 눌러 보렴.',
  openClue: '증거 수첩에서 방금 찾은 단서를 눌러 보렴.',
  openDictionary: '이번에는 흔적 사전 탭을 눌러 보렴.',
  backToNotebook: '다 읽었다면 증거 수첩 탭으로 돌아오렴.',
  openOtherFile: '다른 용의자의 파일도 열어 보렴.',
  selectClueFirst: '먼저 증거 수첩에서 증거를 선택해 보렴.',
  wrongExclusion: '음, 다시 한번 흔적 사전을 살펴보자꾸나. 이 단서는 불꽃 타입과 관계가 있단다.',
  rightExclusion: '바로 그거란다! 나옹은 불꽃 타입이 아니니 이 흔적과는 맞지 않는구나.',
  excludeBeforeAccuse: '먼저 이 증거와 맞지 않는 용의자를 배제해 보자꾸나.',
  investigateBeforeAccuse: '아직 이르단다. 먼저 현장을 살펴 증거를 모아 보자꾸나.',
}

export const closingFlow = ['조사', '증거 확인', '용의자 배제', '최종 지목']

export const closingNotes = [
  '실제 사건에서는 여러 단서가 등장하고, 단서를 조합하면 새로운 추론이 떠오르기도 한단다.',
  '틀린 배제는 10점, 틀린 지목은 30점이 감점되고 지목 기회는 두 번뿐이니 신중하게 생각해 보렴.',
  '증거로 모든 오답 용의자를 배제한 뒤 정답을 맞히면 보너스 점수도 받을 수 있단다.',
]
