# CI

GitHub Actions で両プラットフォームの画面を描画して比べ、結果を PR に表示します。ひな形は [`examples/ci`](../examples/ci) にあります。

## 構成

1. **描画（`twinshot-capture.yml`）:** Android は Linux 上の Robolectric、iOS は macOS のシミュレータで描画し、成果物 `captures-android`・`captures-ios` として保存します。
2. **比較（`action.yml`）:** twinshot をビルドして比べ、結果を成果物として保存します。画面に差があってもステップは失敗しません。失敗するのは、入力の誤りなどで比べられなかったときだけです。
3. **表示:** 結果の見せ方は例から選びます。

| 例 | PR での見え方 | 必要な権限 |
|---|---|---|
| `twinshot-comment-images.yml` | 画面ごとの画像と、指摘ごとの比較画像をコメントする | `contents: write`、`pull-requests: write` |
| `twinshot-comment-approve.yml` と `twinshot-approve.yml` | 上と同じで、指摘のチェックボックスを入れると承認される | 上に加えて `actions: read` |
| `twinshot-branch-report.yml` | 画像付きのレポートをブランチに置き、コメントからリンクする | `contents: write`、`pull-requests: write` |
| `twinshot-pages.yml` | `report.html` を GitHub Pages で公開し、コメントからリンクする | `contents: write`、`pull-requests: write` |

画像やレポートをブランチに置く例では、`twinshot-cleanup.yml` も入れてください。PR を閉じると、その PR の画像を消します。

## 導入

1. `twinshot-capture.yml` と、表示の例を1つ、アプリのリポジトリの `.github/workflows/` に置く。
2. 印のある行（モジュール、テストクラス、Xcode のプロジェクトとスキーム、シミュレータ）を書き換える。シミュレータは3倍の機種にする。
3. テストが出力先とフォントの場所を受け取れるようにする。
   - Android：Gradle のプロパティ `twinshotOut`・`twinshotFonts` を、テストのシステムプロパティに渡す（[例](../examples/android/app/build.gradle.kts)）
   - iOS：環境変数 `TEST_RUNNER_TWINSHOT_OUT`・`TEST_RUNNER_TWINSHOT_FONTS`（テストの中では `TWINSHOT_OUT`・`TWINSHOT_FONTS`）
4. 承認を使う場合は、`twinshot-approvals/` をコミットする。

テスト用フォントとスクリプトは、`uses: sakusaku3939/twinshot/examples/ci@<版>` の出力 `fonts`・`scripts` から使います。twinshot のリポジトリを取り出す必要はありません。版は比較の `uses: sakusaku3939/twinshot@<版>` とそろえてください。

## コメントからの承認

`twinshot-comment-approve.yml` は、指摘を「Check to approve」のチェックボックスとしてコメントします。チェックを入れると `twinshot-approve.yml` が承認を記録して PR のブランチにコミットし、比べ直してコメントを書き換えます。

- 承認できるのは、リポジトリへの書き込み権限を持つ人だけです。
- 新しい push の後に、古いコメントから承認することはできません。
- `issue_comment` のワークフローは既定のブランチから動くので、`twinshot-approve.yml` はマージ後に有効になります。
- このワークフローのコミットでは、ほかのワークフローは動きません。
- フォークからの PR は、コマンドで承認してください。

## action の入力

| 入力 | 既定 | 内容 |
|---|---|---|
| `base` | （必須） | 基準の取得ディレクトリ |
| `target` | （必須） | 検査対象の取得ディレクトリ |
| `approvals` | | 承認のディレクトリ |
| `config` | | `twinshot.toml` |
| `out` | `twinshot-out` | 出力先 |
| `artifact-name` | `twinshot-report` | 成果物の名前 |

出力は `passed`（すべて承認済みなら `"true"`）、`report`（`report.json` の場所）、`artifact-url` です。

## 非公開リポジトリから使う場合

twinshot のリポジトリの Settings > Actions > General > Access で、同じ所有者のリポジトリからのアクセスを許可してください。
