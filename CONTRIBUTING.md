# コントリビュート

ご協力ありがとうございます。twinshot は試作段階なので、ノイズを報告したり差を見逃したりする実際の画面の組を示す Issue が、最も役に立ちます。可能なら、両側の取得ディレクトリを添付してください。

## 準備

```sh
uv sync
uv run pytest
```

テストは合成画面（`tests/screens.py`）を描くので、どこでも動きます。比較の挙動を変える場合は、その変更なしでは失敗するテストを一緒に追加してください。

iOS の取得部分を変える場合は、そのテストを通してください。シミュレータ上で、各標準部品を描画し、さまざまな hosting のツリーから文字を取り出せるかを確かめます。

```sh
TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287 xcodebuild test -scheme TwinshotCapture -destination 'platform=iOS Simulator,name=iPhone 17 Pro'
```

描画結果に影響する変更では、`examples/run-demo.sh`（Xcode と起動済みのシミュレータ、`xcodegen`、JDK、`uv` が必要）も実行し、4つの結果をプルリクエストに載せてください。このスクリプトが実行するアプリホストのテストは、通常のビュー、リスト、遅延スタック、グリッド、入れ子のスクロールで、文字の枠が描画された文字の画素を覆っていることも確かめます。パッケージ単体のテストでは画素を確かめられません。ホストのない実行環境では、drawHierarchy の画像が真っ白になるためです。

## 構成

| パス | 内容 |
|---|---|
| `src/twinshot/model.py` | 取得形式 |
| `src/twinshot/config.py` | 許容値 |
| `src/twinshot/align.py` | 検査対象の行を基準にそろえる処理 |
| `src/twinshot/compare.py` | 除外、画面全体の画素の規則、文字と標準部品の検査、説明 |
| `src/twinshot/approvals.py` | 承認した差 |
| `src/twinshot/report.py` | JSON と画像のレポート |
| `android/capture` | Compose の取得部分（Robolectric） |
| `ios/Sources/TwinshotCapture` | SwiftUI の取得部分（Swift パッケージ） |
| `ios/Tests/TwinshotCaptureTests` | 標準部品、文字のツリー、Unicode、取得の失敗のテスト |
| `fonts/` | テスト用フォント（行の高さが整数の画素）、その元フォントと生成スクリプト |
| `examples/` | Compose と SwiftUI のサンプルアプリ |

## 方針

- 要素を1つずつ登録しません。除外する範囲は UI ツールキットが公開する情報から決め、意図した差は承認としてコードと同じようにレビューします。
- 迷ったら比べます。誤った指摘は目に見えるので承認できますが、黙って飛ばしたものは誰も気づけません。
- どの指摘も、1つの範囲・文字・標準部品を指し、何が違うかを述べます。
