# Phase 5 Step 6 設計: Focus Model と KeyboardEvent

第9回レビューの助言（次の大きなテーマは Focus Model）を受けた実装範囲。

## 1. フォーカス管理の置き場所

- フォーカスの状態（activeElement）と遷移イベントの発火は **DocumentImpl** が持つ。
  Page は入力のたびに Document の API を呼ぶだけにし、DOM 層だけで
  単体テストできるようにする。
- `Document.getActiveElement()`: フォーカス中の要素。なければ body
  （body もなければ documentElement）を返す（Web の挙動に合わせる）。

## 2. フォーカス可能要素とタブ順序

- 自然にフォーカス可能: `a[href]`、`area[href]`、`button`、`select`、
  `textarea`、`input`（type=hidden と disabled を除く）。
- `tabindex` 属性があればフォーカス可能。負値はプログラムからのみ
  （タブ順序には入らない）。
- タブ順序: 正の tabindex を値の昇順（同値は文書順）に並べ、
  続けて tabindex=0 と自然にフォーカス可能な要素を文書順に並べる。

## 3. イベント

- 遷移時は blur → focusout（旧要素）→ focus → focusin（新要素）の順に発火する。
  focus / blur はバブリングせず、focusin / focusout はバブリングする。
- `relatedTarget` は未実装として明示する。
- クリック（mousedown / click）でフォーカス可能な要素が対象ならフォーカスを移し、
  そうでなければフォーカスを body に戻す。
- Tab キー: keydown を現在のフォーカス要素へ dispatch し、
  preventDefault されなければタブ順序に従ってフォーカスを移動する
  （Shift+Tab は逆順）。Tab の処理は keydown のみ（keypress では移動しない）。

## 4. KeyboardEvent

- `dom.KeyboardEvent extends dom.Event`: key と修飾キー
  （ctrl / alt / shift / meta）を持つ。Host の KeyboardEvent から変換する。
- キーボード入力の配送先は activeElement（従来の body 固定から変更）。
- `code` は Host 側に情報がないため空文字（未実装として明示）。
- JS 側: `document.activeElement`、`element.focus()` / `blur()`、
  イベントの `key` / `code` / `ctrlKey` 等を公開する。
  JS の KeyboardEvent コンストラクタは未実装として明示する。
