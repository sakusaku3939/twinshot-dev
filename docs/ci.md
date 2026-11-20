# CI で比べて結果を残す

twinshot は、比較と結果の保存を GitHub Actions の action として提供します（リポジトリ直下の [`action.yml`](../action.yml)）。アプリのリポジトリでは、両OSの描画を作るジョブと、この action を呼ぶジョブを並べるだけで導入できます。ひな形は [`examples/ci`](../examples/ci/README.md) にあります。

## 流れ

1. **android ジョブ**（Linux）：Robolectric のテストで描画し、取得ディレクトリを成果物 `captures-android` として保存します。エミュレータは要りません。
2. **ios ジョブ**（macOS）：シミュレータ上の単体テストで描画し、成果物 `captures-ios` として保存します。
3. **compare ジョブ**：両方の成果物を取り出し、`sakusaku3939/twinshot` の action で比べます。

action がするのは、twinshot のビルド、`twinshot compare --html` の実行、`report.html`・`report.json`・画面ごとの PNG の成果物（既定の名前は `twinshot-report`）としての保存だけです。画面に差があってもステップは失敗せず、失敗するのは入力の誤りやツールの異常終了で比べられなかったときだけです。出力 `report`（`report.json` の場所）と `artifact-url`（成果物の URL）を、結果を見せる後続のステップで使えます。

結果の見せ方（PR へのコメント、画像を貼ったコメント、ブランチに置いた Markdown、GitHub Pages）は、[examples/ci](../examples/ci/README.md) に例として置いています。

## 導入手順

1. `examples/ci/twinshot-capture.yml` と、結果の見せ方の例を1つ（[examples/ci](../examples/ci/README.md) を参照）、アプリのリポジトリの `.github/workflows/` に置く。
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
| `artifact-name` | | `twinshot-report` | 保存する成果物の名前。1つのワークフローで action を複数回使う場合は、別々の名前にしてください |

出力 `passed` は、すべての指摘が承認済みで欠けた画面もなければ `"true"` です。

## 非公開リポジトリから使う場合

twinshot のリポジトリが非公開のままだと、ほかのリポジトリからは action を呼べず、フォントも取り出せません。同じ所有者のリポジトリから使う場合は、twinshot のリポジトリの Settings > Actions > General > Access で、ほかのリポジトリからのアクセスを許可します。フォントの取り出しには、twinshot のリポジトリを読めるトークンを `actions/checkout` の `token` に渡してください。
