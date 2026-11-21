# コントリビュート

twinshotは試作段階です。誤った指摘が出る画面や、差を見逃す画面の組をIssueで教えてください。できれば両側のキャプチャのディレクトリを添付してください。

## テスト

```sh
jvm/gradlew -p jvm test
```

比較のテストの中心は`jvm/core/src/test/resources/corpus/`の画面の組です。各組には、出るべき指摘（`expected.json`）が入っています。比較の挙動を変えたら、変わる組の`expected.json`を更新するか、変更を確かめる組を追加してください。

iOSのキャプチャ部分を変えたら、シミュレータでテストを通してください。

```sh
TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287 xcodebuild test -scheme TwinshotCapture -destination 'platform=iOS Simulator,name=iPhone 17 Pro'
```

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
- 迷ったら比べる。誤った指摘は承認できるが、黙って飛ばした差には誰も気づけない。
- 指摘は、1つの範囲、文字、コントロールを指し、何が違うかを書く。
