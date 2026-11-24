# 利用ガイド

## インストール

JDK 17以上が必要です。

### Gradleプラグイン

twinshotのリポジトリをcloneし、`jvm/`をビルドに取り込んで使います。

```kotlin
// settings.gradle.kts
pluginManagement { includeBuild("path/to/twinshot/jvm") }
includeBuild("path/to/twinshot/jvm")
```

```kotlin
// build.gradle.kts
plugins { id("dev.twinshot") }

twinshot {
    base.set(file("captures/android"))
    target.set(file("captures/ios"))
    approvals.set(file("twinshot-approvals"))  // 任意
}
```

`./gradlew twinshotCompare`で比べ、結果を`build/twinshot/`に書き出します。未承認の差分があるとタスクは失敗します。ほかに`config`、`out`、`html`（既定はtrue）、`screens`を指定できます。

### コマンド

```sh
jvm/gradlew -p jvm :twinshot-core:installDist
```

`jvm/core/build/install/twinshot/bin/twinshot`にコマンドが生成されます。

## 1. アプリ側の準備

テスト時に共通のフォントへ切り替えられるよう、フォントの指定を1か所にまとめます。

- **Compose**：テーマのcomposableで`LocalTextStyle`にフォントファミリーを渡し、テストでもそのテーマを使う
- **SwiftUI**：環境値からフォントを読み取る1つのmodifierに、文字スタイルの設定をまとめる（[`AppFont.swift`](../examples/ios/ProfileApp/AppFont.swift)）

文字サイズは整数にし、テストでは影を無効にしてください。

## 2. 描画

画面の名前は両側でそろえます。twinshotは出力ディレクトリの名前で画面を対応付けます。

### Android

Robolectricで描画します（`android/capture`）。

```kotlin
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w402dp-h874dp-xxhdpi")
class CaptureTest {
    @get:Rule val rule = createAndroidComposeRule<ComponentActivity>()

    @Test fun profile() = Twinshot.capture(rule, File(out, "profile")) {
        AppTheme(testFont) { ProfileScreen() }
    }
}
```

`sources`にアプリのソースディレクトリを渡すと、差分にcomposableの名前とソースの行番号が付きます（例：`in Icon (Snacks.kt:121) in Row > IconButton`）。

### iOS

アプリをホストにした単体テストで、`TwinshotCapture` Swiftパッケージを使います。テスト用フォントを登録してから描画します。

```swift
func testProfile() throws {
    try Twinshot.capture(
        size: CGSize(width: 402, height: 874),
        to: URL(fileURLWithPath: out).appendingPathComponent("profile")
    ) {
        ProfileScreen().environment(\.appFontFaces, testFaces)
    }
}
```

テストは環境変数`SWIFTUI_VIEW_DEBUG=287`を付けて起動します。xcodebuildでは`TEST_RUNNER_SWIFTUI_VIEW_DEBUG=287`を設定します。

## 3. 比べる

```sh
twinshot compare captures/android captures/ios --approvals twinshot-approvals --html
```

1つ目の引数が基準です。

| 終了コード | 意味 |
|---|---|
| 0 | 未承認の差分や画面の欠落がない |
| 1 | 未承認の差分がある、または画面が欠けている |
| 2 | 入力の誤り、またはツールの異常終了 |

出力先（既定は`twinshot-out/`）に次を書き出します。

- `report.json`：画面ごとの差分（`findings`）と注記（`notes`）
- `<画面>.png`：基準、検査対象、異なる画素を並べた画像
- `findings/<id>.png`：差分ごとに、該当箇所の基準と検査対象を並べた画像
- `report.html`（`--html`のとき）：差分と画像を1ページにまとめたもの

![report.htmlの例（JetsnackのSnackDetail画面）。差分ごとに、基準と検査対象の該当箇所が並ぶ](images/report-html.png)

## 4. 承認

```sh
twinshot approve captures/android captures/ios \
    --approvals twinshot-approvals --reason "iOS uses its own back chevron"
```

未承認の差分を、両側の切り出し画像と一緒に`twinshot-approvals/`に記録します。このディレクトリをコミットし、PRでレビューしてください。`--finding <id>`で差分を1件ずつ、`--check <種類>`で種類ごとに選べます。

承認は、切り出し画像が変わらない間だけ有効です。同じ場所に後から入った変更は、また差分になります。

コーディングエージェントには、人が指示したときに`approve`を実行させます。承認のディレクトリは、CODEOWNERSなどで人のレビューを必須にしてください。

## 設定

`--config`で`twinshot.toml`を渡せます。

| 項目 | 既定 | 意味 |
|---|---|---|
| `position` | 2.0 | OS標準のUIコンポーネントの位置の許容差（dp/pt） |
| `text_position` | 1.0 | 文字の位置の許容差（dp/pt） |
| `size` | 2.0 | 文字の大きさの許容差（dp/pt） |
| `color_delta_e` | 3.0 | 色の許容差（CIELAB ΔE） |
| `min_cluster_area` | 6.0 | 画素の差分として報告する、連結領域の最小面積（dp²） |

```toml
[tolerance]
color_delta_e = 3.0
```
