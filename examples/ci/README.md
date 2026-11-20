# CI の例

twinshot の CI 用の部品（リポジトリ直下の `action.yml`）がするのは、twinshot のビルド、比較、結果（`report.json`・画面ごとの PNG・`report.html`）の成果物としての保存だけです。画面に差があってもステップは失敗せず、失敗するのは入力の誤りやツールの異常終了で比べられなかったときだけです。結果をどこにどう見せるかはプロジェクトごとに違うので、ここに例として置きます。必要なものをアプリのリポジトリの `.github/workflows/` に写して使ってください。

## 画面の描画

`twinshot-capture.yml` は、Android（Robolectric）と iOS（シミュレータ）で画面を描画し、成果物 `captures-android`・`captures-ios` として保存する、再利用できるワークフローです。下の例はどれもこれを呼び出します。印のある行（モジュール、テストクラス、Xcode のプロジェクトなど）をアプリに合わせて書き換えてください。出力先とフォントの場所の渡し方は [CI で比べて結果を残す](../../docs/ci.md) を参照してください。

## 結果の見せ方

| 例 | PR での見え方 | 画像 | 必要な権限・設定 |
|---|---|---|---|
| `twinshot-artifact.yml` | なし（チェックの成否だけ） | 成果物の zip を取り出して `report.html` を開く | なし |
| `twinshot-comment.yml` | コメントに結果の表と、差のある画面ごとの指摘の表（折りたたみ） | 同上 | `pull-requests: write` |
| `twinshot-comment-images.yml` | 上に加え、折りたたみの中に比較画像を表で貼る | コメントで見られる（ブランチ `twinshot-images` に置く） | `contents: write`、`pull-requests: write` |
| `twinshot-branch-report.yml` | コメントに結果の表と、レポートへのリンク | ブランチ `twinshot-reports` の `pr-<番号>/README.md` を GitHub 上で開く | `contents: write`、`pull-requests: write` |
| `twinshot-pages.yml` | コメントに結果の表と、レポートへのリンク | GitHub Pages で `report.html` をそのまま開く | `contents: write`、`pull-requests: write`、Pages の設定 |

- コメントは1件で、実行のたびに書き換えます（本文の先頭の `<!-- twinshot -->` で見分けます）。複数の例を併用するときは、`comment.sh` と jq に渡す印を別々にしてください。
- 画像やレポートをブランチに置く例では、`twinshot-cleanup.yml` も入れてください。PR を閉じたときに、その PR の `pr-<番号>/` を消します。消した後もブランチの履歴には残るので、大きくなったらブランチごと削除して作り直してください。
- コメントの画像は、リポジトリの閲覧権限を持つ人にだけ表示されます（非公開リポジトリでも、メンバーには表示されます）。
- GitHub Pages のサイトは、GitHub Enterprise Cloud の非公開 Pages を除き、リポジトリが非公開でも誰でも見られます。また、非公開リポジトリで Pages を使うには有料プランが必要です。

## スクリプト

| ファイル | 内容 |
|---|---|
| `scripts/common.jq` | 見出し、画面の表、指摘の表など、Markdown の共通部分 |
| `scripts/summary.jq` | `twinshot-comment.yml` のコメント |
| `scripts/images.jq` | `twinshot-comment-images.yml` のコメント（画像を表に貼る） |
| `scripts/report-md.jq` | `twinshot-branch-report.yml` の `README.md` |
| `scripts/brief.jq` | 詳細を別の場所に置く例の、短いコメント |
| `scripts/comment.sh` | PR のコメントを書き込む、または書き換える |
| `scripts/push-dir.sh` | ブランチのあるディレクトリを置き換えて push する（ブランチがなければ履歴なしで作る。ほかのジョブと同時に push したときはやり直す） |

例のワークフローは、twinshot のリポジトリを `.twinshot` に取り出し、そこから CI 用の部品とスクリプトを使います。取り出す版（`ref`）を固定すると、表示が勝手に変わりません。
