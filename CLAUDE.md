# 작업 인수인계 노트

이 파일은 여러 PC에서 이 저장소를 이어서 작업하기 위한 기록이다. 세션을 시작하면 자동으로 읽힌다.
공개 저장소이므로 계정, 비밀번호, 개인 정보는 적지 않는다.

## 세션 규칙

- 작업을 시작하기 전에 `git pull`로 최신 상태를 받는다.
- 작업을 마치면 이 파일의 "현재 상태"와 관련 항목을 갱신해 함께 커밋한다.
- 작업을 커밋하면 Claude가 바로 푸시한다(사용자 요청, 2026-11-23). 인증이 막히면 사용자에게 푸시를 부탁한다.
- 사용자에게 하는 설명은 한글로 한다.
- 커밋에는 이번에 고친 줄만 담는다. 이 폴더에서 다른 세션(예: MotionTap의 소리 연동)이 동시에 작업할 수 있으므로, 폴더나 파일을 통째로 `git add` 하지 말고 `git diff`로 남의 변경이 섞이지 않았는지 확인한다. 2026-11-23에 남의 미커밋 코드 한 줄이 섞여 자동 빌드가 깨진 적이 있다. 동시에 작업해야 하면 별도 브랜치나 worktree를 쓴다.
- 이 파일만 바뀐 커밋은 APK를 새로 빌드하지 않는다(아래 "자동 빌드" 참고).

## 이 저장소가 무엇인가

- 안드로이드에서 WoW Forever의 Windows ARM64 클라이언트를 Wine으로 실행하는 런처다.
- 원본은 `jaredgei/wow-forever-android`, 이 저장소는 그 포크인 `ProSleeper/wow-forever-android`다.
- 로컬 저장소에는 원본을 `upstream` 원격으로 등록해 쓴다. 없으면 추가한다:
  `git remote add upstream https://github.com/jaredgei/wow-forever-android.git`

## 원본과 다른 점

포크의 `main`은 원본 `main` 위에 아래 커밋들을 얹은 것이다.

1. **한글 등 비ASCII 입력과 터치용 키보드 버튼**
   - 원본은 키보드에서 온 글자 중 ASCII만 게임에 보내 한글이 버려졌다.
   - 키가 없는 문자는 안 쓰는 키코드(92~127 중 19개)에 유니코드 키심(0x01000000 + 코드포인트)을 걸어 누른다
     (`XServer.injectUnicodeChar`, `Keyboard.nextSpareKeycode`). 이 앱의 Wine(winex11 `keyboard.c`)이 그 키심을
     문자로 바꿔 준다.
   - 키보드가 편집하는 줄을 그대로 두고, 바뀔 때마다 게임에 지우기와 다시 치기로 반영한다(`ImeTextMirror`).
     그래서 조합 중인 글자(ㅎ → 하 → 한)도 바로 보인다.
   - 화면 버튼 하나(`TypingAids.kt`): 누르면 키보드만 뜨고, 떠 있으면 닫는다. 게임에는 아무 키도 보내지 않는다.
     채팅창은 사용자가 직접 연다. 예전에는 짧게 누르면 Enter로 채팅창을 열고 닫을 때 Enter로 닫았는데(길게 누르면
     키보드만), 2026-12-04에 사용자가 "아무 기능 없이 키보드만"이라고 해서 채팅 동작(`openChat`, `chatting`,
     `closeChatBox`)을 지웠다. 되살리려면 `c7a9585`의 `IMEInputReceiver.kt`·`TypingAids.kt`를 보면 된다.
   - 입력 중인 줄을 키보드 위에 보여 주고, 가로 화면에서 바닥에 붙는 키보드가 뜨면 게임 화면을 그 높이만큼
     올린다(`liftedAboveKeyboard`).
2. **가장자리 스와이프 보호**(`EdgeSwipeGuard.kt`)
   - 켜져 있으면 화면 위·아래 가장자리에서 시작한 터치를 게임에 보내지 않는다. 상단바를 내리거나 홈으로 가는
     스와이프가 시스템에 넘어가기 전까지 게임이 그것을 드래그로 읽어 카메라가 돌던 문제를 막는다.
   - 띠의 높이는 기본(Auto)이면 시스템 제스처 영역(`WindowInsets.systemGestures`)이고, 최소 20dp다. 다른 곳에서
     시작한 터치는 그대로 동작한다.
   - 자물쇠 버튼을 길게 누르면 배치 모드(`EdgeGuardPanel`, 모든 버튼 위에 그림)가 된다. 위·아래 띠가 빨갛게
     보이고, 띠를 끌면 좌우로 옮겨지고, 양 끝 동그라미로 너비(최소 화면의 10%), 안쪽 가운데 동그라미로 높이
     (0~150dp, 0이면 그쪽 띠 없음)를 바꾼다. 띠는 항상 자기 가장자리에 붙어 있다(스와이프가 거기서 시작하므로).
     가운데 창의 Auto는 시스템 높이로, Full은 전체 너비로 되돌린다. Done을 누를 때 저장한다.
     키: `edge_guard_{top,bottom}_dp`(-1 = Auto), `_left`/`_right`(화면 너비 비율 0~1). 좌우 세로 띠는 사용자가
     "너무 많다"고 해서 넣지 않았다.
   - 게임 화면 위, 화면 버튼들 아래에 그린다. 그래서 키보드·자물쇠 버튼은 가장자리에서도 눌리지만, 띠 안에 있는
     화면 컨트롤(가상 게임패드)의 가장자리 부분은 눌리지 않는다. 그래서 켜고 끌 수 있게 했다.
   - 자물쇠 버튼(닫힘 = 켜짐, 열림 = 꺼짐)으로 켜고 끈다. 기본은 켜짐이고 상태는 앱을 다시 켜도 유지된다.
     버튼은 화면 컨트롤과 함께 보이고 키보드 버튼처럼 끌어 옮길 수 있다(공용 `FloatingButton`).
   - 원래 이 자리에는 화면 전체를 막는 잠금(`ScreenLock.kt`, `6eba362`)이 있었는데, 사용자가 "전부 막혀
     불편하다"고 해서 2026-11-23에 이것으로 바꿨다. 버튼 위치 저장 키(`lock_button_x/y`)는 그대로 이어 쓴다.
     전체 잠금이 다시 필요하면 `6eba362`의 `ScreenLock.kt`를 참고해 별도 버튼으로 되살리면 된다.
3. **MotionTap 소리 넘기기**(`MotionTapSound.kt`, `com/winlator/alsaserver/GameAudioTap.java`)
   - MotionTap(같은 폰의 낚시 보조 앱)이 찌 첨벙 소리를 폰 볼륨과 상관없이 듣게 한다. 원본 기본(PulseAudio)은
     게임 소리를 AAudio MMAP으로 바로 내보내서 다른 앱이 아예 들을 수 없다(AudioPlaybackCapture에 무음).
   - 런처 버튼 "MotionTap sound: On/Off"(기본 Off). 켜면 WoW 컨테이너의 `audioDriver`가 `alsa`가 된다(다음 실행부터).
     ALSA 경로는 게임 PCM이 `ALSAClient.writeDataToTrack`을 지나 AudioTrack으로 가므로, 거기서 AudioTrack·안드로이드
     볼륨 전의 소리를 복사한다.
   - `127.0.0.1:47621` TCP로 붙은 쪽이 있을 때만 모노 16비트 꾸러미(빅엔디언 int "MTA1", 표본율, 표본 수, short[])를
     보낸다. 오디오 스레드는 막지 않는다(큐 64개, 밀리면 버림). 받는 쪽은 MotionTap 저장소의 `WfaAudio.kt`.
   - PulseAudio 묶음에는 모듈이 4개뿐(simple-protocol 등 없음)이라 PulseAudio 쪽에서 빼낼 수는 없었다.
   - 원본의 `ALSAClient.writeDataToTrack`이 바뀌면 그 한 줄(`GameAudioTap.offer`)에서 충돌할 수 있다.
4. **조작 방식 전환 버튼**(`ControlModeButton.kt`)
   - 화면 컨트롤러와 터치스크린 모드를 버튼 한 번으로 오간다. 원래는 뒤로가기로 사이드바를 열고 두 스위치를
     따로 눌러야 해서 불편하다는 사용자 요청(2026-11-25)으로 만들었다.
   - 사이드바의 `TOUCHSCREEN_MODE` 동작을 그대로 부른다. 터치스크린 모드를 켜면 화면 컨트롤러가 들어가고, 끄면
     다시 나온다. 실물 컨트롤러·키보드가 연결돼 있어 자동으로 안 나오면 `INPUT_CONTROLS`로 띄운다.
   - 아이콘은 누르면 바뀔 모드를 보여 준다(손가락 = 터치로, 게임패드 = 컨트롤러로). 끌어 옮길 수 있다.
   - 이 버튼은 컨트롤러를 넣어 둔 상태에서도 돌아올 수 있게 편집 모드·사이드바가 아니면 항상 보인다. 키보드·자물쇠
     버튼도 이제 화면 컨트롤러뿐 아니라 터치스크린 모드에서도 보인다.
   - 화면 패드를 쓰다 터치스크린 모드로 가도 게임 쪽 1번 패드 자리는 연결된 채 둔다(아무것도 안 누른 상태).
     원래는 터치로 갈 때 연결을 끊고 돌아올 때 다시 연결했는데, 가끔 게임이 다시 연결된 패드를 못 알아봐서
     화면 패드가 전혀 안 먹히고 한 번 더 전환하면 되는 증상이 있었다(2026-12-02 사용자 보고, 로그 확인 없이
     코드로 추정한 원인). `WinHandler.setVirtualGamepadParked`, 화면 패드가 다시 보이면 저절로 풀린다.
5. **자동 빌드와 업데이트 주소**
   - `.github/workflows/sync-build.yml`과 `AppUpdater.kt`의 릴리스 주소(이 포크로 변경).

6. **WoW 터치 배치**(`WowTouchLayout.kt`, 빠른 메뉴 이름 **"PC형 UI 켜기"**(잠깐 "PC UI 켜기"), 2026-12-16 전에는 "배치 바꾸기: 가상 패드 / WoW 터치")
   - 메뉴 이름의 "PC형 UI"는 사용자가 정한 이름일 뿐, 와우 PC 단축바(`InputDeviceInterfaceStyle 0`)와는 관계없다. 켜져
     있으면(WoW 터치 배치 사용 중) 빠른 메뉴 아이콘이 다른 켜기 항목처럼 보라색(`activeToggleIds`, `isWowTouchActive`).
   - 원래 가상 패드 배치는 그대로 두고 두 번째 배치를 만들어 빠른 메뉴 항목 하나로 오간다. "WoW 터치" = 사용자의
     원래 가상 패드 프로필 JSON 통째 복사(십자·ABXY 등 모든 요소의 자리·크기, 실물 컨트롤러 설정, 링 메뉴, 커서 속도)
     + 오른쪽 아래 28칸(`profileJson`). 컨테이너 extra `wowTouchProfileId`(터치), `wowPadProfileId`(돌아갈 원래
     프로필), `wowTouchLayout`(칸 버전)을 저장하고 `profileId`만 바꾼다. 터치 프로필은 따로 있는 프로필이라 사용자가
     편집기에서 버튼을 옮겨도 남는다. 칸 버전(`LAYOUT_VERSION`, 지금 "4")이 다르면 그때의 원래 패드에서 새로 만들고
     옛 것은 지운다(사용자가 터치 프로필에서 옮기거나 지운 것은 이때 사라진다). 터치 배치를 쓰는 중에 게임을 켰는데
     버전이 옛것이면 시작할 때 바로 다시 만든다(`upgradeIfOld`, XServerScreen 프로필 불러오기 직전).
   - 빠른 메뉴 **"UI 초기화"**(`WOW_TOUCH_RESET`, 전 이름 "WoW 터치 배치 초기화" → "PC UI 초기화" → "PC형 UI 초기화"):
     **지금 켜져 있는 배치만** 초기화한다(2026-12-16 사용자 결정). 확인 창 문구도 상태에 따라 다르다.
     - PC형 UI(B, 터치) 켜짐 → `WowTouchLayout.reset`: B = 지금의 가상 패드(A) 복사 + 28칸(지운 LT/RT 등이 돌아옴). A는 그대로.
     - 가상 패드(A) 켜짐 → `WowTouchLayout.resetPad`: A 프로필 파일(같은 id·이름)을 WFA에 든 기본 배치
       `assets/inputcontrols/profiles/controls-0.icp`("Physical Controller Default")로 덮어쓴다. 요소·실물 컨트롤러 설정·
       링 메뉴·커서 속도까지 기본값. 메모리의 프로필도 다시 읽음(컨트롤러·링 메뉴, 요소는 XServerScreen이 `loadElements`).
       B는 그대로. 참고: 편집기는 프로필 0(기본)을 직접 고치지 않고 처음 편집 때 "(게임 이름) - Controls"로 복사해서 쓴다
       (XServerScreen `EDIT_CONTROLS`), 그래서 보통 A는 그 복사본이다. 기본 프로필 0~5는 앱 버전이 바뀔 때 assets로 다시 덮인다.
     - 확인 창에 터치 화면·게임 화면 크기를 보여 준다(칸이 어긋날 때 원인 찾기용).
   - 빠른 메뉴 **"28칸 초기화"**(`WOW_TOUCH_CELLS_RESET`, `WowTouchLayout.resetCells`, 2026-12-18 사용자 요청): PC형 UI(B)
     프로필 파일에서 28칸(`isCell`: 글자 " "인 SQUARE 버튼, 첫 바인딩이 28칸 키)만 빼고 새 28칸(anchor 포함)을 붙여
     다시 쓴다(`withFreshCells`). 사용자가 B에서 맞춰 둔 십자·ABXY 등은 그대로. B가 켜져 있으면 바로 다시 불러온다,
     꺼져 있어도 B 파일은 고친다. B가 아직 없으면 안내만. 계기: 폰 화면에서 대부분 칸은 PadGrid와 0~1px로 맞는데
     두 칸만 7~10px 왼쪽(편집기에서 건드려 anchor가 빠진 칸으로 봄), 사용자는 "UI 초기화"로 패드 버튼까지 되돌리기 싫어함.
   - **LAYOUT_VERSION 5** (2026-12-18 사용자 요청 "맨 아래 4개를 오른쪽으로, 오른손으로 편하게"): 모든 줄을 오른쪽 끝 기준
     (`x = 1 - MARGIN - half - (그 줄 칸 수 - 1 - col) * PITCH`) → 맨 아래 줄(1~4) 가운데 x 0.772/0.832/0.892/0.952(전 0.532~0.712).
     PadGrid도 같은 배치로(PadGrid 세션에 지시함). 5부터 옛 버전 B는 **28칸만** 다시 만든다(`upgradeIfOld`가 게임 시작 때
     `resetCells`, `switch`도 옛 B면 `rewriteCells`) — 예전처럼 A에서 B를 통째로 다시 만들지 않으므로 사용자가 B에서 맞춘 버튼이 남는다.
   - **방사형 메뉴 끌기 패드**(`RadialStickPad`, InputControlsView에 연결, 2026-12-18 사용자 요청): 게임 패드 ≡(START) 메뉴 =
     `Blizzard_Gamepad/UI/Radials/GamepadRadial.lua`(wow-ui-source forever). 게임은 **오른쪽 스틱만** 본다(0.5 넘으면 그 방향 칸 강조,
     0.2 아래로 돌아오면 그 칸 실행·메뉴 닫힘, 감정 표현 같은 쪽 칸은 열린 채), B는 첫 쪽에서 닫기, START는 열고 닫기.
     WFA는 메뉴가 보이는지 모르므로: START 누름 → 28칸 영역(칸 요소 경계 합) 위에 투명 패드 표시(이미 있으면 그대로 — 숨기지 않음),
     끌면 오른쪽 스틱(시작점 기준, 화면 너비 0.07 = 끝까지), 0.5 넘게 끌고 떼면 스틱 0 + 패드 숨김, 덜 끌고 떼면 스틱 0·패드 유지,
     끌지 않고 톡 → 패드 숨김 + 그 자리 버튼을 짧게(60ms) 누름(패드가 잘못 남아 있어도 칸이 동작하도록), B 누름 → 숨김.
     메뉴가 읽는 버튼(START·B·LB/RB·십자, `RadialStickPad.isRadialMenuButton`) 위 터치만 가져가지 않고, 나머지(칸·오른쪽 스틱·R3 등)는
     패드가 덮는다 — v2.4.9.111은 칸 아닌 버튼을 모두 비켜 줘서, 28칸 가운데 있는 오른쪽 스틱·R3가 끌기를 가져가 폰에서 "끌어도 메뉴가
     안 움직임"(2026-12-18 사용자). 패드 테두리는 옅은 흰색, 끌 때 원·점 표시. 칸이 없으면(A 배치) 안 뜸.
     한계: 쪽 칸(감정 표현)을 고르면 메뉴는 남고 패드는 사라짐 → START 두 번(닫고 다시 열기).
   - 칸은 별도 와우 애드온 **PadGrid**(사용자 개인 프로젝트)에 맞춘다. PadGrid는 와우 패드 화면(콘솔 UI)을 그대로 두고
     스킬 막대 4개(기본·LT·RT·LT+RT)를 오른쪽 아래 평평한 4줄로 다시 그리고 칸마다 키 하나를 원래 버튼에 연결한다.
     WFA 칸 28개(아래→위): 기본(십자 4칸) 1~4, LT 5~0,-,=, RT F1~F8, LT+RT [ ] ; ' , . / \ . 열은 ← ↑ → ↓ X Y B A.
     수정키는 쓰지 않는다(와우 자기 시전 수정키가 Alt). 크기·간격은 PadGrid Core.lua와 같은 실제 화면 비율(칸 너비 0.056,
     가로 간격 0.06, 세로 간격 0.07×가로/세로, 여백 0.02)이라 손으로 맞출 필요가 없다. PadGrid 좌표가 바뀌면 이 값과
     `LAYOUT_VERSION`을 같이 바꾼다. 칸 글자는 공백(" ")이라 아래 애드온 아이콘이 보인다(빈 글자면 키 이름을 그림).
   - **칸 고정(anchor, 버전 4)**: 칸 요소 JSON에 `anchorX/anchorY`(게임 화면 비율의 가운데)·`anchorWidth`(게임 화면
     너비 비율 0.056)를 넣는다. `ControlsProfile.loadElements`가 이것을 보면 `ControlElement.applyAnchor`로 불러올 때마다
     지금 화면 기준으로 자리·크기를 다시 계산한다(`InputControlsView.getGameFrame()` = 게임 렌더러 뷰의 위치 + X 화면을
     비율 유지로 맞춘 그림 영역, 그림 가운데가 이 뷰 밖이면(세로 모드) 뷰 전체). 편집기에서 저장해도 anchor는 남고,
     손으로 한 칸 이상 끌면 `clearAnchor`(그 뒤로는 옮긴 자리), 요소 편집기에서 크기를 바꾸면 `anchorWidth`만 빠진다.
     anchor의 세로 비율은 X 화면 가로/세로(= PadGrid UIParent)로 계산한다. x/y/scale도 예전처럼 같이 넣는다(편집기 격자
     보정 `Grid`: 저장 좌표는 크기를 `너비/100` 격자로 내림한 `getMaxWidth/getMaxHeight` 기준, 폴드7 높이 1968 → 1953).
   - 왜 anchor인가(2026-12-16 폰 스크린샷 두 장): 버전 2는 칸이 약 14px 위, 버전 3(격자 보정)도 약 14px 위·11~17px 왼쪽.
     버전 3 값은 "요소를 불러올 때 뷰가 약 2163×1932였다"는 계산과 몇 px 안으로 맞았다. 편집기를 열고 닫는 등으로
     뷰 크기가 바뀐 뒤 다시 불러오지 않은 것으로 본다(폰 로그로 확인 못 함). 그래서 `InputControlsView.onSizeChanged`도
     고쳤다: `snappingSize`를 먼저 새 크기로 맞추고, 높이만 바뀌어도(편집 모드 밖) 요소를 다시 불러온다.
   - 슈터 모드(반쪽 드래그 이동·시야)는 컨테이너 설정이라 두 배치에서 같다. 칸은 시야 쪽(x > 0.5)에 있고, 칸에서
     끌면 시야로 넘어간다(`buttonLookThroughEnabled`). 버전 2에 있던 작은 A/B/X/Y·LB/RB·링 버튼은 사용자 요청으로
     뺐다(2026-12-16, "기존 슈터 모드에 단축키만 오른쪽 하단에"). 가상 패드 판정(모든 바인딩이 패드인 요소가 있어야
     슈터 모드 스틱이 게임에 감)은 원래 패드 프로필의 버튼이 맡는다.
   - PC 단축바(`InputDeviceInterfaceStyle 0`)는 쓰지 않는다: 폰 FPS가 크게 떨어졌다(2026-12-15).
   - 시험: `WowTouchLayoutTest`(PadGrid 좌표표, 격자 내림, 크기, 키·수정키 없음, 안 겹침, 원래 패드 그대로 + 28칸,
     anchor는 게임 화면 비율), `WowTouchAnchorTest`(Robolectric으로 진짜 `ControlsProfile`/`InputControlsView`에 불러와
     만들 때 뷰 크기가 달라도 칸이 표 자리 1.5px 안, 패드 버튼은 그대로, 저장·크기 변경·손으로 옮김 때 anchor).

7. **버프 알람 + 자리비움 재접속**(`BuffAutoQuit.kt`, `com/winlator/alsaserver/BuffSignalDetector.java`, 2026-12-17,
   처음 이름 "버프 자동 종료")
   - 사용자 애드온 **BuffQuit**(별도 저장소 `auto-web/buffquit`)이 지켜보는 두 월드버프(스톰윈드의 힘 460939, 용사냥꾼
     재집결의 외침 22888)가 모두 생기면 신호음 BQ1을 2초마다 낸다. 애드온은 Quit/Logout이 보호 함수라 게임을 끌 수
     없어서, WFA가 게임 소리에서 그 신호음을 듣는다. 지금은 **알람만 울린다**(아래). 화면이 꺼져 있어도 동작해야 한다.
   - 규격은 BuffQuit의 `docs/SIGNAL.md`, 정본은 `tools/bqsignal.py`의 `Detector`. `BuffSignalDetector`는 그것을 숫자까지
     그대로 옮긴 것이다(10ms 블록 Goertzel 1850/2750Hz, 비율 0.35·RMS 0.003, 6~18블록 토막 번갈아 5개 = 신호 1번,
     8초 안에 2번 = 종료). 규격이 바뀌면 두 쪽을 같이 고친다.
   - 소리는 ALSA 경로(`GameAudioTap.offer`)에서만 지나가므로 **"MotionTap sound: On"이어야 한다**. MotionTap 클라이언트가
     없어도 `GameAudioTap.setBuffListener`가 있으면 모노로 섞어 별도 스레드(큐 64개, 밀리면 버림)의 감지기에 넣는다.
     리스너는 한 번만 불린다.
   - 런처 링크 줄 "Buff alarm: On / Off"(전 이름 "Buff auto-quit", 기본 On, 설정 키는 그대로 `buff_auto_quit`,
     MotionTap sound가 꺼져 있으면 "(needs MotionTap sound)"). 이 스위치가 알람과 자리비움 재접속을 같이 켜고 끈다.
     게임이 ALSA로 시작할 때 `BuffAutoQuit.arm`(XServerScreen의 `GameAudioTap.start` 옆), `exit()`에서 `disarm`.
   - 감지되면 **알람 5번(15초 간격) 뒤 게임 종료**(2026-12-17 사용자 결정). 지나온 길(모두 12-17): 바로 앱 끄기(aaeca05)
     → Enter·`/camp`·Enter로 캐릭터 선택 화면(0f12284, 폰 확인; 그런데 신호음이 계속 울리는데 안 나가는 일이 생김, 원인
     모름) → 끌 때까지 울리는 알람만(e3f3c69) → 지금. 0·15·30·45·60초에 `RING_MS`(5초)씩 울리고(첫 알람부터 마지막
     알람 시작까지 정확히 1분), 마지막이 끝나는 `CLOSE_AFTER_MS`(65초)에 "게임 종료" 알림 후 `disarm` →
     `AndroidEvent.ForceCloseApp`(XServerScreen 평소 종료, 런처 자동 재실행 안 함). 그 사이 알람을 끄면 **종료도 취소**
     (사용자가 와서 직접 처리한다고 봄), `RELISTEN_MS`(10분) 뒤 다시 듣는다.
     울림: 폰 기본 알람 소리(`RingtoneManager.TYPE_ALARM`, 없으면 벨소리·알림음)를 `MediaPlayer`로 `USAGE_ALARM` 재생 +
     진동. 알림: 채널 `buff_alarm`(중요도 높음, 채널 자체 소리는 끔, 진행 중, 한영 병기, 제목 "버프 알람: 1분 뒤 게임 종료").
     끄는 법: 알림의 "알람 끄기(종료 취소) / Stop" 버튼(`BuffAlarmReceiver`, 매니페스트 등록), 알림을 밀어 지움
     (deleteIntent), 알림을 눌러 앱 열기(`MainActivity`가 extra `ACTION_STOP_ALARM`을 보고 `stopAlarm`). 옛 채널
     `buff_auto_quit`은 지운다. 알림 권한이 없으면 알람·종료는 되지만 끌 수 없다.
   - **자리비움 재접속**(2026-12-17 사용자 요청): 버프를 기다리다 게임이 자리비움으로 캐릭터 선택 화면으로 내보내면
     다시 들어간다. BuffQuit이 로그아웃 때 저장 파일에 이유를 적는다: `BuffQuitDB.logout = { reason = "afk"|"buff"|"manual",
     time = epoch초 }`(이 이름·값은 BuffQuit과 맞춘 약속, 바꾸면 두 쪽 같이). 켜져 있는 동안 `POLL_MS`(3초)마다
     `_forever_/WTF/Account/*/SavedVariables/BuffQuit.lua`의 수정 시각을 보고, 바뀌면 읽어서(`parseLogout`) "afk"이고
     폰 시계와 `RECORD_MAX_AGE_S`(120초) 안이며 같은 기록이 아니면(`shouldRelog`) `RELOG_DELAY_MS`(15초) 뒤 Enter 한 번
     (캐릭터 선택 화면의 기본 동작 = 고른 캐릭터로 접속). "buff"/"manual"이면 안 함. 키는 XServerScreen이
     `arm(context) { key, down -> key.inject(xServer, down) }`로 넘긴 것(`Binding.inject` = 28칸과 같은 경로).
     arm 때 있던 파일 상태는 기준으로만 기억(예전 기록에 반응 안 함). 게임 폴더는 `prepareLaunch`가 `BuffAutoQuit.gameRoot`에 넣는다.
     Enter가 너무 일러 접속이 안 되면 다시 누르지 않는다(세상 안에서 Enter는 채팅창을 열기 때문).
     BuffQuit 0.7.0이 이 기록을 적는다: 신호음 중이거나 마지막 신호음 60초 안 → "buff", `/bq off` → "manual",
     자리비움이 10분 넘게 이어진 채 나감 → "afk", 그 밖 → "manual". 같은 블록에 디버그용 `detail` 문자열도 있다.
   - 알림은 Android 13+에서 `POST_NOTIFICATIONS` 권한이 필요해서, 런처가 기능이 켜져 있고 MotionTap sound가 켜져
     있으면 한 번 묻고, 버튼으로 켤 때도 묻는다.
   - 화면 꺼짐: WoW 컨테이너는 `suspendPolicy NEVER`라 화면이 꺼져도 게임을 멈추지 않고, `GameSessionService`가
     포그라운드 서비스다. 다만 포그라운드 서비스만으로는 CPU가 잠들 수 있어(소리가 나는 동안은 AudioFlinger가 깨워
     두지만 장담 못 함), 켜져 있는 동안 부분 wake lock(`WAKE_LOCK`, 최대 12시간)을 잡는다. 포그라운드 서비스가 있는
     앱은 Doze에서도 wake lock이 유지된다. 삼성 기기에서는 앱 배터리 설정을 "제한 없음"으로 두는 것이 안전하다
     (절전 앱·깊은 절전에 들어가면 포그라운드 서비스도 막힐 수 있음).
   - 시험: `BuffSignalDetectorTest`(실제 `signal.wav` 복사본 `src/test/resources/buffquit/signal.wav`: 2번이면 파이썬과
     같은 3.61초에 종료, 1번은 안 끔, 5% 볼륨·48k/22.05k·잡음·음악 섞임 감지, 잡음·미끄러지는 음·A음만·무작위 음·무음
     30초는 반응 없음, `GameAudioTap.offer`로 MotionTap 없이 리스너가 한 번만 불림), `BuffAutoQuitTest`(Robolectric,
     진짜 신호음 → 감지기 → 알람: 15초 간격 5번(1분) 뒤 65초에 게임 종료·키는 안 보냄, 그 사이 끄면 종료 취소, 끈 뒤
     10분 지나 다시 들음, 게임 종료·끄기 버튼으로 멈춤, 꺼져 있으면 안 켜짐; 재접속: 기록 읽기, "afk"만·새 기록만·한 번만, 15초 뒤 Enter, "buff"/"manual" 무시).

원본이 2.3.4에서 지역별 클라이언트 빌드 문제를 직접 고쳤으므로, 그 부분은 원본 코드를 그대로 쓴다.

원본도 2.4.6-rc2(#43)에서 키 없는 문자(키릴 문자 등)를 보내기 시작했다. 방식은 같지만 키코드 93 하나만 쓰고
조합 중 글자 표시가 없다. 합칠 때 포크 쪽을 남기고 원본의 `XServer.injectTextCharacter`, `TEXT_KEYCODE`,
`Keyboard.unicodeKeysym`은 뺐다(93은 포크의 예비 키코드에 들어 있어 둘을 같이 두면 겹친다). 원본의 Shift 단축키용
`Keyboard.hasKeysyms`는 그대로 쓴다. 원본이 이 부분을 다시 고치면 같은 자리에서 또 충돌할 수 있다.

## 자동 빌드

- `sync-build.yml`이 하루 두 번(UTC 08:17·15:17 = 한국 17:17·00:17), 그리고 `main`에 푸시될 때마다 돈다.
  - 원래 2시간마다였는데, 2026-12-04에 GitHub이 "포크의 낭비되는 실행을 줄이려고" 이 포크의 워크플로를 꺼 버렸다
    (Actions 탭에 안내가 뜨고, 그동안의 푸시는 빌드되지 않음). 사용자가 다시 켰고, 다시 꺼지지 않게 하루 두 번으로
    줄였다. 시각은 원작자(미 동부, 커밋이 밤 9시~새벽 2시와 아침 7~9시에 몰림)의 작업이 끝난 뒤로 맞췄다.
  - 또 꺼지면: Actions 탭에서 다시 켜고, "Sync with upstream and build" → "Run workflow"로 한 번 직접 돌린다.
- 원본 `main`을 빌드용으로만 합친다. 합친 결과는 푸시하지 않는다. Actions의 기본 토큰은 워크플로 파일이 바뀐
  커밋을 올릴 수 없는데, 원본이 가끔 그 파일을 고치기 때문이다.
- 마지막 릴리스의 설명에 적힌 두 커밋(포크, 원본)과 지금이 같으면 건너뛴다. 포크 쪽은 "이 파일(`CLAUDE.md`)
  외의 것을 마지막으로 바꾼 커밋"으로 따지므로 이 파일만 고친 커밋은 빌드를 일으키지 않는다.
- 버전은 `원본버전.실행번호`(예: `2.4.3.2`), 버전 코드는 `원본코드 × 1000 + 실행번호`다. 원본 버전의 `-rc1` 같은
  시험판 표시는 뺀다(`2.4.7-rc1` → `2.4.7.45`). 앱의 업데이트 확인(`AppUpdater.isNewer`)이 `-` 뒤를 버려서,
  빼지 않으면 `2.4.7-rc1.44`와 `2.4.7-rc1.45`가 같은 버전으로 보여 새 빌드가 안내되지 않았다(2026-11-27에 고침).
- 워크플로의 액션은 `actions/checkout@v7`, `actions/setup-java@v6`, `gradle/actions/setup-gradle@v6`이다(모두
  Node 24). setup-gradle은 기본값인 상용 캐시 서비스 대신 `cache-provider: basic`을 쓴다.
- 서명은 저장소 시크릿 `SIGNING_KEYSTORE_BASE64`의 키로 한다. 폰에 깔린 앱과 같은 키여야 덮어 설치된다.
  인증서 SHA-256은 워크플로의 `SIGNING_CERT_SHA256`에 있고, 다르면 릴리스하지 않는다.
- 결과는 포크의 Releases에 `WoW-Forever.apk`로 올라가고, 앱이 그곳에서 업데이트를 확인한다.
- 릴리스 노트에는 원본의 최근 커밋 8개와 이 포크의 최근 커밋 8개(원본에 없는 것, `CLAUDE.md`만 고친 것은
  제외)를 같은 형식으로 나눠 적는다(사용자 요청, 2026-11-23).
- 릴리스 노트는 한글과 영어를 함께 적는다(사용자 요청). 원본 커밋 제목은 MyMemory 무료 번역 API로 한글을
  붙이고, 번역이 안 되면 그 줄만 영어로 둔다. 노트의 마지막 줄(`Built from this fork at ...`)은 위의 "이미
  릴리스됐는지" 확인에 쓰이므로 형식을 바꾸지 않는다.
- GitHub Models 추론 API는 쓸 수 없다: 2026-11 기준 인증 없이도 200 "OK"만 돌려준다(폐지된 것으로 보인다).
- 실행 상태는 로그인 없이 볼 수 있다:
  `https://api.github.com/repos/ProSleeper/wow-forever-android/actions/runs`,
  `https://api.github.com/repos/ProSleeper/wow-forever-android/releases/latest`

### 원본과 충돌이 났을 때

워크플로의 "Merge the original's latest changes" 단계가 실패한다. 로컬에서 푼다.

1. `git fetch upstream`
2. `git merge upstream/main` 으로 합치고 충돌을 푼다.
3. 커밋한 뒤 사용자가 푸시한다. 다음 실행부터 다시 돈다.

## 로컬 빌드

평소에는 GitHub가 빌드하므로 로컬 빌드는 급하게 확인할 때만 쓴다.

- JDK 17 이상이 필요하다. Android Studio에 든 JBR을 `JAVA_HOME`으로 지정하면 된다.
- `local.properties`에 `sdk.dir`이 있어야 한다(없으면 Gradle 설정 단계에서 실패한다).
- `tools/fetch_components.sh`로 런타임 컴포넌트 4종을 받는다. 없으면 APK는 만들어지지만 실행 때 Proton을
  못 찾아 멈춘다.
- 디버그: `gradlew assembleModernDebug`, 릴리스: `gradlew assembleModernRelease`.
  키스토어 설정이 없으면 둘 다 그 PC의 디버그 키로 서명된다.
- 단위 테스트: `gradlew testModernDebugUnitTest --tests "app.gamenative.externaldisplay.*"` 등.

## 알려진 함정

- **Windows에서만 실패하는 테스트**: `WowMachineIdentityTest.applyTo_replacesTheSharedPrefixIdentity`.
  `WineRegistryEditor`가 기존 파일 위로 `File.renameTo`를 하는데 Windows에서는 false가 돌아온다. 안드로이드와
  리눅스에서는 정상이므로 무시한다.
- **키를 붙여 보내면 게임이 놓친다**: 채팅창을 `/` 다음 백스페이스로 여는 방식은 실기기에서 백스페이스가
  먹히지 않아 `/`가 남았다. 그래서 Enter로 연다. 한 줄을 보낸 뒤 다시 열 때와 닫을 때의 Enter 앞에는 0.2초를
  둔다(`IMEInputReceiver`의 `PAUSE`).
- **예비 키코드는 127까지만**: 키코드를 부호 있는 바이트로 다뤄서 128 이상은 쓸 수 없다.
- **"현재 사용 가능한 서버가 없습니다 (WOW51900309)"**: 클라이언트 빌드와 로그인 지역 서버의 빌드가 다를 때
  나온다. 패치 서버의 지역별 줄과 게임 화면 왼쪽 아래의 빌드 번호를 비교하면 확인된다.
- **시스템 키보드의 위치는 앱이 정할 수 없다**: 키보드 앱의 플로팅 모드를 쓰거나, 게임 화면을 올리는 방식으로
  대신했다.
- **입력창 포커스는 게임 밖에서 알 수 없다**: "입력창을 누르면 자동으로 키보드"는 그래서 만들지 못했다.

## 런처 화면 배치

- 주 실행 버튼(PLAY WORLD OF WARCRAFT, 설치·업데이트·권한 버튼)과 진행 표시는 제목 바로 아래, ENVIRONMENT
  READINESS 카드 위에 둔다. 원래는 맨 아래라 매번 스크롤해야 해서 사용자 요청(2026-11-25)으로 옮겼다.
  Refresh·Location·로그인 같은 링크 줄은 그대로 맨 아래에 있다. 실행·업데이트 중에는 맨 위로 스크롤한다.

## 실물 컨트롤러 십자키 4방향 모드

- 사용자의 GameSir X5 Lite(USB-C 유선 패드)는 십자키를 세게 누르면 옆 방향까지 눌린 것으로 들어온다
  (2026-11-30 사용자 보고, 공개된 같은 증상 보고는 찾지 못함).
- `com/winlator/inputcontrols/FourWayDpad.kt`: 두 방향이 동시에 들어오면 이미 누르고 있던 방향만 남기고, 동시에
  들어오면 위·아래를 남긴다. `ExternalController`가 패드의 십자키(HAT 축과 DPAD 키 둘 다)를 `pressedDpad`에 받고
  이 필터를 거쳐 `state.dpad`에 넣으므로, 바로 전달하는 경로와 바인딩을 거치는 경로 모두에 적용된다.
- 런처 아래 링크 줄의 "D-pad: 4-way / 8-way"로 켜고 끈다. 기본은 켜짐(4-way)이고 `PluviaApp`이 시작할 때 읽는다.
  화면 컨트롤러의 십자키에는 적용하지 않는다.

## 폴더블 화면 비율

- 게임 해상도와 비율은 실행하는 순간의 창에 맞춰 정해지고, 실행 중에는 바꿀 수 없다(X 서버·Wine·WoW 모두).
  그래서 폴드에서 한쪽 화면으로 실행한 뒤 다른 화면으로 바꾸면 작아지거나 양옆이 빈다.
- 런처의 "Aspect" 옵션(`ScreenAspect.kt`): "This screen"(기본, 실행한 화면에 맞춤) 또는 "Unfolded"(언제나 펼친
  내부 화면 비율로 실행). 사용자는 Fold7에서 "Unfolded"를 원했다(2026-11-26): 접은 화면에서는 양옆이 비지만
  배경만 가리고, 펼쳤을 때 작아지는 것이 더 거슬린다는 이유다.
- 펼친 화면 비율은 앱 창이 펼친 화면일 때(긴 변/짧은 변 1.6 이하, 분할 화면 아님) `MainActivity`의 onResume과
  onConfigurationChanged에서 기억한다. 한 번도 펼친 적이 없으면 "Unfolded"여도 지금 화면에 맞춘다.
- 사이드바의 화면 효과 → 스케일링 모드(채우기·늘이기)도 있지만 사용자가 써 보고 별로라고 했다.

## 앱 업데이트 창

- 앱은 이 포크의 최신 릴리스를 확인해 새 버전이면 업데이트 창을 띄운다(`AppUpdater`, `WoWForeverScreen`).
- 창의 "Remind Me Tomorrow" 버튼은 그 버전의 창을 하루(24시간) 동안 띄우지 않는다. LATER·UPDATE NOW 아래에 두
  버튼을 합친 너비로 놓는다. 사용자가 "오늘 하루 더이상 보지 않기"를 원했고, 영어권 업데이트 창에서 가장 흔한
  표현으로 정했다(macOS·Windows 업데이트 창과 같은 문구). 더 새로운 버전이 나오면 바로 다시 뜬다.
  런처의 업데이트 카드는 그대로 보이고, 보류 중에는 업데이트 때문에 자동 실행이 멈추지 않는다.

## WFA 버전

- 앱 버전 이름은 원본 버전 + 빌드 번호(예: 2.4.8.62)로 자동으로 정해진다. 앱 업데이트 확인이 이 번호로 새 버전을
  가리므로 바꾸면 안 된다(더 낮은 번호는 업데이트로 안 뜬다).
- 이 포크 자체 버전은 `WfaVersion.kt`의 `WFA_VERSION`이다. 큰 변경 때 사용자가 정하면 손으로 올린다. 런처의
  "App Build" 줄과 릴리스 제목("… v2.4.8.62 (WFA 2.0.1)")에만 보인다. 2.0.1 = GPU 그리기 방식 실험(2026-12-02).

## 성능 개선 (2026-12-02~)

- 사용자 기기 폴드7(Snapdragon 8 Elite, Adreno 830). 그래픽은 게임 안에서 이미 최하. 필드에서도 가끔 FPS가
  떨어진다. 사이드바 Performance HUD로 보니 GPU는 거의 항상 꽉 차고 CPU는 여유 → GPU 병목으로 판단.
- 사용자와 정한 순서: 1) GPU 그리기 방식 실험 옵션, 2) 게임 안 렌더 배율 낮추기(사용자가 직접), 3) 마지막에
  런처에 720p보다 낮은 해상도 추가. Wine esync(원작자가 `WINEESYNC=0`으로 꺼 둠)는 CPU 병목용이라 보류.
- 함께 안내한 것: FPS 제한(사이드바, 기본 60, 화면 주사율도 같이 묶음)을 45로, 게이밍 허브에 앱을 게임으로 등록.
- **1) GPU 그리기 방식**(`GpuTiling.kt`): 원작은 Adreno 8xx에 `TU_DEBUG=noconform,sysmem`을 준다. sysmem은
  GPU의 빠른 타일 메모리(GMEM)를 안 쓰게 강제한다. 런처 아래 링크 줄의 "GPU: Safe / GPU: Fast (test)"로 켜면
  sysmem만 빼고(드라이버가 패스마다 고름) 다음 실행부터 적용된다. 기본은 꺼짐. sysmem을 강제하는 기기에서만
  보인다. 화면이 깨지면 새 Turnip(whitebelyash의 gen8 빌드 등)을 넣어 볼 후보로 남겨 둠.
  사용자가 써 보니 문제없이 돌지만 눈으로는 효과를 판단하기 어렵다고 해서 아래 성능 기록을 만들었다.
- **성능 기록**(`PerfLog.kt`): 게임을 켤 때마다 자동으로 `Download/WoW Forever perf/`에 남긴다. 켜고 끄는 버튼은
  없다. `perf_날짜_시간.csv`는 1초마다 FPS·FPS 제한·CPU/GPU 사용률·CPU/GPU/배터리 온도·배터리 %, 맨 위 `#` 줄에
  기기·앱 버전·GPU 모드(TU_DEBUG)·해상도. `perf_…_summary.txt`는 평균·중간값·하위 5%/1% FPS(가장 느린 초들의
  평균), 30 FPS 미만 비율, 평균 사용률, 최고 온도, 5분 단위 표. 1 FPS 미만 초(로딩, 백그라운드)는 FPS 계산에서 뺀다.
  요약은 1분마다와 종료 때 다시 쓰므로 앱을 쓸어서 꺼도 남는다. 최근 30개 세션만 남긴다.
  비교할 때는 같은 장소·같은 FPS 제한으로 몇 분씩 돌려 summary를 나란히 보면 된다.
- **낮은 해상도**: 런처 Resolution에 540p(960x540)를 추가했다(사용자 요청 3번). 576p·640p도 넣었다가 사용자가
  너무 잘게 나눈 건 의미 없다고 해서 뺐다. 화면 비율에 맞춰 같은 픽셀 수로 바뀌는 건 기존과 같다.
- **Wine esync**(`WineEsync.kt`): 런처 링크 줄 "Wine sync: default / esync". 켜면 `WINEESYNC=1`. 기본은 원작대로 꺼짐.
  CPU 병목(대도시 등)용. 멈춤이 생기면 끄면 된다.
- **새 그래픽 드라이버**: 지금 드라이버(`Turnip-V32-RP6sched`)는 whitebelyash gen8 브랜치의 최신 커밋(`9c7e022`,
  2026-09-19, 그 뒤 커밋·릴리스 없음)에 와우용 셰이더 스케줄러 패치를 더한 것이다. arusiasotto 저장소 README의 표:
  패치 없는 V32는 월드 셰이더에서 멈추고, 당시 Mesa main과 GameNative Gen8 V34는 840에서 화면 깨짐·실패.
  whitebelyash 노트는 8xx에서 GMEM이 불안정하다고 한다(그래서 원작이 sysmem 강제). 더 새 드라이버는
  Mesa main 기반(Banners-Turnip 자동 빌드 등)뿐이다.
- **드라이버 가져오기**(`GpuDriver.kt`): 퀄컴 공식 드라이버(842.x)는 다른 기기·GameHub에서 추출한 비공개 파일이라
  앱에 넣어 배포할 수 없다. 그래서 사용자가 직접 받은 AdrenoTools zip을 런처 "Import driver"로 넣고 "Driver:" 메뉴에서
  고른다(Default = 런처 자체 드라이버). zip 안 meta.json 옆 파일들을 이름만으로 `files/contents/adrenotools/<meta의
  name>`에 풀고, 같은 이름이면 교체한다(런처 자체 드라이버 이름은 거부). 다음 실행부터 적용, 성능 기록 맨 위에
  드라이버 이름이 남는다. 2026-12-02에 zip 목록을 확인한(내려받지 않고 목차만 읽음) 주소, 셋 다 형식이 맞음:
  - 퀄컴 842.6: https://github.com/K11MCH1/AdrenoToolsDrivers/releases/download/v842.6/8Elite2-842.6.zip
    (이름 "Qualcomm Adreno 842.6", 라이브러리 vulkan.ad07xx.so, minApi 35)
  - 퀄컴 842.8: https://github.com/zoerakk/qualcomm-adreno-driver/releases/download/842.8/adreno-driver-842.8.zip
    (이름 "Qualcomm Adreno 842.8", vulkan.adreno.so)
  - Turnip 최신(Mesa main 12/1, 와우용 스케줄러 패치 없음): https://github.com/The412Banner/Banners-Turnip/releases/download/v27.0.0-20261201/Turnip-v27.0.0-20261201-A8xx.zip
    (이름 "Mesa Turnip v27.0.0-20261201-A8xx", libvulkan_freedreno.so)
  사용자가 이걸로도 안 되면 Mesa main + 와우용 패치 직접 빌드(CI)를 다음 후보로 남겨 둠.
- **드라이버 측정 결과(2026-12-07, 성능 기록 30여 개)**: 사용자는 **Mesa Turnip v27(Banners) + GPU Fast + FPS 제한 60**
  으로 정했다. 와우용 패치가 없어도 잘 돈다. 긴 플레이에서 평균 54~59 FPS, 30 미만 2~7%. FPS 제한 120은 평균이
  들쭉날쭉(44~62)하고 GPU 온도만 높아(최고 105°C) 60이 낫다. 퀄컴 842.8(20분 1회)은 몸이 풀린 뒤 Turnip과 비슷하고
  처음 5분이 더 끊겼다(40 FPS, 셰이더 저장 여부 미확인). 앱 기본 드라이버(Turnip-V32-RP6sched)는 기록이 없어 비교 못 함.
  열로 인한 하락은 없었다(87분 내내 60). FPS가 떨어진 구간은 GPU 90%대인 무거운 장면.

## 현재 상태

- 2026-11-16: 원본 v2.4.3까지 합쳤고, 자동 빌드로 첫 릴리스 `v2.4.3.2`가 나왔다. 사용자가 폰에 설치해
  실행과 이후 자동 업데이트까지 확인했다.
- 한글 입력, 키보드 버튼, 채팅창 열고 닫기는 사용자가 폰에서 써 보는 중이다. 사용자는 폰에서 화면 컨트롤
  (가상 게임패드)로 플레이한다.
- 2026-11-19 ~ 21: 원본의 #43(키 없는 문자 입력)이 포크의 한글 입력과 같은 줄을 고쳐 자동 빌드가 합치기 단계에서
  계속 실패했다. 마지막 릴리스는 `v2.4.6-rc1.12`였다.
- 2026-11-21: 원본 `2.4.6-rc5`(`52e95c3`)를 로컬에서 합쳐 충돌을 풀었다(위 "원본과 다른 점" 참고). 푸시하면 자동
  빌드가 다시 돈다. 한글과 키릴 문자 입력은 폰에서 다시 확인해야 한다.
- 2026-11-21: 화면 잠금을 추가했다. 컴파일과 단위 테스트까지만 확인했고, 폰에서는 아직 써 보지 않았다.
- 2026-11-23: 가장자리 스와이프 보호를 추가했다. 사용자가 폰에서 써 보고 쓸어내리기·올리기 간섭이 많이 줄었다고
  확인했다. 다만 아래에 붙은 화면 컨트롤이 잘 안 눌려서, 화면 잠금 버튼을 이 기능의 켜기·끄기 버튼으로 바꿨다.

- 2026-11-23: MotionTap 소리 넘기기를 추가했다. 단위 테스트(`GameAudioTapTest` 3개)와 빌드까지만
  확인했다. 폰에서 ALSA 드라이버로 게임 소리가 정상인지(끊김·지연), MotionTap에 소리가 가는지는 아직 확인 안 함.

- 2026-11-25: 조작 방식 전환 버튼을 추가했다. 컴파일까지만 확인했고, 폰에서는 아직 써 보지 않았다.
- 2026-11-25: 런처의 주 실행 버튼을 제목 아래로 옮겼다. 컴파일까지만 확인했다.
- 2026-11-26: 폴더블용 "Aspect: Unfolded" 옵션을 추가했다. 단위 테스트와 컴파일까지만 확인했다.
- 2026-11-27: 버전 이름에서 시험판 표시를 빼 업데이트 안내를 고쳤고, 액션 버전을 올렸고, 영어 외 14개 언어의
  앱 이름을 "GameNative"에서 "WoW Forever"로 고쳤다.
- 2026-11-30: 실물 패드 십자키 4방향 모드를 추가했다. 단위 테스트까지만 확인했고, 실제 패드로는 아직이다.
- 2026-12-02: 터치 ↔ 화면 패드 전환 뒤 화면 패드가 가끔 안 먹히는 문제를 고쳤다(터치 모드에서도 패드 연결
  유지). 컴파일까지만 확인했고, 고쳐졌는지는 사용자가 폰에서 써 보며 확인 중이다.
- 2026-12-02: "GPU: Fast (test)" 옵션을 추가했다(위 "성능 개선"). 단위 테스트와 컴파일까지만 확인했고, 폰에서
  FPS·화면 깨짐 비교는 아직이다.
- 2026-12-02: 게임마다 성능을 파일로 남기는 기록을 추가했다(위 "성능 개선"). 단위 테스트와 컴파일까지만
  확인했고, 폰에서 파일이 실제로 생기는지는 아직이다.
- 2026-12-02: 540p 해상도와 Wine esync 켜기·끄기, 드라이버 가져오기·선택을 추가했다. 단위 테스트와 컴파일까지만
  확인했고, 폰에서 가져온 드라이버로 와우가 도는지는 아직이다.
- 2026-12-03: 가장자리 보호 띠를 자물쇠 버튼 길게 누르기로 직접 끌어 옮기고 크기를 바꾸게 했다. 단위 테스트와 컴파일까지만
  확인했고, 폰에서는 아직이다.
- 2026-12-04: 키보드 버튼이 채팅창을 열고 닫던 Enter를 뺐다. 이제 키보드만 띄우고 닫는다. 컴파일과 단위 테스트까지만
  확인했다.
- 2026-12-04: 화면 가상패드의 십자·A/B/X/Y 색 구분(`e661f44`)을 넣었다가 같은 날 되돌렸다. 사용자가 원한 것은
  LT/RT를 누르면 게임 안에 뜨는 두 스킬창의 구분이었고, 그건 게임(애드온) UI라 WFA가 아니라 게임 쪽에서 할 일이다
  (애드온 설정, 또는 그 창에 테두리를 그리는 작은 애드온). 가상패드 색은 다시 제안하지 말 것.
- 2026-12-07: 다른 앱에 갔다 돌아오면 가끔 키보드가 저절로 뜨던 것을 고쳤다. 키보드 자체 닫기 키나 뒤로 가기로 닫으면
  `onKeyboardGone`이 글자만 지우고 입력 상태(`imeSessionActive`, 포커스)는 그대로 둬서, 돌아왔을 때 `onWindowFocusChanged`가
  다시 포커스를 잡고 안드로이드가 키보드를 다시 띄웠다. 이제 키보드가 400ms 넘게 안 보이면 `hideKeyboard`처럼 입력을
  끝낸다(그 사이 다시 띄운 키보드는 `sessionCount`로 건드리지 않음). 컴파일과 단위 테스트까지만 확인했다. 사용자 요청으로
  커밋만 하고 푸시는 안 했다.
- 2026-12-07: 런처에 "Game account" 메뉴를 추가했다(`GameAccount.kt`). 사용자의 배틀넷 로그인 하나에 게임 계정이 3개
  (WoW1~3)인데 매번 고르는 게 불편하다고 했다. 와우는 `Config.wtf`에 `SET accountList "!WoW1|WoW2|WoW3|"`로 계정을
  적어 두고 `!`가 고른 계정이다. 메뉴에서 고르면 실행할 때마다 `ensureGameConfig`가 그 계정에만 `!`를 붙인다.
  메뉴는 목록에 계정이 2개 이상일 때만 보이고(첫 로그인 전엔 없음), Auto는 줄을 건드리지 않는다. 목록에 없는 이름도
  건드리지 않는다. 선택 창을 아예 건너뛰는지, 미리 골라만 두는지는 확인 안 됨(근거는 2012년 인벤 글뿐). 비밀번호는
  저장하지 않는다. 단위 테스트(GameConfigTest 3개 추가)와 컴파일까지만 확인했고 커밋만 했다(푸시 안 함).
  참고: `WowMachineIdentityTest` 1개와 `BattleNetBrowserLoginTest` 9개는 이 변경 전부터 실패한다.
  - 같은 날 수정: 사용자의 실제 `Config.wtf`에는 `accountList`(와 `accountName`)가 아예 없었다. 사용자는 런처의 "Password
    login"(login.txt 자동 로그인)을 쓰는데, 이 경로에선 와우가 계정 목록을 남기지 않는 것으로 보인다. 그래서 메뉴를 항상
    보이게 하고, 목록이 없으면 배틀넷 기본 이름 WoW1~WoW5를 보여 준다. 고르면 목록이 없을 때 `SET accountList "!WoW2|"`
    처럼 그 계정만 써 넣는다(`GameAccount.valueFor`). 와우가 이 줄을 login.txt 로그인에서도 읽는지는 미확인.
  - 제목 아래 버전 표시(`262b2c1`)는 사용자 요청으로 되돌렸다(`30c279f`). "App Build" 줄에 이미 버전이 있다.
  - 같은 날 추가: 사용자의 게임 계정은 WoW1 같은 기본 이름이 아니라 각자 이름(예: aaa/bbb/ccc)이 있었다. 그래서 메뉴 맨
    아래에 "Type the name…"을 넣어 와우 선택 창에 보이는 이름을 직접 적게 했다(`GameAccount.TYPE_IN`, `cleanName`이
    빈 이름과 `|`·`"`를 거른다). 목록이 없으면 `SET accountList "!bbb|"`처럼 쓴다. 와우가 accountList에 화면에 보이는
    이름을 쓰는지, 내부 이름(WoW숫자)을 쓰는지는 미확인. 안 되면 WoW1~3도 차례로 시험해 볼 것.
  - 결과: 직접 적은 이름(v2.4.9.78)으로도 선택 창이 그대로 떴다. Config.wtf의 accountList로는 안 된다.
    조사 결과 배틀넷 앱은 고른 게임 계정을 레지스트리 `HKCU\Software\Blizzard Entertainment\Battle.net\Launch
    Options\WoW`의 `GAME_ACCOUNT`(REG_SZ, 예: `WoW2`)에 `WEB_TOKEN`과 함께 쓰고 `-launcherlogin`으로 실행한다.
    오픈소스 런처 wowlocal/waypoint-launcher(`LaunchOptions.swift`, "Which WoW license to log in with, by name")와
    trcrsired/wowlaunch(`--game-account N`)가 같은 방식이다. WFA에선 브라우저 로그인 도우미
    (`tools/wow-session-bridge/bridge.c`)가 바로 그 키에 WEB_TOKEN을 쓰면서 `GAME_ACCOUNT`를 일부러 지운다. 그래서
    적용하려면 브라우저 로그인을 써야 하고, 도우미가 요청 파일에서 계정 이름을 받아 지우는 대신 써 넣게 고쳐야 한다
    (도우미 exe는 CI의 sync-build가 x86_64-w64-mingw32-gcc로 매번 새로 빌드한다). Password login(login.txt) 경로에서
    이 값을 읽는지는 모른다.
  - 같은 날: 사용자가 브라우저 로그인을 켜 보니 "The Wine launch stopped before sign-in completed (status 0)"로
    실패했다. BrowserLogin.log에 도우미 줄("helper: started")이 하나도 없었다 = 도우미가 실행조차 안 됨. 원인은 이
    포크의 `sync-build.yml`(2026-11-16)이 도우미를 x86_64(mingw-w64 gcc)로 빌드한 것. 원작 `release.yml`은 같은 날
    ARM64(고정 LLVM-MinGW 20261104, sha256 확인)로 바꿨다. sync-build도 원작과 같은 단계로 바꿨다. 이 포크의 모든
    이전 빌드에서 브라우저 로그인은 동작하지 않았다.
  - 같은 날 구현: 도우미 요청 파일(포트·nonce 두 줄) 뒤에 선택적 세 번째 줄로 게임 계정 이름(UTF-8, 최대 64바이트,
    제어문자·`|`·`"` 거부)을 넘긴다(`protocol.c`의 `bridge_parse_request`, 앱은 `GameAccount.requestLine`). 도우미는
    있으면 `GAME_ACCOUNT`에 쓰고(REG_SZ), 없으면 예전처럼 지운다(`set_game_account`). 원작의 `bridge_parse_config`는
    그대로 두었다. 사용자 요청: 브라우저 로그인으로 계정 지정이 되면 Config.wtf의 accountList를 쓰는 예전 방식
    (`GameAccount.valueFor`/`markChosen`, `ensureGameConfig`의 accountList 줄)은 지운다. 메뉴는 브라우저 로그인용으로
    남긴다. 계정 이름이 `bbb` 같은 이름인지 `WoW2` 같은 번호인지는 시험으로 확인할 것.
  - v2.4.9.79 시험: 도우미가 드디어 실행되어 배틀넷 로그인·게임 세션 발급까지 됐다(ARM64 수정 효과 확인). 그런데
    3번 모두 "stopped at step 11"(레지스트리 단계)에서 멈췄다. 첫 번째는 "signing in with the game account" 뒤에,
    나머지 둘은 그 줄 없이 멈췄다. Reg* 함수는 오류를 반환값으로만 주므로 로그의 Windows error(183/0)는 의미가
    없다. 그래서 단계 11의 레지스트리 호출마다 상태 코드를 로그에 남기게 하고(`registry_ok`, `delete_status`),
    GAME_ACCOUNT 쓰기가 실패해도 지우고 계속 진행하게 했다(로그인이 계정 지정보다 우선). 다음 로그로 원인 확인할 것.
  - v2.4.9.80 로그로 원인 확인: `registry: flushing Launch Options failed (status 31)`. 사용자 폰의 Wine에서
    `RegFlushKey`가 매번 ERROR_GEN_FAILURE를 낸다. 원작 코드도 이 실패를 치명적으로 처리하므로 원작 방식(Auto)도
    같은 곳에서 막혔다. flush는 하이브를 디스크에 쓰는 것뿐이고 게임은 같은 wineserver에서 값을 읽으므로, 실패를
    로그만 남기고 계속 진행하게 했다. 다음 시험에서 게임이 켜지는지, 그리고 GAME_ACCOUNT로 계정이 지정되는지 볼 것.
  - **최종 (v2.4.9.81에서 확인)**: 브라우저 로그인으로 게임이 켜지고, `GAME_ACCOUNT`에 **와우 선택 창에 보이는 이름**
    (예: `bbb`)을 넣으면 선택 창 없이 그 계정으로 들어간다. 선택 창의 순서 번호(`WoW2`)로는 선택 창이 그대로 뜬다
    (이름 없는 계정이라면 보이는 이름 자체가 WoW1 같은 것). 사용자 요청대로 Config.wtf accountList 방식은 모두
    지웠다(`ensureGameConfig`는 원작과 같은 시그니처로 복귀, `GameAccount`에는 저장·`cleanName`·`requestLine`만
    남김). 메뉴는 브라우저 로그인이 켜져 있을 때만 보이고 Auto / 저장한 이름 / "Type the name…"만 있다.
    Password login(login.txt)에서는 계정 지정이 안 된다. 원작에 올려 볼 만한 것: ARM64 빌드는 원작엔 이미 있고,
    `RegFlushKey` 실패를 치명적으로 보지 않는 수정과 GAME_ACCOUNT 전달은 원작에 없다.
- 2026-12-08: 브라우저 로그인이 잘 되고 재접속도 된다고 사용자가 확인했다. 다만 로그인 진행 중 알림창을 내리거나
  다른 곳을 누르면 런처로 돌아갔다. 원인: 진행 안내 창(AlertDialog, `BattleNetBrowserLoginHost`)과 로그인 웹 창
  (`BattleNetWebDialog`)이 바깥 터치·뒤로 가기를 `abort`(= 취소 + `ForceCloseApp`)로 처리했다(원작 동작). 진행 중에는
  `dismissOnBackPress`/`dismissOnClickOutside`를 끄고 Cancel 버튼으로만 취소되게 했다. 실패 안내 창은 그대로 닫힌다.
  컴파일만 확인, 폰 확인 전.
- 2026-12-07: 빌드 #74가 원작 합치기 단계에서 충돌로 실패했다. 원작(2.4.9-rc1, 대만 포털 수정 `portalFor`, 패드 사용 중
  커서 숨기기 등)을 손으로 합쳤다. 충돌은 `ensureGameConfig`의 forced 줄 하나뿐이었고, 원작의 `portalFor`와 우리의
  게임 계정(accountList)을 둘 다 살렸다. Windows에서는 `com.winlator`의 심볼릭 링크·경로(`:`) 관련 테스트 10개가 환경
  때문에 실패한다(코드 문제 아님, CI는 테스트를 돌리지 않음).
- 2026-12-15: "WoW 터치 배치"(오른쪽 아래 투명 칸 24개가 1~=, Alt+1~= 키를 보냄)를 만들었다가 사용자 요청으로
  폐기했다(커밋 289a3f4, 6e721b7을 되돌림). 이유: 와우 패드 화면(콘솔 UI)은 PC 단축바를 숨겨서 칸 밑에 어떤 마법이
  있는지 안 보였다. Config.wtf `InputDeviceInterfaceStyle "0"`으로 PC 단축바를 띄우면(패드 입력은 그대로, 게임을 다시
  켜야 적용) 폰에서 프레임이 크게 떨어졌다(원인 미확인). 사용자는 콘솔 UI로 계속 간다. 다음 후보: 애드온으로 콘솔
  UI의 마름모 묶음을 PC처럼 일렬로 펼치고, 그 위에 WFA 투명 칸을 올리는 방식. 칸 코드가 필요하면 289a3f4를 참고한다.
- 2026-12-16: 위 다음 후보대로 진행. 사용자 애드온 PadGrid 0.1.0(콘솔 UI 막대를 4줄로 펼침)에 맞춰 WoW 터치 배치를
  28칸으로 되살렸다(위 6번). 폰에서 칸·키·프레임 확인 전.
- 2026-12-16(폰 확인 뒤): 사용자가 칸 배치는 "아주 맘에 든다". 고친 것(버전 3): 원래 가상 패드 + 28칸만(작은
  ABXY·LB/RB·링 뺌), 칸이 약 14px 위로 어긋나던 것(편집기 격자 내림)과 크기(116→122px) 보정. 폰 확인 전.
- 2026-12-16(버전 3 폰 확인 뒤): 칸이 여전히 약 14px 위·11~17px 왼쪽, 사용자가 터치 배치 편집기에서 LT/RT를 실수로
  지움. 버전 4: 칸 고정(anchor)·`onSizeChanged` 수정·"WoW 터치 배치 초기화" 메뉴, 시작할 때 옛 버전 터치 배치를 다시
  만들어 LT/RT도 돌아옴. 폰 확인 전.
- 2026-12-16: "WoW 터치 28칸 켜기 / 끄기" 메뉴(b85ddd4, v2.4.9.99)를 넣었다가 사용자 요청으로 뺐다(배치 바꾸기와 겹침,
  되돌림). 대신 메뉴 이름을 "PC UI 켜기"·"PC UI 초기화"로 바꾸고, 켜져 있으면 아이콘이 보라색. 폰 확인 전.
  같은 날 실제 PC UI를 켜는 것처럼 보인다고 해서 "PC형 UI"(영어 "PC-style UI")로 다시 바꿈.
- 2026-12-16: 초기화 메뉴를 "UI 초기화"로 바꾸고 켜져 있는 배치만 초기화(A → 기본 배치, B → 지금 A + 28칸). 폰 확인 전.
  이 날 "PC형 UI" 이름과 "UI 초기화"는 사용자 요청으로 푸시를 미뤘다(다음 변경과 함께 올림).
- 2026-12-17: 버프 자동 종료(위 7번)를 추가했다. 단위 테스트와 빌드까지만 확인했고, 폰에서 `/bq 시험`으로 실제 게임 소리 감지·화면 꺼짐 동작은 아직이다.
- 2026-12-17: 사용자가 폰에서 신호음 감지 → 게임 꺼짐을 확인했다. 같은 날 사용자 요청으로 앱을 끄는 대신 `/camp`로
  캐릭터 선택 화면으로 나가게 바꿈(`BuffAutoQuitTest` 6개). 사용자가 폰에서 `/camp`로 나가는 것을 확인했다.
- 2026-12-17: 자리비움 재접속(위 7번)을 넣었다(`BuffAutoQuitTest` 11개, 4e4ee76). BuffQuit 애드온 쪽 기록(`BuffQuitDB.logout`)은
  BuffQuit 세션에 요청함. 둘 다 게임 안 확인 전. 참고: `BattleNetBrowserLoginTest` 9개와 `WowMachineIdentityTest` 1개는
  이 PC(Windows)에서 이 변경 전에도 실패한다(게임 빌드 파일 없음 등 환경 문제로 보임).
- 2026-12-17: 신호음이 계속 울리는데 `/camp`로 안 나가는 일이 생겨(원인 모름) 사용자 요청으로 자동 접속 종료를 빼고
  끌 때까지 울리는 알람으로 바꿈. 런처 이름 "Buff alarm". 자리비움 재접속은 그대로. 알람·재접속 모두 폰 확인 전.
- 2026-12-17: 같은 날 다시 "알람 5번(15초 간격) 뒤 게임 종료, 그 사이 끄면 종료 취소"로 바꿈. 게임 실행 중 알림
  ("World of Warcraft is running")은 거슬린다고 해서 채널을 `game_session_min`(중요도 최소)으로 바꾸고 옛 `game_session`은
  지움(포그라운드 서비스라 알림 자체를 없앨 수는 없음). 폰 확인 전.
- 2026-12-18: 빠른 메뉴 "28칸 초기화"(28칸만 다시 만들고 패드 버튼은 그대로)를 넣었다. 폰 확인 전.
- 2026-12-18: LAYOUT_VERSION 5(맨 아래 줄 오른쪽, 옛 B는 28칸만 다시 만듦) + 방사형 메뉴 끌기 패드. PadGrid 맨 아래 줄 이동은
  PadGrid 세션 몫. 폰 확인 전.
- 2026-12-18: 폰에서 투명 패드는 뜨지만 끌어도 메뉴가 안 움직임 → 패드가 오른쪽 스틱·R3 등도 덮도록 고침(메뉴 버튼만 비켜 줌). 폰 확인 전.
- 2026-12-29: 12-27·12-28 예약 빌드가 "Merge the original's latest changes"에서 실패(빌드 멈춤). 원본이 2.4.9→2.5.0(Adreno 850
  지원, 드라이버 `Turnip-Banners-A8xx-20261223-r3` 번들)을 내면서 `WoWForeverScreen.kt`의 드라이버 상수 줄이 우리
  `BUNDLED_DRIVERS`와 충돌. 로컬에서 합치고 `ADRENO_850_DRIVER`를 `BUNDLED_DRIVERS`에 넣어 풂(안 넣으면 번들 드라이버가
  가져온 드라이버로 취급됨). 이제 버전은 `2.5.0.실행번호`, 버전 코드 264xxx(전 261xxx라 업데이트 정상).
  "UI 초기화" 확인 창 숫자는 터치 2184 × 1968, 게임 2184 × 1968(같음)으로 사용자가 확인해 줌.

## 남은 일

- 새 릴리스가 나왔을 때 알림 받기: 방식 미정. 후보는 앱이 백그라운드에서 확인해 직접 알림을 띄우는 것,
  GitHub의 릴리스 이메일 알림.
