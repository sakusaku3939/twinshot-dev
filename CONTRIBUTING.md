# コントリビュート

twinshotは試作段階です。誤検出が起きる画面や、差分を見逃す画面の組をIssueで教えてください。できれば両側のキャプチャのディレクトリを添付してください。

## テスト

```sh
jvm/gradlew -p jvm test
```

比較のテストデータは`jvm/core/src/test/resources/corpus/`にあります。各ケースには、比較する画面と期待する差分（`expected.json`）を保存しています。比較の挙動を変えたら、該当するケースの期待値を確認して更新するか、変更を検証するケースを追加してください。

iOSのキャプチャ部分を変えたら、シミュレータでテストを通してください。

```sh
TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287 xcodebuild test -scheme TwinshotCapture-Package -destination 'platform=iOS Simulator,name=iPhone 17 Pro'
```

Androidのキャプチャ部分を変えたら、`examples/android/gradlew -p examples/android :twinshot-capture:testDebugUnitTest :app:testDebugUnitTest`を通してください。

描画に影響する変更では`examples/run-demo.sh`（Xcode、起動済みのシミュレータ、xcodegen、JDKが必要）も実行し、結果をPRに載せてください。

## 構成

| パス | 内容 |
|---|---|
| `jvm/core` | 比較、承認、レポート、コマンド |
| `jvm/gradle-plugin` | Gradleプラグイン`dev.twinshot` |
| `android/capture` | Composeのキャプチャ（Robolectric） |
| `ios/Sources/TwinshotCapture` | SwiftUIのキャプチャ（Swiftパッケージ） |
| `action.yml`、`examples/ci` | GitHub Actionsのアクションと例 |
| `fonts/` | テスト用フォントと、その生成スクリプト |
| `examples/` | サンプルアプリ |

## 方針

- 除外する範囲は、UIツールキットが公開する情報から決める。
- 比較から除外すべきか判断できない範囲は、比較する。誤検知は承認できるが、見逃した差はレポートに残らない。
- 見えるかどうかは画像から決める。アプリのコードの書き方（修飾子など）ごとの分岐は足さない。画像から決められないものは差分か注記にして、人が承認する。
- 差分は1つの範囲、文字、OS標準のUIコンポーネントを指し、何が違うかを書く。
