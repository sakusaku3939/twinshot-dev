# サンプルアプリ

`android/`（Jetpack Compose）と`ios/`（SwiftUI）は、同じプロフィール画面を実装したものです。比べる画面は、両方のプレビュー（`twinshot:profile`）です。iOSは共通のテスト用フォントに切り替えるため、文字スタイルの設定を`appFont`にまとめています。3か所に意図的な差を入れたプレビュー（`twinshot:profile-mutated`）もあります。

![サンプルアプリ。左がAndroid、右がiOS](images/sample-app.png)

| 差 | 場所 |
|---|---|
| Followボタンの色`#5B6CFF` → `#6C63FF`（ΔE 8） | ボタン |
| 統計欄の間隔12 → 8 | 3つの統計の枠 |
| 3つ目のチップの色`#06D6A0` → `#2EC4B6` | 3つ目のチップ |

両方を描画して比べるには、次を実行してください。

```sh
./run-demo.sh
```

AndroidはJVM上で（`./gradlew :app:testDebugUnitTest`）、iOSは起動済みのシミュレータ上の単体テストでプレビューを描画します。同じ画面どうしは差分0件になり、差を入れた画面では3か所が差分として検出されます。

実際のアプリを移植した例は[`jetsnack/`](jetsnack)にあります。
