> [!CAUTION]
> INTERNAL (twinshot-dev only): 内部用のメモです。OSS版（twinshot）へ移行しないでください。

# 内部メモ

## リポジトリの役割

- **twinshot-dev（このリポジトリ、非公開）**：開発用。日本語で書いてよい。
- **twinshot（OSS、これから作成）**：公開版。英語。OKが出たものだけをtwinshot-devから移す。
- **twinshot-ci-sandbox（非公開）**：CIのアクションと例をGitHub上で確かめる場所。ワークフローと試験用のキャプチャだけを置き、`sakusaku3939/twinshot-dev@<ブランチ>`を参照する。確認は必須ではない。twinshot-dev は非公開なので、Settings > Actions > General > Access で同じ所有者のリポジトリからのアクセスを許可している（sandbox が `uses:` でアクションを取得するため）。

## OSS版への移行

- Gitの履歴は持ち込まず、ファイルの内容を写す。
- `docs/internal/`は移さない。移す前に`INTERNAL (twinshot-dev only)`で検索し、残っていれば止める。
- ドキュメントを英訳する。OSS版に`AGENTS.md`は置かない。
- 不要なファイルは移行のついでに消す。
- ドキュメントと例の`sakusaku3939/twinshot`という参照は、OSS版でそのまま正しくなるよう、twinshot-devでも書き換えずに残している。OSS版を作るまでは、GitHubの転送でtwinshot-devが使われる。

### 配布方法（未決）

今はどれもリポジトリをcloneして取り込む。OSS版を作るときに、次を決める。

| 対象 | 今の状態 | 決めること |
|---|---|---|
| Androidの描画（`android/capture`） | ソースを取り込む（Jetsnackの例はソースディレクトリを追加） | Maven Centralで公開するか |
| Androidの画面名（`android/annotations`） | 同上 | 上と同じ。アプリ本体に入るので、公開版が必須 |
| Gradleプラグイン（`dev.twinshot`） | `includeBuild`で取り込む | Gradle Plugin Portalで公開するか |
| iOS（`TwinshotCapture`、`TwinshotMarker`、`TwinshotFonts`） | ローカルのSwiftパッケージ | gitのタグでSwiftPM配布するか、CocoaPodsにも対応するか |
| 比較コマンド（`twinshot`） | `installDist`で自分でビルド | GitHub Releasesのzipか、Homebrewか |
| テスト用フォント | リポジトリの`fonts/`（CIの例は`examples/ci`から取得） | 配布物に同梱するか |

- `TwinshotFonts`を読み込むパス（`$(BUILT_PRODUCTS_DIR)/PackageFrameworks/...`）は、XcodeのSwiftPMのビルド出力の置き場所に依存する。SwiftPM以外で配るとパスが変わる。
- Androidのライブラリは、ComposablePreviewScanner（0.10.0）とClassGraph（4.8.184）の版を固定している。公開するときは、依存の版をどう扱うかも決める。

## 制限事項

細かい制限事項は [limitations.md](limitations.md) にまとめた。公開文書には載せていない。

## 決めてあること

- 判定は画像と、UIツールキットが公開する情報（文字の枠と文字列、OS標準のUIコンポーネントの枠）だけで行う。アプリのコードの書き方（修飾子や内部の型）ごとに分岐を足して、見え方を推測しない。
  - キャプチャ側は、枠と文字列を正しく読むことだけをする。描かれるかどうか、比べる価値があるかどうかは決めない。
  - 画像から決められないもの、比べられなかったものは、差分か、比べなかった範囲の注記（`unchecked`）にして、人の承認に回す。黙って外さない。
  - 内部の情報を見るのは、それがないとキャプチャ自体が失敗する場合だけにし、結果は必ず人の承認に回す（例：時刻で変わる文字は文字列が取れないので、文字列のない文字にして`unchecked`にする）。
  - 経緯：描かれない文字を修飾子（`.hidden()`、`.opacity(0)`、`Modifier.alpha(0f)`）で見分けて外す変更（#37）を一度入れたが、対応表にない書き方を拾えず、結果も承認を通らないため取り消した。
- CIのアクション（`action.yml`）は最小にする（ビルド、比較、成果物）。結果の見せ方と承認は`examples/ci`の例に置く。
- 画面に差があってもCIは失敗させない。差はコメントで確かめ、意図した差は承認する。
- 承認はAIエージェントにさせない。
- GitHub Pagesの例は、このリポジトリでは有効にしていない（非公開リポジトリでもページは公開になるため）。

## 経緯

- 比較のコマンドはPythonで書いたものをKotlin（JVM）に移した。`jvm/core/src/test/resources/corpus/`は、Python版のテストが比べた画面の組を、Python版の結果ごと記録したもの。移植ではすべての組で同じ結果になることを確かめた。
- Pillow 13の縮小（BOX）は、縦の縮小量が横の2倍を超えると縦方向から処理し、丸めが変わる。Kotlin版はこの順序に合わせている。
- LinuxのJDKは文字の描画にシステムのFreeType、HarfBuzzを使い、最小構成の環境では描けない。そのため比較画像のラベルは、あらかじめ描いた文字の画像（`glyphs.png`）を貼っている。

## 検証した画面

- サンプルのプロフィール画面（[`examples/`](../../examples/)）
- Jetsnack（android/compose-samples）のホーム画面と、そのSwiftUI移植版（ライト、ダーク、日本語の文言）
- AIにJetsnackのCart、SnackDetailをSwiftUIへ移植させ、差分だけで直させた試験
- 両プラットフォームで描いた日本語のテスト画面（下記）

### サンプルのプロフィール画面

両側ともNoto Sans Twinshotを使い、402×874、3倍で描画しました（Robolectric 4.14、iOS 26.5シミュレータ）。

| 基準 → 比較対象 | 結果 |
|---|---|
| Android → iOS | 差分0件、画面の91%を画素で比較 |
| iOS → Android | 差分0件、画面の91%を画素で比較 |
| Android → iOS（差あり） | 3か所の差（ボタンの色、統計の枠の縁とそれぞれのずれ量、チップの色） |
| iOS → Android（差あり） | 同じ3か所の差 |

### 日本語のテスト画面

日本語の文字を加えたテスト用フォント（`make_test_fonts.py --japanese`）を使い、両プラットフォームで描画しました（この例のコードには含まれません）。両側とも同じデザインなので、差分0件が正しい結果です。

| 画面 | 差分（両方向） |
|---|---|
| 長い画面：折り返す段落と20行のリスト | 0 |
| 行の高さを指定したリスト | 0 |
| 長さの違う12の段落 | 0 |
| 高さの違う2段組み | 0 |
| 文字と、同じ行に続く図形 | 0 |
| 端数のある文字サイズ（13.5 / 15.5）のリスト | 13：小さなずれが積み重なり、内容が12dp下にずれる。タイトルが約2.7dp広く描かれる |
| 端数のある文字サイズの2段組み | 20：左の段だけがずれる |

調整前のフォントでは、長い画面が段落ごとに1画素ずつ、最大7.3dpずれていました。
