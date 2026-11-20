# CI の例

twinshot の CI 用の部品（リポジトリ直下の `action.yml`）がするのは、twinshot のビルド、比較、結果（`report.json`・画面ごとの PNG・`report.html`）の成果物としての保存だけです。画面に差があってもステップは失敗せず、失敗するのは入力の誤りやツールの異常終了で比べられなかったときだけです。結果をどこにどう見せるかはプロジェクトごとに違うので、ここに例として置きます。どの例も、比較画像を PR のコメントかリポジトリのページか GitHub Pages で直接見られるようにします（成果物の zip を取り出さずに済みます）。必要なものをアプリのリポジトリの `.github/workflows/` に写して使ってください。

## 画面の描画

`twinshot-capture.yml` は、Android（Robolectric）と iOS（シミュレータ）で画面を描画し、成果物 `captures-android`・`captures-ios` として保存する、再利用できるワークフローです。下の例はどれもこれを呼び出します。印のある行（モジュール、テストクラス、Xcode のプロジェクトなど）をアプリに合わせて書き換えてください。出力先とフォントの場所の渡し方は [CI で比べて結果を残す](../../docs/ci.md) を参照してください。

## 結果の見せ方

| 例 | PR での見え方 | 画像 | 必要な権限・設定 |
|---|---|---|---|
| `twinshot-comment-images.yml` | コメントに結果の表。差のある画面ごとに、画面全体の画像と、指摘を1件ずつ、該当箇所の基準と検査対象を並べた画像付きで | コメントで見られる（ブランチ `twinshot-images` に置く） | `contents: write`、`pull-requests: write` |
| `twinshot-branch-report.yml` | コメントに結果の表と、レポートへのリンク | ブランチ `twinshot-reports` の `pr-<番号>/README.md` を GitHub 上で開く | `contents: write`、`pull-requests: write` |
| `twinshot-comment-approve.yml` と `twinshot-approve.yml` | 上と同じく画像付きで、指摘がチェックボックスになり、チェックを入れると承認される（下記） | コメントで見られる（ブランチ `twinshot-images` に置く） | `contents: write`、`pull-requests: write`、`actions: read` |
| `twinshot-pages.yml` | コメントに結果の表と、レポートへのリンク | GitHub Pages で `report.html` をそのまま開く | `contents: write`、`pull-requests: write`、Pages の設定 |

- コメントは1件で、実行のたびに書き換えます（本文の先頭の `<!-- twinshot -->` で見分けます）。複数の例を併用するときは、`comment.sh` と jq に渡す印を別々にしてください。
- 画像やレポートをブランチに置く例では、`twinshot-cleanup.yml` も入れてください。PR を閉じたときに、その PR の `pr-<番号>/` を消します。消した後もブランチの履歴には残るので、大きくなったらブランチごと削除して作り直してください。
- コメントの画像は、リポジトリの閲覧権限を持つ人にだけ表示されます（非公開リポジトリでも、メンバーには表示されます）。
- GitHub Pages のサイトは、GitHub Enterprise Cloud の非公開 Pages を除き、リポジトリが非公開でも誰でも見られます。また、非公開リポジトリで Pages を使うには有料プランが必要です。

## コメントから承認する

`twinshot-comment-approve.yml` は、差のある画面ごとに、画面全体の画像と、指摘のチェックボックスの一覧（該当箇所の基準と検査対象を並べた画像付き）をコメントします。チェックを入れるとコメントが編集され、`twinshot-approve.yml` が次のことをします。

1. チェックを入れた人が、リポジトリへの書き込み権限を持つ人かを確かめる（ボットや権限のない人の操作は無視する）
2. 比べたときの取得結果を成果物から取ってきて、チェックの付いた指摘を `twinshot approve --finding <ID>` で承認する。理由には「Approved by @チェックした人 in #PR番号」と記録する
3. `twinshot-approvals/` を PR のブランチにコミットし、承認を反映してもう一度比べ、比較画像とコメントを書き換える

承認の記録は PR の差分に入るので、何を承認したかはレビューで確かめられます。注意点は次のとおりです。

- GitHub は `issue_comment` のワークフローを既定のブランチから動かすので、`twinshot-approve.yml` はマージされてから働きます。
- ワークフローのトークンで push したコミットでは、ほかのワークフローは起動しません。承認のコミットでもチェックを動かす必要があるなら、もう一度 push するか、チェックアウトに GitHub App のトークンを使ってください。
- フォークからの PR はブランチに書き込めないので、この方法では承認できません。コマンドラインで承認してください。
- 1画面で50件を超える指摘は一覧に載らないので、コマンドラインで承認してください。

## スクリプト

| ファイル | 内容 |
|---|---|
| `action.yml` | スクリプトの場所（出力 `scripts`）とテスト用フォントの場所（出力 `fonts`）を出す、小さな部品 |
| `scripts/common.jq` | 見出し、画面の表、指摘の表など、Markdown の共通部分 |
| `scripts/images.jq` | `twinshot-comment-images.yml` のコメント（画像を表に貼る） |
| `scripts/report-md.jq` | `twinshot-branch-report.yml` の `README.md` |
| `scripts/approvable.jq` | `twinshot-comment-approve.yml` のコメント（比較画像と、指摘のチェックボックスの一覧） |
| `scripts/brief.jq` | 詳細を別の場所に置く例の、短いコメント |
| `scripts/comment.sh` | PR のコメントを書き込む、または書き換える |
| `scripts/push-dir.sh` | ブランチのあるディレクトリを置き換えて push する（ブランチがなければ履歴なしで作る。ほかのジョブと同時に push したときはやり直す） |

例のワークフローは、twinshot のリポジトリを取り出さずに使います。比較は CI 用の部品（`uses: sakusaku3939/twinshot@main`）、スクリプトとテスト用フォントは `examples/ci/action.yml`（`uses: sakusaku3939/twinshot/examples/ci@main`）が出力する場所から使います。GitHub は部品を使うときにリポジトリ全体を取得するので、フォントもそこにあります。版（`@` の後）は両方そろえて固定すると、表示が勝手に変わりません。
