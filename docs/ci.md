# GitHub Actions連携

GitHub Actionsで両プラットフォームの画面を描画して比べ、結果をPRに表示します。ワークフローの例は[`examples/ci`](../examples/ci)にあります。

## 構成

描画 → 比較 → 表示の順に動きます。

### 描画と比較

| ファイル | 内容 |
|---|---|
| `twinshot-capture.yml` | AndroidはLinux上のRobolectric、iOSはmacOSのシミュレータで描画し、成果物`captures-android`、`captures-ios`にする |
| `action.yml`（リポジトリ直下） | twinshotをビルドして比べ、結果を成果物にする（[入力と出力](#アクションの入力と出力)） |

### 表示

結果の見せ方を1つ選びます。どの例も`contents: write`と`pull-requests: write`の権限を使います。

#### `twinshot-comment-images.yml`

画面ごとの画像と、差分ごとの比較画像をPRにコメントします。

どのコメントでも、画面の一覧は判定を3つに分けて示します：合格（:white_check_mark:）、差分あり（:warning:）、比べなかった範囲あり（:grey_question:、`unverified`）。比べなかった範囲は「Not compared」の列に数え、画面の詳細に`unchecked`の行で示します。差分がなくても、比べなかった範囲がある画面は合格として数えません。

<img src="images/pr-comment-images.png" alt="画像付きのPRコメント。画面ごとの一覧の下に、画面全体の比較画像と差分ごとの画像が並ぶ" width="450">

#### `twinshot-comment-approve.yml`と`twinshot-approve.yml`

上のコメントに加えて、チェックを入れた差分と比べなかった範囲を承認します（[コメントからの承認](#コメントからの承認)）。`twinshot-approve.yml`は`actions: read`の権限も使います。

<img src="images/pr-comment.png" alt="承認できるPRコメント。差分がチェックボックスと画像付きで並ぶ" width="450">

#### `twinshot-branch-report.yml`

画像付きのレポートをブランチ`twinshot-reports`に置き、コメントからリンクします。

<img src="images/pr-branch-report.png" alt="一覧だけのPRコメントと、リンク先のブランチに置かれた画像付きのレポート" width="450">

#### `twinshot-pages.yml`

`report.html`をGitHub Pagesで公開し、コメントからリンクします。

<img src="images/report-html.png" alt="GitHub Pagesで公開されるreport.html。差分ごとに、基準と比較対象の該当箇所が並ぶ" width="450">

### 後片付け（任意）

`twinshot-cleanup.yml`を入れると、PRを閉じたときにそのPRの画像とレポートをブランチから消します。

## 導入

1. `twinshot-capture.yml`と表示の例を、アプリのリポジトリの`.github/workflows/`に置く。
2. `Adjust:`のコメントがある行を書き換える。
   - Android：モジュール、テストクラス
   - iOS：Xcodeのプロジェクト、スキーム、テストターゲット、シミュレータ（描画倍率が3倍の機種）
3. テストが出力先とフォントの場所を受け取れるようにする。

   | | 出力先 | フォント | 渡し方 |
   |---|---|---|---|
   | Android | `twinshotOut` | `twinshotFonts` | Gradleのプロパティを、テストのシステムプロパティに渡す（[例](../examples/android/app/build.gradle.kts)） |
   | iOS | `TEST_RUNNER_TWINSHOT_OUT` | `TEST_RUNNER_TWINSHOT_FONTS` | 環境変数。テストの中では`TWINSHOT_OUT`、`TWINSHOT_FONTS`で読む |

テスト用フォントとスクリプトは`examples/ci`のアクションの出力から使います。比較のアクションと同じバージョンを指定してください。日本語のあるアプリは、描画の前に`uv run --with fonttools python "<fonts>/make_test_fonts.py" --japanese`を実行し、`<fonts>/japanese`をフォントの場所に渡します（[日本語](usage.md#1-アプリ側の準備)）。

```yaml
- id: files  # 出力：fonts、scripts
  uses: sakusaku3939/twinshot/examples/ci@<バージョン>
- id: twinshot
  uses: sakusaku3939/twinshot@<バージョン>
```

## コメントからの承認

差分と比べなかった範囲（`unchecked`）は「Check to approve」のチェックボックス付きでコメントされます。チェックを入れると、承認をPRのブランチにコミットし、比べ直してコメントを書き換えます。比べなかった範囲は、その範囲を人が確かめてからチェックを入れてください。

使える条件：

- 承認できるのは、リポジトリへの書き込み権限を持つ人だけです。
- `issue_comment`は既定のブランチから動くため、`twinshot-approve.yml`はマージ後に有効になります。
- フォークからのPRでは使えません。[`twinshot approve`](usage.md#4-承認)で承認してコミットしてください。

動作：

- 新しいpushの後は、古いコメントから承認できません。
- 承認のコミットでは、ほかのワークフローは起動しません。

## アクションの入力と出力

比べられなかったとき（入力の誤りなど）だけステップが失敗します。差分や比べなかった範囲があっても失敗しないので、`passed`か`status`で判定してください。

| 入力 | 既定 | 内容 |
|---|---|---|
| `base` | （必須） | 基準のキャプチャのディレクトリ |
| `target` | （必須） | 比較対象のキャプチャのディレクトリ |
| `approvals` | | 承認のディレクトリ |
| `config` | | `twinshot.toml`の場所 |
| `out` | `twinshot-out` | 出力先 |
| `artifact-name` | `twinshot-report` | 成果物の名前 |

| 出力 | 内容 |
|---|---|
| `passed` | すべての画面が合格（未承認の差分も比べなかった範囲もない）で、画面の欠落がなければ`"true"` |
| `status` | 全体の判定：`"pass"`、`"fail"`（未承認の差分か画面の欠落がある）、`"unverified"`（差分はないが、比べなかった範囲がある） |
| `report` | `report.json`の場所 |
| `artifact-url` | 成果物のURL |
