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

結果の見せ方を1つ選びます。

| 例 | PRでの見え方 |
|---|---|
| `twinshot-comment-images.yml` | 画面ごとの画像と、差分ごとの比較画像をコメントする |
| `twinshot-comment-approve.yml`と`twinshot-approve.yml` | 上に加えて、チェックを入れた差分を承認する（[コメントからの承認](#コメントからの承認)） |
| `twinshot-branch-report.yml` | 画像付きのレポートをブランチに置き、コメントからリンクする |
| `twinshot-pages.yml` | `report.html`をGitHub Pagesで公開し、コメントからリンクする |

権限は、どの例も`contents: write`と`pull-requests: write`、`twinshot-approve.yml`だけ`actions: read`も使います。

### 後片付け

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

テスト用フォントとスクリプトは`examples/ci`のアクションの出力から使います。比較のアクションと同じバージョンを指定してください。

```yaml
- id: files  # 出力：fonts、scripts
  uses: sakusaku3939/twinshot/examples/ci@<バージョン>
- id: twinshot
  uses: sakusaku3939/twinshot@<バージョン>
```

## コメントからの承認

差分は「Check to approve」のチェックボックス付きでコメントされます。チェックを入れると、承認をPRのブランチにコミットし、比べ直してコメントを書き換えます。

![PRのコメントの例（JetsnackのSnackDetail画面）。画面全体の画像の下に、差分がチェックボックスと画像付きで並ぶ](images/pr-comment.png)

使える条件：

- 承認できるのは、リポジトリへの書き込み権限を持つ人だけです。
- `issue_comment`は既定のブランチから動くため、`twinshot-approve.yml`はマージ後に有効になります。
- フォークからのPRでは使えません。[`twinshot approve`](usage.md#4-承認)で承認してコミットしてください。

動作：

- 新しいpushの後は、古いコメントから承認できません。
- 承認のコミットでは、ほかのワークフローは起動しません。

## アクションの入力と出力

比べられなかったとき（入力の誤りなど）だけステップが失敗します。差分があっても失敗しないので、`passed`で判定してください。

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
| `passed` | 未承認の差分や画面の欠落がなければ`"true"` |
| `report` | `report.json`の場所 |
| `artifact-url` | 成果物のURL |
