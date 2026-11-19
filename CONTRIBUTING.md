# コントリビュート

ご協力ありがとうございます。twinshot は試作段階なので、ノイズを報告したり差を見逃したりする実際の画面の組を示す Issue が、最も役に立ちます。可能なら、両側の取得ディレクトリを添付してください。

## 準備

```sh
jvm/gradlew -p jvm test
```

JDK 17 以上が必要です。比較のテストの中心は `jvm/core/src/test/resources/corpus/` の合成画面の組です。各組には、その組で出るべき指摘（`expected.json`）が入っています。これは Python で書かれていた以前の実装のテストが比べた組を、その実装の結果ごと記録したもので、Kotlin への移植ではすべての組で同じ結果が出ることを確かめました。比較の挙動を変える場合は、変わる組の `expected.json` を更新するか、その変更なしでは失敗する組かテストを追加してください。

iOS の取得部分を変える場合は、そのテストを通してください。シミュレータ上で、各標準部品を描画し、さまざまな hosting のツリーから文字を取り出せるかを確かめます。

```sh
TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287 xcodebuild test -scheme TwinshotCapture -destination 'platform=iOS Simulator,name=iPhone 17 Pro'
```

描画結果に影響する変更では、`examples/run-demo.sh`（Xcode と起動済みのシミュレータ、`xcodegen`、JDK が必要）も実行し、4つの結果をプルリクエストに載せてください。このスクリプトが実行するアプリホストのテストは、通常のビュー、リスト、遅延スタック、グリッド、入れ子のスクロールで、文字の枠が描画された文字の画素を覆っていることも確かめます。パッケージ単体のテストでは画素を確かめられません。ホストのない実行環境では、drawHierarchy の画像が真っ白になるためです。

## 構成

| パス | 内容 |
|---|---|
| `jvm/core/.../Model.kt` | 取得形式 |
| `jvm/core/.../Config.kt` | 許容値 |
| `jvm/core/.../Imaging.kt`、`Ndimage.kt` | 画像の読み込みと縮小、色の計算、領域の番号付けなどの画像処理 |
| `jvm/core/.../Align.kt` | 検査対象の行を基準にそろえる処理 |
| `jvm/core/.../Compare.kt` | 除外、画面全体の画素の規則、文字と標準部品の検査、説明 |
| `jvm/core/.../Approvals.kt` | 承認した差 |
| `jvm/core/.../Report.kt`、`Cli.kt` | JSON・画像・HTML のレポートとコマンド（画面は1つずつ比べ、比べ終えた画面の画素は保持しない） |
| `jvm/core/.../Glyphs.kt` | 比較画像のラベルの描画。フォントのライブラリがない環境でも描けるよう、あらかじめ描いた文字の画像（`glyphs.png`、テストの `GlyphAtlas.kt` で生成）を貼る |
| `jvm/gradle-plugin` | Gradle プラグイン `dev.twinshot`（`twinshotCompare` タスク） |
| `android/capture` | Compose の取得部分（Robolectric） |
| `ios/Sources/TwinshotCapture` | SwiftUI の取得部分（Swift パッケージ） |
| `ios/Tests/TwinshotCaptureTests` | 標準部品、文字のツリー、Unicode、取得の失敗のテスト |
| `fonts/` | テスト用フォント（行の高さが整数の画素）、その元フォントと生成スクリプト |
| `examples/` | Compose と SwiftUI のサンプルアプリ |

## 方針

- 要素を1つずつ登録しません。除外する範囲は UI ツールキットが公開する情報から決め、意図した差は承認としてコードと同じようにレビューします。
- 迷ったら比べます。誤った指摘は目に見えるので承認できますが、黙って飛ばしたものは誰も気づけません。
- どの指摘も、1つの範囲・文字・標準部品を指し、何が違うかを述べます。
