# CI で比べて結果を残す

twinshot は、比較と結果の保存を GitHub Actions の action として提供します（リポジトリ直下の [`action.yml`](../action.yml)）。アプリのリポジトリでは、両OSの描画を作るジョブと、この action を呼ぶジョブを並べるだけで導入できます。ひな形は [`examples/ci/twinshot.yml`](../examples/ci/twinshot.yml) です。

## 流れ

1. **android ジョブ**（Linux）：Robolectric のテストで描画し、取得ディレクトリを成果物 `captures-android` として保存します。エミュレータは要りません。
2. **ios ジョブ**（macOS）：シミュレータ上の単体テストで描画し、成果物 `captures-ios` として保存します。
3. **compare ジョブ**：両方の成果物を取り出し、`sakusaku3939/twinshot` の action で比べます。

action は次のことをします。

- twinshot をビルドし（JDK 17 を用意して `jvm/` の Gradle でビルドします）、`twinshot compare --html` を実行する
- 結果をプルリクエストにコメントする。画面ごとの結果の表（検査の種類ごとの件数を含む）と、差のある画面の指摘の表（種類・場所・違い。色は GitHub の色見本付き。1画面50件まで、15件以下なら開いた状態）、成果物と実行へのリンクを載せます。本文は `ci/comment.jq` で `report.json` から作ります。コメントは成果物の名前ごとに1件で、実行のたびに書き換えます。同じ内容をジョブの概要（Summary）にも表示します
- `report.html`、`report.json`、画面ごとの PNG を成果物（既定の名前は `twinshot-report`）として保存する。比較画像は、成果物を取り出して `report.html` を開くと見られます
- 画面に差があってもジョブは失敗させない。差はコメントで確かめ、意図した差は承認する。ジョブが失敗するのは、入力の誤りやツールの異常終了で比べられなかったとき、またはコメントを書き込めなかったときだけ

## 導入手順

1. `examples/ci/twinshot.yml` をアプリのリポジトリの `.github/workflows/twinshot.yml` に置く。
2. 印のある行を、アプリに合わせて書き換える。
   - Android：テストを含むモジュールと、`Twinshot.capture` を呼ぶテストクラス
   - iOS：プロジェクト、スキーム、テストのターゲット、シミュレータ。シミュレータは画面の倍率が3倍の機種にします（取得する画面の大きさはテストの中で指定します）
3. テストが出力先とフォントの場所を受け取れるようにする。ひな形は次の名前で渡します（[examples](../examples) と同じです）。
   - Android：Gradle のプロパティ `twinshotOut` と `twinshotFonts`。テストのタスクで、システムプロパティに渡してください（[`examples/android/app/build.gradle.kts`](../examples/android/app/build.gradle.kts) を参照）
   - iOS：環境変数 `TEST_RUNNER_TWINSHOT_OUT` と `TEST_RUNNER_TWINSHOT_FONTS`。テストの中では `TWINSHOT_OUT` と `TWINSHOT_FONTS` として読めます
4. 承認を使う場合は、`twinshot-approvals/` をアプリのリポジトリにコミットし、`approvals` に渡す。まだない場合は、その行を消す。

共通のテストフォントは twinshot のリポジトリの `fonts/` にあるため、android と ios のジョブでは twinshot のリポジトリも取り出します。取り出す版（`ref`）は、compare ジョブの `uses: sakusaku3939/twinshot@<版>` とそろえてください。

## action の入力

| 入力 | 必須 | 既定 | 内容 |
|---|---|---|---|
| `base` | はい | | 基準の取得ディレクトリ（画面ごとのサブディレクトリを含む） |
| `target` | はい | | 検査対象の取得ディレクトリ |
| `approvals` | | なし | 承認のディレクトリ |
| `config` | | なし | 許容値を書いた `twinshot.toml` |
| `out` | | `twinshot-out` | 結果の出力先 |
| `artifact-name` | | `twinshot-report` | 保存する成果物の名前。1つのワークフローで action を複数回使う場合は、別々の名前にしてください（コメントも名前ごとに分かれます） |

出力 `passed` は、すべての指摘が承認済みで欠けた画面もなければ `"true"` です。

## 権限

コメントを書き込むため、compare ジョブに `pull-requests: write` の権限が要ります（ひな形に記載済み）。フォークからのプルリクエストでは `GITHUB_TOKEN` に書き込み権限がなく、コメントできずにジョブが失敗します。

## 非公開リポジトリから使う場合

twinshot のリポジトリが非公開のままだと、ほかのリポジトリからは action を呼べず、フォントも取り出せません。同じ所有者のリポジトリから使う場合は、twinshot のリポジトリの Settings > Actions > General > Access で、ほかのリポジトリからのアクセスを許可します。フォントの取り出しには、twinshot のリポジトリを読めるトークンを `actions/checkout` の `token` に渡してください。
