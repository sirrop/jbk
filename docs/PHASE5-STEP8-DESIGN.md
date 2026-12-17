# Phase 5 Step 8 設計: Fetch

## 1. 経路

- JS の `fetch()` は Promise を返す。ブートストラップが Promise を作り、
  ホスト（JsFetch）へ resolve / reject コールバックを渡す。
- 実際の I/O は JsHostBridge.fetch が担い、Page 実装はページロードと同じ
  I/O スレッドプールで実行して、結果だけを Runtime スレッドへ戻す。
  完了時にロード世代が変わっていたら結果は破棄する（タイマーと同じ規則）。
- 相対 URL は Page の現在位置（PageContext の location）を基底に解決する。
  基底がない相対 URL は reject する。

## 2. 制約（ページロードと同じポリシーを共有）

- スキームは http / https / file のみ。それ以外は reject。
- 接続・読み取りタイムアウト 10 秒、レスポンス上限 5MB。
- メソッドは GET / HEAD のみ（リクエストボディの送信は未実装として明示し、
  それ以外のメソッドは reject する）。
- HTTP エラーステータス（4xx / 5xx）は reject せず、ok=false の
  Response として解決する（Fetch 仕様どおり）。
- CORS は未実装として明示する（同一オリジン判定やプリフライトは行わない）。
  認証情報（Cookie 等）も送らない。

## 3. Response

- 公開するプロパティ: status、statusText、ok、url、headers.get(name)。
- 本文: text() は Promise<string>、json() は text() を JSON.parse する。
  本文はメモリ上に全量読み込む（ストリーミングは未実装として明示）。
