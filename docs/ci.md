# GitHub Actions連携

GitHub Actionsで両プラットフォームの画面を描画して比べ、結果をPRに表示します。ワークフローのテンプレートは[`examples/ci`](../examples/ci)にあります。

## 構成

1. **描画（`twinshot-capture.yml`）**：AndroidはLinux上のRobolectric、iOSはmacOSのシミュレータで描画し、成果物`captures-android`、`captures-ios`として保存します。
2. **比較（`action.yml`）**：twinshotをビルドして比べ、結果を成果物として保存します。ステップが失敗するのは、入力の誤りなどで比べられなかったときだけです。
3. **表示**：結果の見せ方は例から選びます。

| 例 | PRでの見え方 |
|---|---|
| `twinshot-comment-images.yml` | 画面ごとの画像と、差分ごとの比較画像をコメントする |
| `twinshot-comment-approve.yml`と`twinshot-approve.yml` | 上に加えて、チェックを入れた差分を承認する（[コメントからの承認](#コメントからの承認)） |
| `twinshot-branch-report.yml` | 画像付きのレポートをブランチに置き、コメントからリンクする |
| `twinshot-pages.yml` | `report.html`をGitHub Pagesで公開し、コメントからリンクする |

どの例も`contents: write`と`pull-requests: write`の権限を使います。`twinshot-approve.yml`は`actions: read`も使います。

`twinshot-cleanup.yml`も入れると、PRを閉じたときにそのPRの画像とレポートを消します。

## 導入

1. `twinshot-capture.yml`と、表示の例を1つ、アプリのリポジトリの`.github/workflows/`に置く。
2. `Adjust:`のコメントがある行（モジュール、テストクラス、Xcodeのプロジェクトとスキーム、シミュレータ）を書き換える。シミュレータは描画倍率が3倍の機種にする。
3. テストが出力先とフォントの場所を受け取れるようにする。
   - Android：Gradleのプロパティ`twinshotOut`、`twinshotFonts`を、テストのシステムプロパティに渡す（[例](../examples/android/app/build.gradle.kts)）
   - iOS：環境変数`TEST_RUNNER_TWINSHOT_OUT`、`TEST_RUNNER_TWINSHOT_FONTS`（テストの中では`TWINSHOT_OUT`、`TWINSHOT_FONTS`）

テスト用フォントとスクリプトは、`uses: sakusaku3939/twinshot/examples/ci@<バージョン>`の出力`fonts`、`scripts`から使います。バージョンは比較の`uses: sakusaku3939/twinshot@<バージョン>`とそろえてください。

## コメントからの承認

差分は「Check to approve」のチェックボックス付きでコメントされます。チェックを入れると、承認をPRのブランチにコミットし、比べ直してコメントを書き換えます。

![PRのコメントの例（JetsnackのSnackDetail画面）。画面全体の画像の下に、差分がチェックボックスと画像付きで並ぶ](images/pr-comment.png)

- 承認できるのは、リポジトリへの書き込み権限を持つ人だけです。
- 新しいpushの後に、古いコメントから承認することはできません。
- `issue_comment`のワークフローは既定のブランチから動くので、`twinshot-approve.yml`はマージ後に有効になります。
- このワークフローがpushしたコミットでは、ほかのワークフローは起動しません。
- フォークからのPRは、[`twinshot approve`](usage.md#4-承認)で承認してコミットしてください。

## アクションの入力

| 入力 | 既定 | 内容 |
|---|---|---|
| `base` | （必須） | 基準のキャプチャのディレクトリ |
| `target` | （必須） | 比較対象のキャプチャのディレクトリ |
| `approvals` | | 承認のディレクトリ |
| `config` | | `twinshot.toml` |
| `out` | `twinshot-out` | 出力先 |
| `artifact-name` | `twinshot-report` | 成果物の名前 |

出力は`passed`（未承認の差分や画面の欠落がなければ`"true"`）、`report`（`report.json`の場所）、`artifact-url`です。
